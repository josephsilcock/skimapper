package skimapper.job

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class CharactersTest {
    /** A font file with a drawing of one pixel for each of [drawn], and nothing to draw for each of [blank]. */
    private fun fontFile(drawn: String = "", blank: String = ""): ByteArray {
        val glyphs = drawn.map { numberField(1, it.code) + bytesField(2, ByteArray(49)) + numberField(3, 1) + numberField(4, 1) } +
            blank.map { numberField(1, it.code) + numberField(3, 0) + numberField(4, 0) }
        return bytesField(1, textField(1, "Test") + glyphs.map { bytesField(3, it) }.fold(ByteArray(0), ByteArray::plus))
    }

    private fun fonts(vararg files: Pair<String, ByteArray>): Fonts {
        val contents = files.associate { (path, bytes) -> "fonts/$path.pbf" to bytes }
        return Fonts.read(files.map { it.first.substringBefore('/') }.toSet(), contents.keys.toList(), contents::getValue)
    }

    private fun problem(fonts: Fonts, vararg names: String): String =
        assertFailsWith<JobException> { fonts.checkCanDraw(names.map { ShownName(it, "the name $it") }) }.message.orEmpty()

    @Test
    fun needsADrawingAsWellAsTheFile() {
        val fonts = fonts("A/0-255" to fontFile(drawn = "abc", blank = "d"))
        fonts.checkCanDraw(listOf(ShownName("cab", "")))
        for (character in listOf("d", "e")) {
            val expected = "fonts/A/0-255.pbf has no drawing for it, so another file of this font won't help"
            assertContains(problem(fonts, "a$character"), expected)
        }
    }

    @Test
    fun doesNotCountADrawingOfTheWrongSize() {
        val glyph = numberField(1, 'a'.code) + bytesField(2, ByteArray(48)) + numberField(3, 1) + numberField(4, 1)
        assertContains(problem(fonts("A/0-255" to bytesField(1, bytesField(3, glyph))), "a"), "has no drawing")
    }

    @Test
    fun invisibleCharactersNeedOnlyTheFile() {
        val invisible = "\n \u00a0\u00ad"
        val fonts = fonts("A/0-255" to fontFile(drawn = "a"), "A/8192-8447" to fontFile(drawn = "–"))
        fonts.checkCanDraw(listOf(ShownName("a$invisible\u200b\u200e\u2028\u2003", "")))
        assertContains(problem(fonts("A/0-255" to fontFile(drawn = "a")), "a\u200b"), "(U+200B)\n    Add fonts/A/8192-8447.pbf")
    }

    @Test
    fun checksEveryFont() {
        val fonts = fonts("A/0-255" to fontFile(drawn = "ab"), "B/0-255" to fontFile(drawn = "a"))
        val message = problem(fonts, "ab")
        assertContains(message, "fonts/B/0-255.pbf has no drawing")
        assertFalse("fonts/A" in message)
    }

    @Test
    fun charactersPastTheEndOfFontFilesAreMissing() {
        val message = problem(fonts("A/0-255" to fontFile(drawn = "a")), "a\uD83D\uDE00")
        assertContains(message, "(U+1F600)\n    Font files have no characters after U+FFFF")
    }

    @Test
    fun showsTwentyNamesForEachCharacter() {
        val fonts = fonts("A/0-255" to fontFile(drawn = "0123456789"))
        val twenty = problem(fonts, *Array(20) { "œ$it" })
        assertContains(twenty, "Names that need it: 20\n")
        assertFalse("more" in twenty)
        val more = problem(fonts, *Array(23) { "œ$it" })
        assertContains(more, "Names that need it: 23\n")
        assertContains(more, "the name œ19\n      and 3 more\n")
        assertEquals(20, Regex("the name œ").findAll(more).count())
    }

    @Test
    fun refusesDamagedFontFiles() {
        val good = fontFile(drawn = "abc")
        for (bytes in listOf(ByteArray(0), good.copyOf(good.size - 1), "<html>".encodeToByteArray(), numberField(1, 1))) {
            val message = assertFailsWith<JobException> { fonts("A/0-255" to bytes) }.message.orEmpty()
            assertContains(message, "fonts/A/0-255.pbf can't be read")
            assertContains(message, "Restore it from Git")
        }
    }
}
