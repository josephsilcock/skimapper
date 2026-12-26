package skimapper.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SearchStateTest {
    private val resort = realResort
    private val openingArea = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })
    private val start = searchState(resort)

    private fun SearchState.choose(text: String) = opened().typed(text).let { it.chosen(it.results.first(), unknownLocation) }

    private fun SearchState.highlighted() =
        Json.parseToJsonElement(overlay.geoJson.getValue(MapSource.HIGHLIGHT)).jsonObject.getValue("features").jsonArray.size

    @Test
    fun startsClosedWithTheWholeResortInView() {
        assertFalse(start.isOpen)
        assertNull(start.selected)
        assertEquals(openingArea, start.focus.area)
        assertEquals(32, start.focus.sideMargin)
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
        assertEquals(32, chosen.focus.sideMargin)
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

    @Test
    fun clearingTellsAScreenReaderWhatToSayAndWhereToGo() {
        val selection = assertNotNull(start.choose("combe").cleared().clearing)
        assertEquals("Selection cleared.", selection.announcement)
        assertEquals("search", selection.elementId)

        val chosenEnd = start.openedForEnd().typed("mayentzet").let { it.chosen(it.results.first(), unknownLocation) }
        val cleared = chosenEnd.routeCleared()
        val route = assertNotNull(cleared.clearing)
        assertEquals("Route cleared.", route.announcement)
        assertEquals(cleared.route.startButton.id, route.elementId)
        assertEquals("From, Choose a start", cleared.route.startButton.label)
    }

    @Test
    fun clearingTwiceCountsTwice() {
        val selection = start.choose("combe").cleared()
        assertNotSame(selection.clearing, selection.choose("combe").cleared().clearing)

        val route = start.choose("combe").routeCleared()
        assertNotSame(route.clearing, route.routeCleared().clearing)
        assertNotSame(route.clearing, route.cleared().clearing)
    }

    @Test
    fun nothingElseCountsAsClearing() {
        assertNull(start.clearing)
        assertNull(start.choose("combe").clearing)

        val cleared = start.choose("combe").cleared()
        val limit = cleared.route.limitChoices.first { !it.isCurrent }
        assertSame(cleared.clearing, cleared.limited(limit, unknownLocation).clearing)
        for (opened in listOf(cleared.opened(), cleared.openedForStart(), cleared.openedForEnd())) {
            assertNull(opened.clearing)
            assertNull(opened.typed("rouge").clearing)
            assertNull(opened.cancelled().clearing)
        }
    }
}
