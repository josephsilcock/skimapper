package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import skimapper.core.SheetHeight.MIDDLE

/** What opens and closes the map's key, and what that does to everything else. */
class KeyTest {
    private val start = searchState(realResort)
    private val medran = "Bottom of Médran 2"
    private val mayentzet = "Bottom of Mayentzet"

    private fun finding() = start.chooseStart(medran).chooseEnd(mayentzet)

    private suspend fun route() = finding().withRouteFound()

    private fun phoneAt(latitude: Double, longitude: Double): LocationState =
        LocationState(realResort, trialBaseMapArea).checked(LocationAccess.PRECISE, 0)
            .located(Position(latitude, longitude, 5.0, time = 0, isFallback = false), 0)

    private val onCombe = phoneAt(46.0931, 7.2508)

    /** The key, opened over a route at each height. */
    private suspend fun openedAtEachHeight(before: SearchState): List<Pair<SheetHeight, SearchState>> =
        SheetHeight.entries.map { height -> height to before.withSheet(height).keyTapped() }

    private fun assertGoesTo(id: String, before: SearchState, after: SearchState) {
        assertNotSame(before.keyMove, after.keyMove)
        assertEquals(id, after.keyMove?.elementId)
        assertEquals(id, after.destination)
    }

    @Test
    fun startsClosed() {
        assertFalse(start.sheet.isKeyOpen)
        assertNull(start.keyMove)
        assertEquals("Key to the map", start.keyButtonLabel)
    }

    @Test
    fun openingChangesOnlyWhatTheSheetShows() = runTest {
        for ((height, open) in openedAtEachHeight(route())) {
            assertTrue(open.sheet.isKeyOpen)
            assertEquals("Key", open.sheet.heading)
            assertEquals("Close the key to the map", open.keyButtonLabel)
            assertEquals(height, open.sheet.height, "The map goes by the height that the sheet returns to")
            assertGoesTo("sheet-heading", start, open)
        }
    }

    @Test
    fun theButtonAndTheCrossBringBackWhatWasThere() = runTest {
        val found = route()
        for ((height, open) in openedAtEachHeight(found)) {
            for (closed in listOf(open.keyTapped(), open.keyClosed())) {
                assertFalse(closed.sheet.isKeyOpen)
                assertEquals("8 steps", closed.sheet.heading)
                assertEquals(height, closed.sheet.height)
                assertEquals("Key to the map", closed.keyButtonLabel)
                assertSame(found.focus, closed.focus)
                assertSame(found.overlay, closed.overlay)
                assertSame(found.route, closed.route)
                assertSame(found.listMove, closed.listMove)
                assertSame(found.choice, closed.choice)
                assertGoesTo("key-button", open, closed)
            }
        }
    }

    @Test
    fun eachMoveIsNew() {
        val first = start.keyTapped()
        assertNotSame(first.keyMove, first.keyClosed().keyTapped().keyMove)
    }

    @Test
    fun hasTheRouteOnlyWhileOneShows() = runTest {
        val ids = listOf("key-novice", "key-easy", "key-intermediate", "key-advanced", "key-lift")
        assertEquals(ids, start.keyTapped().key.map { it.id })
        assertEquals(ids + "key-route", route().keyTapped().key.map { it.id })
    }

    @Test
    fun searchingAndCancellingLeavesItOpen() = runTest {
        for ((height, open) in openedAtEachHeight(route())) {
            for (after in listOf(open.opened(), open.opened().typed("combe"), open.opened().typed("combe").cancelled())) {
                assertTrue(after.sheet.isKeyOpen)
                assertEquals(height, after.sheet.height)
                assertSame(open.keyMove, after.keyMove)
            }
        }
    }

    @Test
    fun choosingARunClosesIt() = runTest {
        for ((_, open) in openedAtEachHeight(route())) {
            val chosen = open.chooseItem("Combe")
            assertFalse(chosen.sheet.isKeyOpen)
            assertEquals(MIDDLE, chosen.sheet.height)
            assertEquals("8 steps", chosen.sheet.heading)
            assertNull(chosen.keyMove)
            assertEquals("selected", chosen.destination)
        }
    }

    @Test
    fun showingTheLocationClosesIt() = runTest {
        for ((_, open) in openedAtEachHeight(route())) {
            val shown = open.locationShown()
            assertFalse(shown.sheet.isKeyOpen)
            assertEquals(MIDDLE, shown.sheet.height)
            assertSame(open.keyMove, shown.keyMove, "The screen reader stays on the button")
        }
    }

    @Test
    fun aNewRouteClosesItAndShowsAsWithoutIt() = runTest {
        for (height in SheetHeight.entries) {
            val finding = finding().withSheet(height)
            val open = finding.keyTapped()
            val found = open.withRouteFound()
            assertFalse(found.sheet.isKeyOpen)
            assertEquals("8 steps, middle height", found.sheet.label)
            assertNotSame(finding.listMove, found.listMove)
            assertEquals(ListMove.Target.ROUTE, found.listMove?.target)
            assertGoesTo("sheet-heading", open, found)
        }
    }

    @Test
    fun aRouteFoundAgainClosesItAndKeepsTheHeight() = runTest {
        for (height in SheetHeight.entries) {
            val finding = route().withSheet(height).withLimit("Red (intermediate)")
            val open = finding.keyTapped()
            assertEquals(height, open.sheet.height)
            val found = open.withRouteFound()
            assertFalse(found.sheet.isKeyOpen)
            assertEquals("7 steps", found.sheet.heading)
            assertEquals(height, found.sheet.height)
            assertSame(finding.listMove, found.listMove)
            assertGoesTo("sheet-heading", open, found)
        }
    }

    @Test
    fun aMessageInsteadOfARouteClosesIt() = runTest {
        for (height in SheetHeight.entries) {
            for (finding in listOf(
                start.chooseStart(medran).chooseEnd("Top of Médran 4"),
                route().withSheet(height).withLimit("Blue (easy)"),
            )) {
                val open = finding.withSheet(height).keyTapped()
                val none = open.withRouteFound()
                assertFalse(none.sheet.isKeyOpen)
                assertEquals("Plan a route", none.sheet.heading)
                assertEquals(maxOf(height, MIDDLE), none.sheet.height)
                assertEquals(ListMove.Target.MESSAGE, none.listMove?.target)
                assertEquals(false, none.listMove?.movesScreenReader, "Only one of them moves it")
                assertGoesTo("route-status", open, none)
            }
        }
    }

    @Test
    fun aMessageAfterItHasClosedMovesTheScreenReader() = runTest {
        val open = start.chooseStart(medran).chooseEnd("Top of Médran 4").keyTapped()
        for (closed in listOf(open.keyClosed(), open.locationShown())) {
            val none = closed.withRouteFound()
            assertEquals(true, none.listMove?.movesScreenReader)
            assertEquals("route-status", none.destination)
        }
    }

    @Test
    fun anAnswerWhileSearchingClosesItAndLeavesSearchAlone() = runTest {
        for ((end, heading) in listOf(mayentzet to "8 steps", "Top of Médran 4" to "Plan a route")) {
            val searching = start.chooseStart(medran).chooseEnd(end).keyTapped().opened().typed("combe")
            val answered = searching.withRouteFound()
            assertFalse(answered.sheet.isKeyOpen)
            assertEquals(heading, answered.sheet.heading)
            assertTrue(answered.isOpen)
            assertEquals("combe", answered.text)
            assertSame(searching.results, answered.results)
            assertNull(answered.keyMove, "A screen reader and the keyboard stay in search")
            assertEquals(false, answered.listMove?.movesScreenReader)
        }
    }

    @Test
    fun anAnswerThatIsNoLongerWantedLeavesItOpen() = runTest {
        val old = finding()
        val answer = assertNotNull(old.route.request).find()
        val open = old.withLimit("Red (intermediate)").keyTapped()
        assertSame(open, open.answered(answer))
    }

    @Test
    fun movingLeavesItOpenWithTheChangeBehindIt() = runTest {
        val fromHere = start.chooseMyLocation(onCombe).chooseEnd(mayentzet, onCombe).withRouteFound()
        assertEquals(listOf("route-caution"), fromHere.route.aboveSteps.map { it.id })
        for ((height, open) in openedAtEachHeight(fromHere)) {
            val moved = open.locationChanged(phoneAt(46.0936, 7.2336))
            assertTrue(moved.sheet.isKeyOpen)
            assertSame(open.keyMove, moved.keyMove)
            val closed = moved.keyClosed()
            assertEquals(height, closed.sheet.height)
            assertEquals(listOf("route-moved", "update-route", "route-caution"), closed.route.aboveSteps.map { it.id })
        }
    }

    @Test
    fun anotherMessageAboutTheLocationLeavesItOpenUntilThereIsARoute() = runTest {
        val unknown = LocationState(realResort, trialBaseMapArea).checked(LocationAccess.PRECISE, 0)
        val open = start.chooseMyLocation(unknown).chooseEnd(mayentzet, unknown).keyTapped()
        val outside = open.locationChanged(phoneAt(46.2044, 6.1432))
        assertNotEquals(open.route.message, outside.route.message)
        assertTrue(outside.sheet.isKeyOpen)
        val finding = outside.locationChanged(onCombe)
        assertTrue(finding.sheet.isKeyOpen)
        val found = finding.withRouteFound()
        assertFalse(found.sheet.isKeyOpen)
        assertEquals(listOf("route-caution"), found.route.aboveSteps.map { it.id })
        assertEquals(MIDDLE, found.sheet.height)
    }

    @Test
    fun clearingAfterClosingItMovesTheScreenReaderAsNow() = runTest {
        val closed = route().chooseItem("Combe").keyTapped().keyClosed()
        assertEquals("search", closed.cleared().destination)
        assertEquals("route-start", closed.routeCleared().destination)
    }
}
