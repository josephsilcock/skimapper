package skimapper.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SearchStateTest {
    private val resort = realResort
    private val openingArea = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })
    private val start = SearchState(resort, openingArea)

    private fun SearchState.choose(text: String) = opened().typed(text).let { it.chosen(it.results.first()) }

    private fun SearchState.highlighted() =
        Json.parseToJsonElement(overlay.geoJson.getValue(MapSource.HIGHLIGHT)).jsonObject.getValue("features").jsonArray.size

    @Test
    fun startsClosedWithTheWholeResortInView() {
        assertFalse(start.isOpen)
        assertNull(start.selected)
        assertEquals(openingArea, start.focus.area)
        assertEquals(0, start.highlighted())
    }

    @Test
    fun saysWhatToTypeOrHowManyResultsThereAre() {
        fun status(text: String) = start.opened().typed(text).status
        assertEquals("Type the name of a run or lift.", start.opened().status)
        assertEquals("Type the name of a run or lift.", status(" - "))
        assertEquals("1 result", status("combe"))
        assertEquals("3 results", status("medran"))
        assertEquals("No runs or lifts match “Xyz”.", status("Xyz "))
    }

    @Test
    fun choosingShowsAndHighlightsEveryPiece() {
        val chosen = start.choose("combe")
        val pieces = resort.runs.filter { it.name == "Combe" }
        assertFalse(chosen.isOpen)
        assertEquals(ListRow("selected", "Combe", "Run, Red (intermediate)"), chosen.selected)
        assertEquals(MapArea.around(pieces.flatMap { it.line }), chosen.focus.area)
        assertEquals(3, chosen.highlighted())

        val lift = chosen.choose("medran 2")
        assertEquals("Médran 2, Lift", lift.selected?.label)
        assertEquals(1, lift.highlighted())
    }

    @Test
    fun cancellingLeavesTheMapAndSelectionAlone() {
        val chosen = start.choose("combe")
        val searching = chosen.opened().typed("rouge")
        assertTrue(searching.isOpen)
        assertSame(chosen.focus, searching.focus)

        val cancelled = searching.cancelled()
        assertFalse(cancelled.isOpen)
        assertEquals(chosen.selected, cancelled.selected)
        assertSame(chosen.focus, cancelled.focus)
        assertEquals("", cancelled.opened().text)
        assertEquals(emptyList(), cancelled.opened().results)
    }

    @Test
    fun choosingTheSameResultAgainMovesTheMapAgain() {
        val chosen = start.choose("combe")
        assertNotSame(chosen.focus, chosen.choose("combe").focus)
    }

    @Test
    fun clearingReturnsToTheOpeningView() {
        val cleared = start.choose("combe").cleared()
        assertNull(cleared.selected)
        assertEquals(openingArea, cleared.focus.area)
        assertEquals(0, cleared.highlighted())
        assertNotSame(start.focus, cleared.focus)
    }
}
