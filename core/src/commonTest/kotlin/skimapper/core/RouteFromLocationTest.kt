package skimapper.core

import kotlinx.coroutines.test.runTest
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTimedValue

/** Routes that start where the user is. The places in Verbier match maestro/steps/check-route-from-location.yaml. */
class RouteFromLocationTest {
    private val verbier = realResort
    private val openingArea = MapArea.around(verbier.runs.flatMap { it.line } + verbier.lifts.flatMap { it.line })
    private val opened = searchState(verbier)

    private val combe = Point(7.2508, 46.0931)
    private val medran = Point(7.2336, 46.0936)
    private val mayentzet = "Bottom of Mayentzet"

    private val finding = "Finding your location…"
    private val stillFinding = "Still finding your location. This can take longer indoors."
    private val refused = "SkiMapper can't see your location. Allow it in Settings, or choose another start."
    private val off = "Location is turned off on this phone. Turn it on in Settings, or choose another start."
    private val approximate =
        "Your location is approximate. Allow precise location in Settings, or choose another start."
    private val inaccurate = "Your location isn't accurate enough yet to start a route."
    private val outside = "You're outside the area of this map. Choose another start."
    private val nowhere = "There is nowhere to start within 500 metres. Choose another start."
    private val caution =
        "Check where you are before you set off. Your location may not be exact, and the ground in between may not be safe."
    private val moved = "You've moved. Update the route to start from where you are now."

    private fun phone(access: LocationAccess = LocationAccess.PRECISE, resort: ResortFile = verbier) =
        LocationState(resort, trialBaseMapArea).started(0).checked(access, 0)

    private fun LocationState.at(point: Point, accuracy: Double = 5.0, time: Long = 0, now: Long = time) =
        located(Position(point.latitude, point.longitude, accuracy, time, isFallback = false), now)

    /** What the list says about the route apart from its steps, without the button that updates it. */
    private fun SearchState.notes() =
        (route.aboveSteps + route.belowSteps).filter { it.id != "update-route" && it.id != "route-status" }.map { it.label }

    private fun ids(rows: List<ListRow>) = rows.map { it.id }

    private fun SearchState.start() = route.belowSteps.first()

    private fun SearchState.stepNames() = route.steps.map { it.title.substringAfter(". ") }

    private fun assertShowsNoRoute(state: SearchState) {
        assertEquals(emptyList(), state.route.steps)
        for (source in listOf(MapSource.ROUTE, MapSource.ROUTE_ENDS)) {
            val drawn = Json.parseToJsonElement(state.overlay.geoJson.getValue(source)).jsonObject
            assertEquals(0, drawn.getValue("features").jsonArray.size)
        }
        assertFalse("Route" in state.key.map { it.words })
    }

    private suspend fun routeFrom(point: Point, end: String, limit: String? = null): SearchState {
        val limited = if (limit == null) opened else opened.withLimit(limit)
        val location = phone().at(point)
        return limited.chooseMyLocation(location).chooseEnd(end, location).withRouteFound()
    }

    // Choosing it

    @Test
    fun isOfferedForTheStartUntilSomethingIsTyped() {
        val searching = opened.openedForStart()
        assertEquals(listOf(ListRow("result-my-location", "My location", null)), searching.results.map { it.row })
        assertEquals("Type the name of a run or lift.", searching.status)
        assertEquals("6 results", searching.typed("medran").status)
        assertFalse(searching.typed("medran").results.any { it.isMyLocation })
        assertEquals(emptyList(), searching.typed(" ").results)
        assertEquals(1, searching.typed("medran").typed("").results.size)
        assertEquals(emptyList(), opened.openedForEnd().results)
        assertEquals(emptyList(), opened.opened().results)
    }

    @Test
    fun choosingItFillsTheStartWithoutMovingTheMap() {
        for (location in listOf(phone().at(combe), phone(), phone(LocationAccess.NONE), phone(LocationAccess.OFF))) {
            val chosen = opened.chooseMyLocation(location)
            assertFalse(chosen.isOpen)
            assertEquals("From, My location", chosen.route.startButton.label)
            assertEquals("route-start", chosen.choice?.elementId)
            assertEquals(true, chosen.choice?.isMyLocation)
            assertSame(opened.focus, chosen.focus)
            assertNull(chosen.route.status)
            assertEquals(emptyList(), chosen.route.aboveSteps + chosen.route.belowSteps)
            assertFalse(chosen.route.canUpdate)
            assertTrue(chosen.route.canClear)

            val tapped = location.searchChanged(opened, chosen).tapped(location.access, 0)
            assertTrue(tapped.rows.isNotEmpty(), "It should show the section")
            assertNull(tapped.move)
            assertNull(tapped.at(medran, time = 1000).move)
        }
        assertEquals(false, opened.chooseStart("Bottom of Médran 2").choice?.isMyLocation)
    }

    @Test
    fun choosingItStopsAnEarlierTapFromMovingTheMap() {
        val waiting = phone().tapped(LocationAccess.PRECISE, 0)
        val chosen = waiting.searchChanged(opened, opened.chooseMyLocation(waiting)).tapped(LocationAccess.PRECISE, 0)
        assertNull(chosen.at(combe).move)
        assertNotNull(chosen.tapped(LocationAccess.PRECISE, 0).at(combe).move)
    }

    // The routes in Verbier

    @Test
    fun startsPartWayDownARun() = runTest {
        val found = routeFrom(combe, mayentzet)
        assertEquals("3 steps", found.route.status)
        assertEquals(
            listOf(
                "1. Combe, Run, Red (intermediate)",
                "2. Unnamed run, Red (intermediate)",
                "3. Walk, About 20 metres",
            ),
            found.route.steps.map { it.label },
        )
        assertEquals(
            listOf(ListRow("route-caution", caution, null)),
            found.route.aboveSteps,
        )
        assertEquals(
            listOf(
                ListRow("route-starts-at", "Starts on Combe, Run, Red (intermediate)", "About 10 metres away when this route was found"),
                ListRow("update-route", "Update route", null),
            ),
            found.route.belowSteps,
        )
        assertEquals("sheet-heading", found.destination)

        val line = routeLine(found.route.foundSteps)
        assertTrue(metresBetween(combe, line.first()) <= 10)
        assertEquals(MapArea.around(line + combe), found.focus.area)
        assertEquals("Route", found.key.last().words)
    }

    @Test
    fun startsAtALiftThatIsNotTheClosestIfOnlyThatHasARoute() = runTest {
        val found = routeFrom(medran, "Top of Médran 4")
        assertEquals("1 step", found.route.status)
        assertEquals("Starts at Médran 4, Lift", found.start().title)
        assertTrue(found.start().detail in listOf(20, 30).map { "About $it metres away when this route was found" })
    }

    @Test
    fun theLimitCoversTheFirstRun() = runTest {
        val blue = routeFrom(Point(7.2432, 46.0923), "Bottom of Combe", "Blue (easy)")
        assertEquals("Starts on Route des Ruinettes, Run, Blue (easy)", blue.start().title)
        assertEquals(listOf("Route des Ruinettes", "Etiértses", "Chemin de Daboné"), blue.stepNames())

        val black = routeFrom(Point(7.2485, 46.0943), mayentzet, "Red (intermediate)")
        assertEquals(
            "No route without runs harder than Red (intermediate). There is one if you choose Black (advanced).",
            black.route.status,
        )
        assertEquals(emptyList(), black.notes())
        assertTrue(black.route.canUpdate)
        assertEquals(openingArea, black.focus.area)
        assertShowsNoRoute(black)
        val allowed = black.withLimit("Black (advanced)", phone().at(Point(7.2485, 46.0943))).withRouteFound()
        assertTrue(allowed.route.steps.isNotEmpty())
    }

    @Test
    fun updatesTheRouteOnlyWhenAsked() = runTest {
        val found = routeFrom(combe, mayentzet)
        val location = phone().at(combe).at(medran, time = 1000)
        val outOfDate = found.locationChanged(location)
        assertEquals(listOf("route-moved", "update-route", "route-caution"), ids(outOfDate.route.aboveSteps))
        assertEquals(moved, outOfDate.route.aboveSteps.first().title)
        assertEquals(listOf("route-starts-at"), ids(outOfDate.route.belowSteps), "It should offer to update only once")
        assertEquals(found.route.steps, outOfDate.route.steps)
        assertSame(found.focus, outOfDate.focus)
        assertSame(found.overlay, outOfDate.overlay)
        assertNull(outOfDate.route.request)

        val updating = outOfDate.routeUpdated(location)
        assertEquals("Finding a route…", updating.route.status)
        assertEquals(emptyList(), updating.notes())
        assertTrue(updating.route.canUpdate)
        assertSame(found.focus, updating.focus, "The map should move only once")
        assertSame(found.choice, updating.choice, "The list and screen reader should stay where they are")
        assertSame(updating, updating.routeUpdated(location))

        val updated = updating.withRouteFound()
        assertEquals("8 steps", updated.route.status)
        assertEquals("Starts at Médran 2, Lift", updated.start().title)
        assertEquals(2, updated.notes().size)
        val chosen = opened.chooseStart("Bottom of Médran 2").chooseEnd(mayentzet).withRouteFound()
        assertEquals(chosen.route.steps, updated.route.steps)
    }

    // When there is no route from the position

    private fun assertWaits(words: String, location: LocationState) {
        val both = opened.chooseEnd(mayentzet).chooseMyLocation(location)
        val shown = location.searchChanged(opened, both).tapped(location.access, 0).let(both::locationChanged)
        for (state in listOf(shown, opened.chooseMyLocation(location).chooseEnd(mayentzet, location))) {
            assertEquals(words, state.route.status)
            assertTrue(state.route.isWaitingForLocation)
            assertNull(state.route.request)
            assertEquals(emptyList(), state.notes())
            assertTrue(state.route.canUpdate)
            assertEquals(openingArea, state.focus.area)
            assertShowsNoRoute(state)
        }
    }

    @Test
    fun saysWhyItCannotStartYet() {
        assertWaits(finding, phone())
        assertWaits(refused, phone(LocationAccess.NONE))
        assertWaits(off, phone(LocationAccess.OFF))
        assertWaits(approximate, phone(LocationAccess.APPROXIMATE).at(combe))
        assertWaits(inaccurate, phone().at(combe, accuracy = 100.1))
        assertWaits(nowhere, phone().at(Point(7.2200, 46.0950)))
        assertWaits(outside, phone().at(Point(6.1432, 46.2044)))
    }

    @Test
    fun saysThatItIsFindingTheLocationWhileThePhoneAsks() {
        val none = phone(LocationAccess.NONE)
        val chosen = opened.chooseEnd(mayentzet).chooseMyLocation(none)
        assertEquals(finding, chosen.route.status)

        val asking = none.searchChanged(opened, chosen)
        assertSame(chosen, chosen.locationChanged(asking.checked(LocationAccess.NONE, 5000)))
        assertEquals(refused, chosen.locationChanged(asking.tapped(LocationAccess.NONE, 6000)).route.status)

        val allowed = asking.tapped(LocationAccess.PRECISE, 6000)
        assertSame(chosen, chosen.locationChanged(allowed))
        assertNotNull(chosen.locationChanged(allowed.at(combe, time = 7000)).route.request)
    }

    @Test
    fun saysWhenFindingTheLocationIsSlow() {
        val waiting = opened.chooseMyLocation(phone()).chooseEnd(mayentzet, phone())
        fun status(location: LocationState) = waiting.locationChanged(location).route.status
        assertEquals(finding, status(phone().checked(LocationAccess.PRECISE, 29_999)))
        assertEquals(stillFinding, status(phone().checked(LocationAccess.PRECISE, 30_000)))

        // The position is too old after 60 seconds, and the wait for the next one is slow 30 seconds later.
        val old = phone().at(combe)
        assertEquals("Finding a route…", status(old.checked(LocationAccess.PRECISE, 60_000)))
        assertEquals(finding, status(old.checked(LocationAccess.PRECISE, 60_001)))
        val stale = old.checked(LocationAccess.PRECISE, 60_001).checked(LocationAccess.PRECISE, 89_999)
        assertEquals(finding, status(stale))
        assertEquals(stillFinding, status(stale.checked(LocationAccess.PRECISE, 90_000)))
    }

    @Test
    fun findsTheRouteByItselfOnceItCan() = runTest {
        val far = phone().at(Point(7.2200, 46.0950))
        var state = opened.chooseMyLocation(far).chooseEnd(mayentzet, far)
        val away = far.at(Point(6.1432, 46.2044), time = 1000)
        state = state.locationChanged(away)
        assertEquals(outside, state.route.status)

        val here = away.at(combe, time = 2000)
        val searching = state.locationChanged(here)
        assertEquals("Finding a route…", searching.route.status)
        assertSame(state.choice, searching.choice)
        assertEquals("3 steps", searching.withRouteFound().route.status)
    }

    @Test
    fun neverStartsFromAnOldOrInaccuratePosition() = runTest {
        val good = phone().at(combe)
        val old = good.checked(LocationAccess.PRECISE, 60_001)
        val poor = good.at(combe, accuracy = 100.1, time = 1000)
        val found = routeFrom(combe, mayentzet)
        for ((location, words) in listOf(old to finding, poor to inaccurate)) {
            val states = listOf(
                opened.chooseMyLocation(location).chooseEnd(mayentzet, location),
                opened.chooseEnd(mayentzet).chooseMyLocation(location),
                found.chooseMyLocation(location),
                found.chooseEnd("Bottom of Combe", location),
                found.withLimit("Red (intermediate)", location),
                found.routeUpdated(location),
            )
            for (state in states) {
                assertEquals(words, state.route.status)
                assertNull(state.route.request)
                assertEquals(openingArea, state.focus.area)
                assertShowsNoRoute(state)
                assertNotNull(state.locationChanged(location.at(combe, time = 61_000)).route.request)
            }
        }
        assertNotNull(found.routeUpdated(good.at(combe, accuracy = 100.0, time = 1000)).route.request)
        assertNotNull(found.routeUpdated(good.checked(LocationAccess.PRECISE, 60_000)).route.request)
    }

    // Made-up resorts, laid out in metres

    /** A run going north, and another way down from its middle. */
    private val main = run("main", metres(0, 0), metres(0, 500), metres(0, 1000), difficulty = Difficulty.INTERMEDIATE)
    private val side = run("side", metres(0, 500), metres(400, 500))
    private val small = resort(metres(0, 0), metres(0, 1000), listOf(main, side), listOf(lift("up", metres(0, 1000), metres(0, 0))))

    private fun ResortFile.from(position: Point, end: Point, limit: RouteLimit = RouteLimit.NONE) =
        RouteFinder(this).run { findFrom(placesNear(position), end, limit) }

    @Test
    fun skisOnlyTheRestOfTheRun() {
        val route = assertNotNull(small.from(metres(20, 200), metres(0, 1000)))
        assertEquals(listOf("main"), route.steps.map { it.name })
        val line = route.steps.single().line
        assertTrue(metresBetween(metres(0, 200), line.first()) < 0.1)
        assertEquals(listOf(metres(0, 500), metres(0, 1000)), line.drop(1))
    }

    @Test
    fun neverGoesBackUpTheRun() {
        assertEquals(
            listOf("main", "up"),
            small.from(metres(0, 200), metres(0, 0))?.steps?.map { it.name },
        )
        assertNull(small.copy(lifts = emptyList()).from(metres(0, 200), metres(0, 0)))
    }

    @Test
    fun canLeaveTheRunAtItsNextPoint() {
        assertEquals(listOf("main", "side"), small.from(metres(0, 200), metres(400, 500))?.steps?.map { it.name })
        // Past that point, the only way there is round by the lift.
        assertEquals(
            listOf("main", "up", "main", "side"),
            small.from(metres(0, 600), metres(400, 500))?.steps?.map { it.name },
        )
    }

    @Test
    fun startsExactlyAtAPointOfTheRun() {
        val route = assertNotNull(small.copy(runs = listOf(main)).from(metres(0, 500), metres(0, 1000)))
        assertEquals(listOf(metres(0, 500), metres(0, 1000)), route.steps.single().line)
    }

    @Test
    fun startsOnTheLastStretch() {
        val route = assertNotNull(small.from(metres(0, 900), metres(0, 1000)))
        assertEquals(2, route.steps.single().line.size)
        assertEquals(metres(0, 1000), route.steps.single().line.last())
    }

    private val end = metres(0, 2000)

    /** A run that starts this far east of the user and is this long, ending in the same place as the others. */
    private fun runFrom(east: Int, id: String = "run-$east", detour: Int = 0, difficulty: Difficulty = Difficulty.EASY) =
        run(id, metres(east, 0), metres(east + detour, 1000), end, difficulty = difficulty)

    private fun startOf(vararg runs: Run, limit: RouteLimit = RouteLimit.NONE): String? =
        resort(metres(0, 0), end, runs.toList()).from(metres(0, 0), end, limit)?.place?.id

    @Test
    fun considersPlacesUpTo50MetresFurtherThanTheClosest() {
        val closest = run("closest", metres(0, -10), metres(0, -300))
        assertEquals("run-60", startOf(closest, runFrom(60)))
        assertNull(startOf(closest, runFrom(61)))
    }

    @Test
    fun countsTheWalkToTheStart() {
        // 30 metres on foot take as long as skiing 180.
        assertEquals("run-10", startOf(runFrom(10), runFrom(40)))
        assertEquals("run-10", startOf(runFrom(10, detour = 300), runFrom(40)))
        assertEquals("run-40", startOf(runFrom(10, detour = 600), runFrom(40)))
    }

    @Test
    fun theFirstOfATieWins() {
        assertEquals("a", startOf(runFrom(10, "b"), runFrom(10, "a")))
        assertEquals("a", startOf(runFrom(10, "a"), runFrom(10, "b")))
    }

    @Test
    fun theLimitCanRuleOutTheClosestPlace() {
        val black = runFrom(10, "black", difficulty = Difficulty.ADVANCED)
        assertEquals("black", startOf(black, runFrom(40)))
        assertEquals("run-40", startOf(black, runFrom(40), limit = RouteLimit.INTERMEDIATE))
        assertNull(startOf(black, runFrom(61), limit = RouteLimit.INTERMEDIATE))
    }

    @Test
    fun namesTheLowestLimitThatHelpsFromAnyPlace() = runTest {
        val resort = resort(
            metres(0, 0), end,
            listOf(
                runFrom(10, "black", difficulty = Difficulty.ADVANCED),
                runFrom(40, "red", difficulty = Difficulty.INTERMEDIATE),
            ),
        )
        val location = phone(resort = resort).at(metres(0, 0))
        val none = searchState(resort).withLimit("Blue (easy)").chooseMyLocation(location)
            .chooseEnd("Bottom of red", location).withRouteFound()
        assertEquals(
            "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate).",
            none.route.status,
        )
    }

    /** With the end this far away, in a resort where the closest place to start is that end. */
    private fun endAt(north: Int): SearchState {
        val resort = resort(metres(0, 0), metres(0, 0), listOf(run("Run", metres(0, north), metres(0, north + 500))))
        val location = phone(resort = resort).at(metres(0, 0))
        return searchState(resort).chooseMyLocation(location).chooseEnd("Top of Run", location)
    }

    @Test
    fun saysWhenTheEndIsWithin50Metres() = runTest {
        val close = endAt(50)
        assertEquals("The end is only about 50 metres away, in a straight line.", close.route.status)
        assertEquals(listOf(caution), close.notes())
        assertFalse(close.route.isWaitingForLocation)
        assertTrue(close.route.canUpdate)
        assertShowsNoRoute(close)

        val further = endAt(51)
        assertEquals("Finding a route…", further.route.status)
        // There is nothing to ski or ride to the only place to start, because it is the end.
        val found = further.withRouteFound()
        assertEquals("The end is only about 60 metres away, in a straight line.", found.route.status)
        assertEquals(listOf(caution), found.notes())
        assertShowsNoRoute(found)
    }

    @Test
    fun saysThatTheEndIsCloseInVerbier() {
        val location = phone().at(medran)
        val close = opened.chooseMyLocation(location).chooseEnd("Bottom of Médran 2", location)
        assertEquals("The end is only about 10 metres away, in a straight line.", close.route.status)
        assertEquals(openingArea, close.focus.area)
    }

    @Test
    fun aMessageComesFirstAndUpdateRouteIsBelowIt() = runTest {
        val refusedRoute = phone(LocationAccess.NONE).let { opened.chooseMyLocation(it).chooseEnd(mayentzet, it) }
            .run { locationChanged(phone(LocationAccess.NONE)) }
        assertEquals(listOf("route-status"), ids(refusedRoute.route.aboveSteps))
        assertEquals(refused, refusedRoute.route.aboveSteps.single().title)
        assertEquals(listOf("update-route"), ids(refusedRoute.route.belowSteps))

        val close = endAt(50)
        assertEquals(listOf("route-status", "route-caution"), ids(close.route.aboveSteps))
        assertEquals(listOf("update-route"), ids(close.route.belowSteps))
        val away = close.locationChanged(phone().at(metres(0, 400), time = 1000))
        assertEquals(listOf("route-status", "route-moved", "update-route", "route-caution"), ids(away.route.aboveSteps))
        assertEquals(emptyList(), away.route.belowSteps)

        val chosen = opened.chooseStart("Bottom of Médran 2").chooseEnd(mayentzet).withRouteFound()
        assertEquals(emptyList(), chosen.route.aboveSteps + chosen.route.belowSteps)
        assertEquals(emptyList(), chosen.route.atLow(hasLargeText = false))
    }

    @Test
    fun theLowSheetKeepsTheWarning() = runTest {
        val found = routeFrom(combe, mayentzet)
        assertEquals(listOf(ListRow("route-caution", caution, null)), found.route.atLow(hasLargeText = false))
        assertEquals(
            listOf(ListRow("route-caution", "Check where you are before you set off.", null)),
            found.route.atLow(hasLargeText = true),
        )

        val location = phone().at(medran, time = 1000)
        val outOfDate = found.locationChanged(location)
        assertEquals(listOf("route-moved", "update-route", "route-caution"), ids(outOfDate.route.atLow(hasLargeText = false)))
        assertEquals("You've moved.", outOfDate.route.atLow(hasLargeText = false).first().title)
        // With large text, the rest may not fit on a small phone.
        assertEquals(listOf("route-caution", "route-moved", "update-route"), ids(outOfDate.route.atLow(hasLargeText = true)))
        // The sheet fits its content, so it would jump if the warning went while the route is found again.
        assertEquals(listOf(caution), outOfDate.routeUpdated(location).route.atLow(hasLargeText = false).map { it.title })
    }

    @Test
    fun announcesWhereTheRouteStarts() = runTest {
        assertEquals(
            "3 steps. Starts on Combe, Run, Red (intermediate). About 10 metres away when this route was found.",
            routeFrom(combe, mayentzet).route.announcement,
        )
        assertEquals(refused, opened.chooseMyLocation(phone()).chooseEnd(mayentzet, phone(LocationAccess.NONE)).route.announcement)
        val chosen = opened.chooseStart("Bottom of Médran 2").chooseEnd(mayentzet)
        assertEquals("Finding a route…", chosen.route.announcement)
        assertEquals("8 steps", chosen.withRouteFound().route.announcement)
        assertNull(opened.route.announcement)
    }

    // As the user moves

    private suspend fun smallRoute(end: String = "Bottom of main"): Pair<SearchState, LocationState> {
        val location = phone(resort = small).at(metres(0, 200))
        return searchState(small).chooseMyLocation(location).chooseEnd(end, location).withRouteFound() to location
    }

    @Test
    fun saysThatTheUserHasMovedMoreThan50Metres() = runTest {
        val (found, location) = smallRoute()
        assertSame(found, found.locationChanged(location.at(metres(0, 250), time = 1000)))
        val gone = found.locationChanged(location.at(metres(0, 251), time = 1000))
        assertEquals(listOf(moved) + found.notes(), gone.notes())
        // It stays, even back where they were.
        assertSame(gone, gone.locationChanged(location.at(metres(0, 200), time = 2000)))
        assertEquals(found.notes(), gone.routeUpdated(location).withRouteFound().notes())
        assertEquals(emptyList(), gone.routeCleared().notes())
    }

    @Test
    fun onlyAGoodPositionCountsAsHavingMoved() = runTest {
        val (found, location) = smallRoute()
        val far = metres(0, 400)
        assertSame(found, found.locationChanged(location.at(far, accuracy = 100.1, time = 1000)))
        assertSame(found, found.locationChanged(location.at(far, time = 1000).checked(LocationAccess.PRECISE, 61_001)))
        assertSame(found, found.locationChanged(phone(LocationAccess.APPROXIMATE, small).at(far)))
        assertNotSame(found, found.locationChanged(location.at(far, accuracy = 100.0, time = 1000)))
        // Even to somewhere that no route can start.
        assertNotSame(found, found.locationChanged(location.at(Point(6.1432, 46.2044), time = 1000)))
    }

    @Test
    fun saysThatTheUserHasMovedWithoutARouteToo() = runTest {
        val (close, location) = smallRoute().let { (found, location) -> found.chooseEnd("Top of side", location) to location }
        val none = searchState(small.copy(lifts = emptyList())).chooseMyLocation(location)
            .chooseEnd("Top of main", location).withRouteFound()
        assertEquals("No route found. Try another start or end.", none.route.status)
        val nearEnd = location.at(metres(0, 960), time = 1000)
        val atEnd = close.chooseEnd("Bottom of main", nearEnd)
        assertEquals("The end is only about 40 metres away, in a straight line.", atEnd.route.status)

        val far = location.at(metres(0, 400), time = 2000)
        assertEquals(listOf(moved), none.locationChanged(far).notes())
        assertEquals(listOf(moved, caution), atEnd.locationChanged(far).notes())
    }

    @Test
    fun movingWhileTheRouteIsBeingFoundIsShownWithTheRoute() = runTest {
        val location = phone(resort = small).at(metres(0, 200))
        val searching = searchState(small).chooseMyLocation(location).chooseEnd("Bottom of main", location)
        val gone = searching.locationChanged(location.at(metres(0, 400), time = 1000))
        assertSame(searching.route.request, gone.route.request, "New positions shouldn't start another search")
        assertEquals(emptyList(), gone.notes())
        assertEquals(moved, gone.withRouteFound().notes().first())
    }

    @Test
    fun aRouteStaysWhenTheLocationIsLost() = runTest {
        val (found, location) = smallRoute()
        for (access in listOf(LocationAccess.NONE, LocationAccess.OFF, LocationAccess.APPROXIMATE)) {
            assertSame(found, found.locationChanged(location.checked(access, 1000)))
        }
        val removed = location.checked(LocationAccess.NONE, 1000)
        assertEquals(refused, found.routeUpdated(removed).route.status)
        assertEquals(refused, found.withLimit("Red (intermediate)", removed).route.status)
    }

    @Test
    fun aNewEndOrLimitStartsFromWhereTheUserIsNow() = runTest {
        val (found, location) = smallRoute()
        val now = location.at(metres(0, 700), time = 1000)
        val changes = listOf(
            found.chooseMyLocation(now),
            found.chooseEnd("Bottom of main", now),
            found.withLimit("Red (intermediate)", now),
            found.routeUpdated(now),
        )
        for (changed in changes) {
            val start = changed.withRouteFound().route.foundSteps.first().line.first()
            assertTrue(metresBetween(metres(0, 700), start) < 0.1)
        }
    }

    @Test
    fun updatingKeepsTheSelectedItemAndTheMapOnIt() = runTest {
        val (found, location) = smallRoute()
        val selected = found.chooseItem("side")
        val updated = selected.routeUpdated(location).withRouteFound()
        assertEquals(selected.selected, updated.selected)
        assertSame(selected.focus, updated.focus)
        assertSame(selected.focus, selected.routeUpdated(phone(resort = small)).focus)
        assertEquals(found.focus.area, updated.cleared().focus.area)
    }

    // Doing something else meanwhile

    @Test
    fun aPositionThatArrivesAfterClearingChangesNothing() = runTest {
        for (state in listOf(opened.chooseMyLocation(phone()).chooseEnd(mayentzet, phone()), routeFrom(combe, mayentzet))) {
            val cleared = state.routeCleared()
            assertEquals("From, Choose a start", cleared.route.startButton.label)
            assertEquals("Route cleared.", cleared.clearing?.announcement)
            assertEquals("route-start", cleared.clearing?.elementId)
            assertFalse(cleared.route.canUpdate)
            assertSame(cleared, cleared.locationChanged(phone().at(medran, time = 1000)))
        }
    }

    @Test
    fun aPositionThatArrivesAfterAnotherChoiceIsUsedOnlyForThatChoice() = runTest {
        val waiting = opened.chooseMyLocation(phone()).chooseEnd(mayentzet, phone())
        val here = phone().at(medran)
        val newEnd = waiting.chooseEnd("Top of Médran 4", phone()).locationChanged(here).withRouteFound()
        assertEquals(listOf("Médran 4"), newEnd.stepNames())

        val limited = waiting.withLimit("Red (intermediate)", phone()).locationChanged(here).withRouteFound()
        assertEquals("7 steps", limited.route.status)

        val another = waiting.chooseStart("Bottom of Médran 2").withRouteFound()
        assertEquals("8 steps", another.route.status)
        assertEquals(emptyList(), another.notes())
        assertFalse(another.route.canUpdate)
        assertSame(another, another.locationChanged(phone().at(combe)))
        assertSame(another, another.routeUpdated(here))
    }

    @Test
    fun ignoresTheAnswerFromAnEarlierPosition() = runTest {
        val there = phone().at(combe)
        val first = opened.chooseMyLocation(there).chooseEnd(mayentzet, there)
        val lateAnswer = assertNotNull(first.route.request).find()
        val second = first.chooseMyLocation(there.at(medran, time = 1000))
        assertSame(second, second.answered(lateAnswer))
        assertEquals("8 steps", second.withRouteFound().route.status)
    }

    // What a screen reader is told about the location

    @Test
    fun announcesTheLocationIfOnlyTheStartIsChosen() {
        val waiting = phone().let { it.searchChanged(opened, opened.chooseMyLocation(it)) }.tapped(LocationAccess.PRECISE, 0)
        assertEquals(finding, waiting.announcement)
        val located = waiting.announced().at(combe, time = 1000)
        assertEquals("Nearest: Combe, Run, Red (intermediate), About 10 metres away", located.announcement)
        assertNull(located.announced().at(medran, time = 2000).announcement)
    }

    @Test
    fun announcesOnlyTheRouteIfBothEndsAreChosen() {
        val chosen = opened.chooseEnd(mayentzet).chooseMyLocation(phone())
        val both = phone().searchChanged(opened, chosen).tapped(LocationAccess.PRECISE, 0)
        assertNull(both.announcement)
        assertNull(both.at(combe, time = 1000).announcement)
    }

    @Test
    fun announcesNothingMoreAboutTheLocationOnceTheStartHasGoneOrThereIsAnEnd() {
        val chosen = opened.chooseMyLocation(phone())
        val waiting = phone().searchChanged(opened, chosen).tapped(LocationAccess.PRECISE, 0).announced()
        for (later in listOf(chosen.routeCleared(), chosen.chooseStart(mayentzet), chosen.chooseEnd(mayentzet, phone()))) {
            assertNull(waiting.searchChanged(chosen, later).at(combe, time = 1000).announcement)
        }
        // The button's own result is still announced.
        val tapped = waiting.tapped(LocationAccess.PRECISE, 0).announced()
        assertNotNull(tapped.searchChanged(chosen, chosen.routeCleared()).at(combe, time = 1000).announcement)
    }

    // All of Verbier

    /** On and beside the runs and lifts. */
    private val positions = (verbier.runs.map { it.line } + verbier.lifts.map { it.line })
        .map { middle(it) }
        .map { Point(it.longitude + 0.0002, it.latitude) } + listOf(combe, medran)

    @Test
    fun keepsEveryLimitFromAllOverVerbier() = runTest(timeout = 5.minutes) {
        val searching = opened.openedForEnd()
        val names = (verbier.runs.map { it.name } + verbier.lifts.map { it.name }).filterNotNull().distinct()
        val ends = names.flatMap { searching.typed(it).results }.map { assertNotNull(it.point) }.distinct()
        val finder = RouteFinder(verbier)
        var found = 0
        var helped = 0
        for (position in positions) {
            val places = finder.placesNear(position)
            for (end in ends) {
                for (limit in RouteLimit.entries) {
                    val answer = RouteRequest(finder, RouteEnds(position, end), limit, isFromUser = true).find()
                    for (step in answer.steps.orEmpty()) {
                        assertTrue(step.difficulty?.let(limit::allows) ?: true, "$step with the limit $limit")
                    }
                    if (answer.steps != null) found++
                    answer.helpful?.let {
                        helped++
                        assertNotNull(finder.findFrom(places, end, it))
                    }
                }
            }
        }
        assertTrue(found > 1000 && helped > 100, "Found $found, and $helped with another limit")
    }

    @Test
    fun isQuickEnough() = runTest {
        val finder = RouteFinder(verbier)
        val mayentzetBottom = verbier.lifts.single { it.name == "Mayentzet" }.line.first()
        val medran4Top = verbier.lifts.single { it.name == "Médran 4" }.line.last()
        val route = RouteRequest(finder, RouteEnds(medran, mayentzetBottom), RouteLimit.NONE, isFromUser = true)
        // No limit helps from here, so it has to try them all.
        val none = RouteRequest(finder, RouteEnds(combe, medran4Top), RouteLimit.NOVICE, isFromUser = true)
        route.find() // Leaves out the time the JVM takes to load the code.
        none.find()
        val (found, time) = measureTimedValue { route.find() }
        assertNotNull(found.route)
        assertTrue(time < 100.milliseconds, "It took $time")
        val (notFound, noneTime) = measureTimedValue { none.find() }
        assertNull(notFound.route)
        assertNull(notFound.helpful)
        assertTrue(noneTime < 200.milliseconds, "It took $noneTime")
    }
}
