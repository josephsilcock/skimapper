package skimapper.job

import skimapper.core.Peak
import skimapper.core.ResortFile

/** Each font file has this many characters. */
private const val FILE_CHARACTERS = 256

/** Font files stop here. */
private const val LAST_CHARACTER = 0xFFFF

/** Blank space around each drawing in a font file, in pixels. */
private const val BORDER = 3

private const val NAMES_SHOWN = 20

/** Categories of character that have nothing to draw. */
private val INVISIBLE = setOf(
    CharCategory.CONTROL, CharCategory.FORMAT,
    CharCategory.SPACE_SEPARATOR, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR,
)

/** A name on the map, and a [description] of what it belongs to. */
internal class ShownName(val name: String, val description: String)

/** The names of runs, lifts and [peaks], then of [places], which come with the lowest zoom where each appears. */
internal fun shownNames(resort: ResortFile, peaks: List<Peak>, places: Map<String, Int>): List<ShownName> =
    resort.runs.mapNotNull { run -> run.name?.let { ShownName(it, describe(run)) } } +
        resort.lifts.mapNotNull { lift -> lift.name?.let { ShownName(it, describe(lift)) } } +
        resort.freeride?.runs.orEmpty().mapNotNull { run -> run.name?.let { ShownName(it, describe(run)) } } +
        peaks.map { ShownName(it.name, "${it.name.printable()}, a peak at ${it.point.latitude}, ${it.point.longitude}") } +
        places.map { (name, zoom) -> ShownName(name, "${name.printable()}, a place on the base map from zoom $zoom") }

/** The characters that some fonts can draw. */
internal class Fonts private constructor(private val names: Set<String>, private val drawings: Map<String, Set<Long>>) {
    /**
     * Checks that every font can draw every character.
     *
     * @throws JobException listing everything that is missing.
     */
    fun checkCanDraw(shown: List<ShownName>) {
        val uses = mutableMapOf<Int, MutableList<ShownName>>()
        for (name in shown) for (character in name.name.codePoints().distinct()) uses.getOrPut(character) { mutableListOf() } += name
        val missing = uses.toSortedMap().mapNotNull { (character, users) ->
            val problems = names.mapNotNull { problem(it, character) }
            if (problems.isEmpty()) return@mapNotNull null
            val more = if (users.size > NAMES_SHOWN) listOf("and ${users.size - NAMES_SHOWN} more") else emptyList()
            val descriptions = (users.take(NAMES_SHOWN).map { it.description } + more).map { "  $it" }
            val lines = problems + "Names that need it: ${users.size}" + descriptions
            (listOf(Character.toString(character).printable() + " (U+%04X)".format(character)) + lines).joinToString("\n    ")
        }
        if (missing.isEmpty()) return
        throw JobException(
            (listOf("The map can't draw every character in the names. Missing: ${missing.size}") + missing).joinToString("\n  ") +
                "\ndocs/development.md says where font files come from. Ask the maintainer before downloading one, " +
                "and update the manifest afterwards",
        )
    }

    private fun problem(font: String, character: Int): String? {
        if (character > LAST_CHARACTER) {
            return "Font files have no characters after U+%04X, so none can be added for it".format(LAST_CHARACTER)
        }
        val first = character / FILE_CHARACTERS * FILE_CHARACTERS
        val path = "fonts/$font/$first-${first + FILE_CHARACTERS - 1}.pbf"
        val drawn = drawings[path] ?: return "Add $path"
        val isInvisible = CharCategory.valueOf(Character.getType(character)) in INVISIBLE
        return if (isInvisible || character.toLong() in drawn) null
        else "$path has no drawing for it, so another file of this font won't help"
    }

    companion object {
        /** Reads every file of the fonts called [names] from the package's [paths]. */
        fun read(names: Set<String>, paths: List<String>, read: (String) -> ByteArray): Fonts {
            val files = paths.filter { path -> path.endsWith(".pbf") && names.any { path.startsWith("fonts/$it/") } }
            return Fonts(names, files.associateWith { path ->
                try {
                    drawnCharacters(read(path))
                } catch (error: DamagedException) {
                    throw JobException("$path can't be read, because ${error.message}. Restore it from Git", error)
                }
            })
        }
    }
}

/** Reads a font file: https://github.com/mapbox/node-fontnik/blob/master/proto/glyphs.proto. */
private fun drawnCharacters(file: ByteArray): Set<Long> {
    val fonts = ProtocolBuffer(file).fields().filter { it.id == 1L }.toList()
    if (fonts.isEmpty()) throw DamagedException("it has no characters")
    return fonts.flatMap { font -> font.content().fields().filter { it.id == 3L } }.mapNotNull { drawnCharacter(it.content()) }.toSet()
}

/** Returns the character's number, or null if there is no drawing of the size that the file says. */
private fun drawnCharacter(glyph: ProtocolBuffer): Long? {
    val parts = glyph.fields().associateBy { it.id }
    val width = parts[3]?.number() ?: 0
    val height = parts[4]?.number() ?: 0
    val pixels = parts[2]?.content()?.remaining ?: 0
    val isDrawn = width in 1..pixels && height in 1..pixels && (width + 2 * BORDER) * (height + 2 * BORDER) == pixels.toLong()
    return if (isDrawn) parts[1]?.number() else null
}
