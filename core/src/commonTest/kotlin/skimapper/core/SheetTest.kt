package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import skimapper.core.SheetHeight.HIGH
import skimapper.core.SheetHeight.LOW
import skimapper.core.SheetHeight.MIDDLE

/** What the user does, and what that does to the sheet and its list. */
class SheetTest {
    private val start = searchState(realResort)
    private val medran = "Bottom of Médran 2"
    private val mayentzet = "Bottom of Mayentzet"
    private val combe = Point(7.2508, 46.0931)

    private suspend fun route() = start.chooseStart(medran).chooseEnd(mayentzet).withRouteFound()

    private fun phoneAt(point: Point): LocationState =
        LocationState(realResort, trialBaseMapArea).checked(LocationAccess.PRECISE, 0)
            .located(Position(point.latitude, point.longitude, 5.0, time = 0, isFallback = false), 0)

    private fun assertMovesTo(target: ListMove.Target?, before: SearchState, after: SearchState) {
        if (target == null) {
            assertSame(before.listMove, after.listMove)
        } else {
            assertNotSame(before.listMove, after.listMove)
            assertEquals(target, after.listMove?.target)
        }
    }

    // The heading

    @Test
    fun opensAtMiddleToPlanARoute() {
        assertEquals(MIDDLE, start.sheet.height)
        assertEquals("Plan a route", start.sheet.heading)
        assertEquals("Plan a route, middle height", start.sheet.label)
        assertNull(start.listMove)
    }

    @Test
    fun theHeadingSaysWhatTheSheetIsFor() = runTest {
        val finding = start.chooseStart(medran).also { assertEquals("Plan a route", it.sheet.heading) }.chooseEnd(mayentzet)
        assertEquals("Finding a route…", finding.sheet.heading)
        assertNull(finding.route.message)
        val found = finding.withRouteFound()
        assertEquals("8 steps", found.sheet.heading)
        assertNull(found.route.message)
        assertEquals("1 step", start.chooseStart(medran).chooseEnd("Top of Médran 2").withRouteFound().sheet.heading)

        val none = found.withLimit("Blue (easy)").withRouteFound()
        assertEquals("Plan a route", none.sheet.heading)
        assertEquals(
            "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate).",
            none.route.message,
        )
        assertEquals("Plan a route", found.routeCleared().sheet.heading)
    }

    @Test
    fun aTapGoesThroughTheHeightsWithARoute() = runTest {
        val middle = route()
        val high = middle.withSheet(middle.sheet.next)
        assertEquals("8 steps, high height", high.sheet.label)
        assertNull(high.sheet.taller)
        assertEquals(MIDDLE, high.sheet.shorter)
        val low = high.withSheet(high.sheet.next)
        assertEquals("8 steps, low height", low.sheet.label)
        assertEquals(MIDDLE, low.sheet.taller)
        assertNull(low.sheet.shorter)
        assertEquals(MIDDLE, low.sheet.next)
    }

    @Test
    fun aTapLeavesOutLowWithoutARoute() {
        assertEquals(HIGH, start.sheet.next)
        assertNull(start.sheet.shorter)
        val high = start.withSheet(HIGH)
        assertEquals(MIDDLE, high.sheet.next)
        assertEquals(MIDDLE, high.sheet.shorter)
        assertEquals(MIDDLE, start.withSheet(LOW).sheet.height)
    }

    @Test
    fun changingTheHeightChangesNothingElse() = runTest {
        val found = route()
        val high = found.withSheet(HIGH)
        assertSame(found.focus, high.focus)
        assertSame(found.overlay, high.overlay)
        assertSame(found.route, high.route)
        assertSame(found.choice, high.choice)
        assertSame(found.listMove, high.listMove)
    }

    // What changes the height by itself

    @Test
    fun aNewRouteOpensAtMiddleWithItsStepsAtTheTop() = runTest {
        for (height in listOf(MIDDLE, HIGH)) {
            val finding = start.withSheet(height).chooseStart(medran).withSheet(height).chooseEnd(mayentzet)
            assertEquals(height, finding.sheet.height)
            val found = finding.withRouteFound()
            assertEquals(MIDDLE, found.sheet.height)
            assertMovesTo(ListMove.Target.ROUTE, finding, found)
            assertEquals(false, found.listMove?.movesScreenReader)
            assertEquals("sheet-heading", found.destination)
        }
    }

    @Test
    fun aRouteFoundOnceAPositionArrivesIsNewToo() = runTest {
        val unknown = LocationState(realResort, trialBaseMapArea).checked(LocationAccess.PRECISE, 0)
        val waiting = start.chooseMyLocation(unknown).chooseEnd(mayentzet, unknown).withSheet(HIGH)
        assertEquals("route-status", waiting.destination)
        assertEquals("Plan a route", waiting.sheet.heading)
        val finding = waiting.locationChanged(phoneAt(combe))
        assertMovesTo(null, waiting, finding)
        assertEquals("sheet-heading", finding.destination)
        val found = finding.withRouteFound()
        assertEquals(MIDDLE, found.sheet.height)
        assertMovesTo(ListMove.Target.ROUTE, waiting, found)
        assertEquals("sheet-heading", found.destination)
    }

    @Test
    fun onceAPositionArrivesTheScreenReaderStillGoesToAMessage() = runTest {
        val unknown = LocationState(realResort, trialBaseMapArea).checked(LocationAccess.PRECISE, 0)
        val waiting = start.chooseMyLocation(unknown).chooseEnd("Top of Médran 4", unknown)
        assertEquals("route-status", waiting.destination)
        val finding = waiting.locationChanged(phoneAt(combe))
        assertEquals("sheet-heading", finding.destination)
        val none = finding.withRouteFound()
        assertEquals("No route found. Try another start or end.", none.route.message)
        assertEquals("route-status", none.destination)
    }

    @Test
    fun aNewLimitOrAnUpdateKeepsTheHeightAndTheList() = runTest {
        val location = phoneAt(combe)
        val fromHere = start.chooseMyLocation(location).chooseEnd(mayentzet, location).withRouteFound()
        for (height in SheetHeight.entries) {
            val limited = route().withSheet(height)
            val updated = fromHere.withSheet(height)
            for ((before, finding) in listOf(
                limited to limited.withLimit("Red (intermediate)"),
                updated to updated.routeUpdated(location),
            )) {
                assertEquals(height, finding.sheet.height)
                val found = finding.withRouteFound()
                assertEquals(height, found.sheet.height)
                assertMovesTo(null, before, found)
            }
        }
        // The same goes when there was only a message.
        val none = route().withLimit("Blue (easy)").withRouteFound().withSheet(HIGH)
        val found = none.withLimit("No limit").withRouteFound()
        assertEquals(HIGH, found.sheet.height)
        assertMovesTo(null, none, found)
    }

    @Test
    fun aLimitChosenWhileANewRouteIsBeingFoundLeavesItNew() = runTest {
        val finding = start.chooseStart(medran).chooseEnd(mayentzet).withSheet(HIGH)
        val found = finding.withLimit("Red (intermediate)").withRouteFound()
        assertEquals(MIDDLE, found.sheet.height)
        assertMovesTo(ListMove.Target.ROUTE, finding, found)
    }

    @Test
    fun aMessageIsNeverLow() = runTest {
        for ((height, expected) in listOf(LOW to MIDDLE, MIDDLE to MIDDLE, HIGH to HIGH)) {
            val found = route().withSheet(height)
            val none = found.withLimit("Blue (easy)").withRouteFound()
            assertEquals(expected, none.sheet.height)
            assertMovesTo(ListMove.Target.MESSAGE, found, none)
            assertEquals(false, none.listMove?.movesScreenReader)
        }
        val location = phoneAt(combe)
        val fromHere = start.chooseMyLocation(location).chooseEnd(mayentzet, location).withRouteFound().withSheet(LOW)
        val refused = fromHere.routeUpdated(location.checked(LocationAccess.NONE, 1000))
        assertEquals(MIDDLE, refused.sheet.height)
        assertMovesTo(ListMove.Target.MESSAGE, fromHere, refused)
    }

    @Test
    fun afterChoosingAnEndTheScreenReaderGoesToTheMessage() = runTest {
        val finding = start.chooseStart(medran).chooseEnd("Top of Médran 4")
        assertEquals("sheet-heading", finding.destination)
        val none = finding.withRouteFound()
        assertEquals(ListMove.Target.MESSAGE, none.listMove?.target)
        assertEquals(true, none.listMove?.movesScreenReader)
        assertEquals("route-status", none.destination)

        val same = start.chooseStart("Top of Rouge").chooseEnd("Top of Le Rouge")
        assertEquals("route-status", same.destination)
        assertEquals("route-start", start.chooseStart(medran).destination)
        assertEquals("route-start", none.routeCleared().destination)
    }

    @Test
    fun choosingOneThingOrShowingTheLocationGoesToMiddle() = runTest {
        for (height in SheetHeight.entries) {
            val found = route().withSheet(height)
            assertEquals(MIDDLE, found.chooseItem("Combe").sheet.height)
            assertEquals(MIDDLE, found.locationShown().sheet.height)
            assertSame(found.focus, found.locationShown().focus)
        }
        val high = start.withSheet(HIGH)
        assertEquals(MIDDLE, high.chooseStart(medran).sheet.height)
        assertEquals(MIDDLE, high.chooseEnd(medran).sheet.height)
    }

    @Test
    fun clearingKeepsTheHeightUnlessItIsLow() = runTest {
        for ((height, expected) in listOf(LOW to MIDDLE, MIDDLE to MIDDLE, HIGH to HIGH)) {
            assertEquals(expected, route().chooseItem("Combe").withSheet(height).cleared().sheet.height)
            assertEquals(expected, route().withSheet(height).routeCleared().sheet.height)
        }
    }

    @Test
    fun searchingAndCancellingKeepsTheHeight() = runTest {
        for (height in SheetHeight.entries) {
            val found = route().withSheet(height)
            assertEquals(height, found.opened().typed("combe").cancelled().sheet.height)
            assertEquals(height, found.openedForEnd().cancelled().sheet.height)
        }
    }

    @Test
    fun aNewPositionKeepsTheHeight() = runTest {
        val location = phoneAt(combe)
        val low = start.chooseMyLocation(location).chooseEnd(mayentzet, location).withRouteFound().withSheet(LOW)
        val moved = low.locationChanged(phoneAt(Point(7.2336, 46.0936)))
        assertNotSame(low, moved)
        assertEquals(LOW, moved.sheet.height)
        assertMovesTo(null, low, moved)
        assertNotNull(low.listMove)
    }

    // Sizes

    private fun layout(
        width: Double, height: Double, system: Edges = Edges(0.0, 0.0, 0.0, 0.0), search: Double = 56.0,
        credit: Double = 48.0, low: Double = 150.0,
    ) = ScreenLayout(ScreenShape(ScreenSize(width, height), system, search, credit), low)

    private val normal = layout(400.0, 870.0, Edges(0.0, 60.0, 0.0, 34.0))
    private val small = layout(320.0, 569.0, Edges(0.0, 20.0, 0.0, 0.0), search = 70.0, credit = 110.0, low = 400.0)
    private val landscape = layout(870.0, 400.0, Edges(60.0, 0.0, 60.0, 20.0), credit = 50.0)

    private fun ScreenLayout.uncoveredHeight(height: SheetHeight) = uncoveredArea(height).run { bottom - top }

    private fun assertClose(expected: Double, actual: Double) = assertEquals(expected, actual, absoluteTolerance = 0.001)

    @Test
    fun aNormalPhoneHasThreeHeights() {
        assertClose(150.0, normal.sheetHeight(LOW))
        assertClose(0.46 * 870, normal.sheetHeight(MIDDLE))
        // 64 of the map is left between the search control and the credit.
        assertClose(870.0 - 60 - 56 - 64 - 48, normal.sheetHeight(HIGH))
        assertEquals(Edges(0.0, 116.0, 0.0, normal.sheetHeight(MIDDLE) + 48), normal.covered(MIDDLE))
        assertEquals(Edges(0.0, 116.0, 0.0, 198.0), normal.covered(LOW))
    }

    @Test
    fun theMapIsAlwaysAimedAtAtLeast120() {
        assertClose(120.0, small.uncoveredHeight(MIDDLE))
        // What doesn't fit at low scrolls.
        assertClose(120.0, small.uncoveredHeight(LOW))
        assertClose(569.0 - 20 - 70 - 64 - 110, small.sheetHeight(HIGH))
        for (layout in listOf(normal, small, landscape, layout(360.0, 640.0, low = 600.0))) {
            for (height in SheetHeight.entries) {
                assertTrue(layout.uncoveredHeight(height) >= 119.999)
                assertTrue(layout.sheetHeight(HIGH) >= layout.sheetHeight(height))
            }
        }
    }

    @Test
    fun atHighTheMapIsAimedAsAtMiddle() {
        for (layout in listOf(normal, small)) {
            assertTrue(layout.sheetHeight(HIGH) > layout.sheetHeight(MIDDLE))
            assertEquals(layout.covered(MIDDLE), layout.covered(HIGH))
            assertEquals(layout.uncoveredArea(MIDDLE), layout.uncoveredArea(HIGH))
        }
    }

    @Test
    fun atHighOnlyAStripOfTheMapIsReallyInView() {
        for (layout in listOf(normal, small)) {
            for (height in listOf(LOW, MIDDLE)) assertEquals(layout.uncoveredArea(height), layout.areaInView(height))
            val strip = layout.areaInView(HIGH)
            assertEquals(layout.uncoveredArea(HIGH).copy(bottom = strip.bottom), strip)
            assertClose(64.0, strip.bottom - strip.top)
        }
        for (height in SheetHeight.entries) assertEquals(landscape.uncoveredArea(height), landscape.areaInView(height))
    }

    @Test
    fun theLocationButtonHidesOnlyAtHighInPortrait() = runTest {
        val found = route()
        for (height in SheetHeight.entries) {
            val sheet = found.withSheet(height).sheet
            val withKey = found.withSheet(height).keyTapped().sheet
            for (layout in listOf(normal, small)) {
                assertEquals(height != HIGH, layout.hasLocationButton(sheet))
                assertTrue(layout.hasLocationButton(withKey))
            }
            assertTrue(landscape.hasLocationButton(sheet))
            assertTrue(landscape.hasLocationButton(withKey))
        }
    }

    @Test
    fun theKeyFitsItsContentUpToJustOverHalfTheScreen() {
        assertClose(300.0, normal.keyHeight(300.0))
        assertClose(0.55 * 870, normal.keyHeight(2000.0))
        assertEquals(Edges(0.0, 116.0, 0.0, 348.0), normal.coveredWithKey(300.0))
        assertEquals(ScreenArea(0.0, 116.0, 400.0, 870.0 - 348), normal.areaAboveKey(300.0))
    }

    @Test
    fun theKeyLeavesAtLeast120OfTheMap() {
        assertClose(100.0, small.keyHeight(100.0))
        assertClose(569.0 - 20 - 70 - 110 - 120, small.keyHeight(2000.0))
        assertClose(120.0, small.areaAboveKey(2000.0).run { bottom - top })
        assertClose(0.0, layout(320.0, 330.0, search = 70.0, credit = 150.0).keyHeight(300.0))
    }

    @Test
    fun inLandscapeTheKeyFillsThePanel() {
        for (content in listOf(100.0, 2000.0)) {
            assertClose(400.0, landscape.keyHeight(content))
            assertEquals(landscape.covered(MIDDLE), landscape.coveredWithKey(content))
            assertEquals(landscape.uncoveredArea(MIDDLE), landscape.areaAboveKey(content))
        }
    }

    @Test
    fun landscapeHasAPanelAtTheSide() {
        assertClose(0.45 * 870, landscape.shape.size.panelWidth)
        assertClose(296.0, ScreenSize(569.0, 320.0).panelWidth)
        assertClose(400.0, ScreenSize(1000.0, 450.0).panelWidth)
        assertFalse(ScreenSize(400.0, 870.0).hasPanel)
        for (height in SheetHeight.entries) {
            assertClose(400.0, landscape.sheetHeight(height))
            assertEquals(Edges(0.45 * 870, 0.0, 60.0, 50.0), landscape.covered(height))
        }
    }

    @Test
    fun marginsShrinkOnAShortMap() {
        assertClose(32.0, normal.endMargin(MIDDLE))
        assertClose(24.0, small.endMargin(MIDDLE))
        // 160 of uncovered map, then slightly less.
        assertClose(32.0, layout(500.0, 600.0, credit = 600 * 0.54 - 56 - 160).endMargin(MIDDLE))
        assertClose(31.8, layout(500.0, 600.0, credit = 600 * 0.54 - 56 - 159).endMargin(MIDDLE))
    }

    @Test
    fun theSheetSettlesAtTheNearestHeight() = runTest {
        val (low, middle, high) = SheetHeight.entries.map(normal::sheetHeight)
        val withRoute = route().sheet
        assertEquals(LOW, normal.nearest(low + 10, withRoute))
        assertEquals(LOW, normal.nearest((low + middle) / 2 - 1, withRoute))
        assertEquals(MIDDLE, normal.nearest((low + middle) / 2 + 1, withRoute))
        assertEquals(MIDDLE, normal.nearest((middle + high) / 2 - 1, withRoute))
        assertEquals(HIGH, normal.nearest((middle + high) / 2 + 1, withRoute))
        assertEquals(MIDDLE, normal.nearest(low, start.sheet))
        assertEquals(MIDDLE, small.nearest(small.sheetHeight(LOW), withRoute), "They are the same size, and low shows less")

        assertClose(low, normal.dragged(0.0, withRoute))
        assertClose(high, normal.dragged(5000.0, withRoute))
        assertClose(300.0, normal.dragged(300.0, withRoute))
        assertClose(middle, normal.dragged(0.0, start.sheet))
    }

    @Test
    fun theRouteShouldBeOnlyWhereNothingCoversIt() {
        val area = normal.uncoveredArea(MIDDLE)
        assertEquals(
            listOf(
                ScreenArea(0.0, 0.0, 400.0, 116.0),
                ScreenArea(0.0, area.bottom, 400.0, 870.0),
                ScreenArea(340.0, area.bottom - 60, 400.0, area.bottom),
            ),
            normal.areasToKeepRouteOut(MIDDLE, buttonCorner = 60.0),
        )
        assertEquals(
            listOf(
                ScreenArea(0.0, 350.0, 870.0, 400.0),
                ScreenArea(0.0, 0.0, 0.45 * 870, 350.0),
                ScreenArea(810.0, 0.0, 870.0, 350.0),
                ScreenArea(750.0, 290.0, 810.0, 350.0),
            ),
            landscape.areasToKeepRouteOut(MIDDLE, buttonCorner = 60.0),
        )
    }
}
