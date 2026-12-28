package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ResortFileTest {
    private val example = """
        {
          "formatVersion": 1, "name": "Test", "licence": "ODbL", "credit": "Somebody",
          "route": {"start": [7.0, 46.0], "end": [7.2, 46.2]},
          "runs": [
            {"id": "run-1", "name": "Mélèze", "difficulty": "intermediate", "line": [[7.1, 46.1], [7.2, 46.2]]},
            {"id": "run-2", "difficulty": "easy", "line": [[7.1, 46.1], [7.3, 46.2]]}
          ],
          "lifts": [{"id": "lift-1", "name": "Express", "line": [[7.0, 46.0], [7.1, 46.1]]}],
          "walkingLinks": [{"id": "walk-1", "line": [[7.2, 46.2], [7.3, 46.2]]}]
        }
    """.trimIndent()

    private val withFreeride = example.dropLast(1) + """,
        "freeride": {
          "runs": [{"id": "run-3", "name": "Itinéraire", "line": [[7.1, 46.1], [7.4, 46.2]]}],
          "walkingLinks": [{"id": "walk-2", "line": [[7.4, 46.2], [7.3, 46.2]]}]
        }}"""

    private fun decode(text: String) = ResortFile.decode(text.encodeToByteArray())

    @Test
    fun readsEverythingInTheFile() {
        val resort = decode(example)

        assertEquals("Test", resort.name)
        assertEquals("Somebody", resort.credit)
        assertEquals(RouteEnds(Point(7.0, 46.0), Point(7.2, 46.2)), resort.route)
        assertEquals(
            Run("run-1", "Mélèze", Difficulty.INTERMEDIATE, listOf(Point(7.1, 46.1), Point(7.2, 46.2))),
            resort.runs[0],
        )
        assertNull(resort.runs[1].name)
        assertEquals(listOf(Lift("lift-1", "Express", listOf(Point(7.0, 46.0), Point(7.1, 46.1)))), resort.lifts)
        assertEquals(listOf(walk("walk-1", Point(7.2, 46.2), Point(7.3, 46.2))), resort.walkingLinks)
    }

    @Test
    fun survivesBeingWrittenAndReadAgain() {
        val resort = decode(example)
        assertEquals(resort, ResortFile.decode(resort.encode()))
    }

    @Test
    fun theCountryIsOptional() {
        assertNull(decode(example).country)
        assertEquals("CH", decode(example.replace("\"name\": \"Test\",", "\"name\": \"Test\", \"country\": \"CH\",")).country)
    }

    @Test
    fun freerideRunsAreOptionalAndKeptApart() {
        assertNull(decode(example).freeride)
        val resort = decode(withFreeride)
        assertEquals(decode(example), resort.copy(freeride = null))
        assertEquals(
            Freeride(
                listOf(FreerideRun("run-3", "Itinéraire", listOf(Point(7.1, 46.1), Point(7.4, 46.2)))),
                listOf(walk("walk-2", Point(7.4, 46.2), Point(7.3, 46.2))),
            ),
            resort.freeride,
        )
        assertEquals(resort, ResortFile.decode(resort.encode()))
    }

    @Test
    fun rejectsAnUnknownFormatVersion() {
        val error = assertFailsWith<ResortFormatException> {
            decode("""{"formatVersion": 2, "everything": "else is different"}""")
        }
        assertEquals("Unknown resort format version 2", error.message)
    }

    @Test
    fun rejectsDamagedFiles() {
        val damaged = mapOf(
            "empty" to "",
            "cut short" to example.take(example.length / 2),
            "not an object" to "[]",
            "no version" to example.replace("\"formatVersion\": 1,", ""),
            "no runs" to example.replace("\"runs\"", "\"rnus\""),
            "unknown difficulty" to example.replace("intermediate", "impossible"),
            "point without a latitude" to example.replace("[7.3, 46.2]", "[7.3]"),
            "line with one point" to example.replace("[[7.0, 46.0], [7.1, 46.1]]", "[[7.0, 46.0]]"),
            "shared ID" to example.replace("run-2", "run-1"),
            "freeride run with one point" to withFreeride.replace("[[7.1, 46.1], [7.4, 46.2]]", "[[7.1, 46.1]]"),
            "freeride link with one point" to withFreeride.replace("[[7.4, 46.2], [7.3, 46.2]]", "[[7.4, 46.2]]"),
            "freeride run with an ordinary run's ID" to withFreeride.replace("run-3", "run-1"),
            "freeride link with an ordinary link's ID" to withFreeride.replace("walk-2", "walk-1"),
            "freeride run with a difficulty" to withFreeride.replace("\"id\": \"run-3\",", "\"id\": \"run-3\", \"difficulty\": \"easy\","),
        )
        for ((problem, text) in damaged) {
            assertFailsWith<ResortFormatException>(problem) { decode(text) }
        }
        assertFailsWith<ResortFormatException>("not text") { ResortFile.decode(byteArrayOf(-1, -2, -3)) }
    }
}
