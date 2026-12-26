package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RoutePlanTest {
    private val resort = realResort
    private val openingArea = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })
    private val start = searchState(resort)

    private val medran = "Bottom of Médran 2"
    private val mayentzet = "Bottom of Mayentzet"
    private val noRoute = "No route found. Try another start or end."

    private suspend fun exampleRoute() = start.chooseStart(medran).chooseEnd(mayentzet).withRouteFound()

    private fun SearchState.features(source: String): List<JsonElement> =
        Json.parseToJsonElement(overlay.geoJson.getValue(source)).jsonObject.getValue("features").jsonArray

    private fun coordinates(feature: JsonElement) =
        feature.jsonObject.getValue("geometry").jsonObject.getValue("coordinates").jsonArray

    private fun point(coordinates: JsonElement): Point {
        val (longitude, latitude) = coordinates.jsonArray.map { it.jsonPrimitive.double }
        return Point(longitude, latitude)
    }

    private fun assertShowsNoRoute(state: SearchState) {
        assertEquals(emptyList(), state.route.steps)
        assertEquals(emptyList(), state.features(MapSource.ROUTE))
        assertEquals(emptyList(), state.features(MapSource.ROUTE_ENDS))
        assertFalse("Route" in state.key.map { it.words })
    }

    @Test
    fun startsWithNothingChosen() {
        assertEquals("From, Choose a start", start.route.startButton.label)
        assertEquals("To, Choose an end", start.route.endButton.label)
        assertNull(start.route.status)
        assertNull(start.route.request)
        assertFalse(start.route.canClear)
        assertShowsNoRoute(start)
    }

    @Test
    fun choosingAnEndSearchesForTheTwoEndsOfEachResult() {
        val searching = start.openedForStart()
        assertTrue(searching.isOpen)
        assertEquals("Choose a start", searching.prompt)
        assertEquals("Type the name of a run or lift.", searching.status)
        assertEquals("6 results", searching.typed("medran").status)
        assertEquals("No runs or lifts match “xyz”.", searching.typed("xyz").status)

        assertEquals("Choose an end", start.openedForEnd().prompt)
        assertEquals("6 results", start.openedForEnd().typed("medran").status)

        assertEquals("Search runs and lifts", start.opened().prompt)
        assertEquals("3 results", start.opened().typed("medran").status)
    }

    @Test
    fun theFirstEndFillsItsButtonAndLeavesTheMapAlone() {
        val chosen = start.chooseStart(medran)
        assertFalse(chosen.isOpen)
        assertEquals("From, Bottom of Médran 2, Lift", chosen.route.startButton.label)
        assertEquals("To, Choose an end", chosen.route.endButton.label)
        assertEquals("route-start", chosen.choice?.elementId)
        assertTrue(chosen.route.canClear)
        assertNull(chosen.route.status)
        assertNull(chosen.route.request)
        assertSame(start.focus, chosen.focus)
        assertShowsNoRoute(chosen)

        val end = start.chooseEnd("Bottom of Combe")
        assertEquals("To, Bottom of Combe, Run, Red (intermediate)", end.route.endButton.label)
        assertEquals("route-end", end.choice?.elementId)
        assertSame(start.focus, end.focus)
    }

    @Test
    fun saysThatItIsFindingTheRouteWithoutMovingTheMapYet() {
        val finding = start.chooseStart(medran).chooseEnd(mayentzet)
        assertEquals("Finding a route…", finding.route.status)
        assertEquals("route-status", finding.choice?.elementId)
        assertSame(start.focus, finding.focus)
        assertShowsNoRoute(finding)
    }

    @Test
    fun listsNumberedStepsInEitherOrderOfChoosing() = runTest {
        val expected = listOf(
            ListRow("step-1", "1. Médran 2", "Lift"),
            ListRow("step-2", "2. Walk", "About 40 metres"),
            ListRow("step-3", "3. Mix", "Run, Red (intermediate)"),
            ListRow("step-4", "4. Route des Ruinettes", "Run, Blue (easy)"),
            ListRow("step-5", "5. Les Profs", "Run, Black (advanced)"),
            ListRow("step-6", "6. Combe", "Run, Red (intermediate)"),
            ListRow("step-7", "7. Unnamed run", "Run, Red (intermediate)"),
            ListRow("step-8", "8. Walk", "About 20 metres"),
        )
        for (found in listOf(exampleRoute(), start.chooseEnd(mayentzet).chooseStart(medran).withRouteFound())) {
            assertEquals("8 steps", found.route.status)
            assertEquals(expected, found.route.steps)
            assertNull(found.route.request)
        }
    }

    @Test
    fun usesTheCountrysWordsInTheSteps() = runTest {
        val found = searchState(resort.copy(country = "US"))
            .chooseStart(medran).chooseEnd(mayentzet).withRouteFound()
        assertEquals("Run, Black diamond (advanced)", found.route.steps[4].detail)
    }

    @Test
    fun drawsTheWholeRouteAndItsEndsAndMovesTheMapThere() = runTest {
        val found = exampleRoute()
        val expected = routeLine(assertNotNull(resort.findRoute()))
        val line = coordinates(found.features(MapSource.ROUTE).single()).map(::point)
        assertEquals(expected, line)
        assertEquals(MapArea.around(expected), found.focus.area)
        assertEquals(84, found.focus.sideMargin)

        val ends = found.features(MapSource.ROUTE_ENDS)
        assertEquals(
            listOf("Start" to resort.route.start, "End" to resort.route.end),
            ends.map { end ->
                val name = end.jsonObject.getValue("properties").jsonObject.getValue("name").jsonPrimitive.content
                name to point(coordinates(end))
            },
        )
        assertEquals(start.key.map { it.words } + "Route", found.key.map { it.words })
    }

    @Test
    fun putsTheWordsForTheTwoEndsOnOppositeSides() = runTest {
        // The text's anchor is the side of it that touches the marker.
        fun anchors(state: SearchState) = state.features(MapSource.ROUTE_ENDS).map {
            it.jsonObject.getValue("properties").jsonObject.getValue("text-anchor").jsonPrimitive.content
        }
        assertEquals(listOf("top", "bottom"), anchors(exampleRoute()), "Mayentzet is further north")
        val south = start.chooseStart(medran).chooseEnd("Top of Médran 2").withRouteFound()
        assertEquals(listOf("bottom", "top"), anchors(south))
    }

    @Test
    fun aNewEndReplacesTheRoute() = runTest {
        val finding = exampleRoute().chooseEnd("Top of Médran 2")
        assertShowsNoRoute(finding)

        val found = finding.withRouteFound()
        assertEquals("1 step", found.route.status)
        assertEquals(listOf(ListRow("step-1", "1. Médran 2", "Lift")), found.route.steps)
        val lift = resort.lifts.single { it.name == "Médran 2" }
        assertEquals(MapArea.around(lift.line), found.focus.area)
    }

    @Test
    fun removesTheEarlierRouteWhenThereIsNoNewOne() = runTest {
        val none = exampleRoute().chooseEnd("Top of Médran 4").withRouteFound()
        assertEquals(noRoute, none.route.status)
        assertEquals("From, Bottom of Médran 2, Lift", none.route.startButton.label)
        assertEquals(openingArea, none.focus.area)
        assertShowsNoRoute(none)
    }

    @Test
    fun saysWhenBothEndsAreTheSamePoint() = runTest {
        val same = exampleRoute().chooseStart("Top of Rouge").chooseEnd("Top of Le Rouge")
        assertEquals("The start and end are the same place.", same.route.status)
        assertNull(same.route.request)
        assertEquals("route-status", same.choice?.elementId)
        assertEquals(openingArea, same.focus.area)
        assertShowsNoRoute(same)
    }

    @Test
    fun ignoresTheAnswerForAnEndThatHasSinceChanged() = runTest {
        val first = start.chooseStart(medran).chooseEnd(mayentzet)
        val second = first.chooseEnd("Top of Médran 2")
        val lateAnswer = assertNotNull(first.route.request).find()

        assertSame(second, second.answered(lateAnswer))
        val found = second.withRouteFound()
        assertEquals("1 step", found.route.status)
        assertSame(found, found.answered(lateAnswer))

        val cleared = first.routeCleared()
        assertSame(cleared, cleared.answered(lateAnswer))
    }

    @Test
    fun anAnswerLeavesAnOpenSearchAlone() = runTest {
        val searching = start.chooseStart(medran).chooseEnd(mayentzet).openedForEnd().typed("combe")
        val found = searching.withRouteFound()
        assertTrue(found.isOpen)
        assertEquals("combe", found.text)
        assertEquals(searching.results, found.results)
        assertEquals("8 steps", found.route.status)
    }

    @Test
    fun cancellingChangesNothing() = runTest {
        val found = exampleRoute()
        val cancelled = found.openedForStart().typed("combe").cancelled()
        assertFalse(cancelled.isOpen)
        assertEquals("", cancelled.text)
        assertSame(found.route, cancelled.route)
        assertSame(found.focus, cancelled.focus)
        assertSame(found.overlay, cancelled.overlay)
        assertSame(found.choice, cancelled.choice)
        assertEquals("", found.openedForStart().text, "A filled button should search from an empty field")
    }

    @Test
    fun aSelectedItemIsShownWithTheRouteUntilItIsCleared() = runTest {
        val found = exampleRoute()
        val selected = found.chooseItem("Combe")
        assertEquals("selected", selected.choice?.elementId)
        assertEquals(3, selected.features(MapSource.HIGHLIGHT).size)
        assertSame(found.route, selected.route)
        assertEquals(found.features(MapSource.ROUTE), selected.features(MapSource.ROUTE))
        assertEquals(found.key, selected.key)
        assertNotSame(found.focus, selected.focus)
        assertEquals(32, selected.focus.sideMargin)

        val cleared = selected.cleared()
        assertNull(cleared.selected)
        assertEquals(emptyList(), cleared.features(MapSource.HIGHLIGHT))
        assertSame(found.route, cleared.route)
        assertEquals(found.focus.area, cleared.focus.area)
        assertEquals(84, cleared.focus.sideMargin)
        assertNotSame(found.focus, cleared.focus)
    }

    @Test
    fun choosingAnEndRemovesTheSelectedItem() = runTest {
        val first = start.chooseItem("Combe").chooseStart(medran)
        assertNull(first.selected)
        assertEquals(emptyList(), first.features(MapSource.HIGHLIGHT))
        assertEquals(openingArea, first.focus.area)

        val second = first.chooseItem("Combe").chooseEnd(mayentzet)
        assertNull(second.selected)
        assertEquals(emptyList(), second.features(MapSource.HIGHLIGHT))
        assertEquals(exampleRoute().focus.area, second.withRouteFound().focus.area)
    }

    @Test
    fun aRouteFoundAfterSelectingAnItemLeavesTheMapOnTheItem() = runTest {
        val selected = start.chooseStart(medran).chooseEnd(mayentzet).chooseItem("Combe")
        val found = selected.withRouteFound()
        assertSame(selected.focus, found.focus)
        assertEquals(1, found.features(MapSource.ROUTE).size)
        assertEquals(3, found.features(MapSource.HIGHLIGHT).size)
    }

    @Test
    fun clearingTheRouteEmptiesBothEndsAndReturnsToTheOpeningView() = runTest {
        val finding = start.chooseStart(medran).chooseEnd(mayentzet)
        for (state in listOf(finding, finding.withRouteFound())) {
            val cleared = state.routeCleared()
            assertEquals("From, Choose a start", cleared.route.startButton.label)
            assertEquals("To, Choose an end", cleared.route.endButton.label)
            assertNull(cleared.route.status)
            assertFalse(cleared.route.canClear)
            assertEquals(openingArea, cleared.focus.area)
            assertEquals(32, cleared.focus.sideMargin)
            assertNotSame(state.focus, cleared.focus)
            assertShowsNoRoute(cleared)
        }
    }

    @Test
    fun clearingTheRouteLeavesASelectedItemAndTheMapAlone() = runTest {
        val selected = exampleRoute().chooseItem("Combe")
        val cleared = selected.routeCleared()
        assertEquals(selected.selected, cleared.selected)
        assertEquals(3, cleared.features(MapSource.HIGHLIGHT).size)
        assertSame(selected.focus, cleared.focus)
        assertShowsNoRoute(cleared)
        assertEquals(openingArea, cleared.cleared().focus.area)
    }

    @Test
    fun clearingOnlyOneEndDoesNotMoveTheMap() {
        val cleared = start.chooseStart(medran).routeCleared()
        assertFalse(cleared.route.canClear)
        assertSame(start.focus, cleared.focus)
    }

    private fun SearchState.stepNames() = route.steps.map { it.title.substringAfter(". ") }

    @Test
    fun startsWithNoLimit() {
        assertEquals("Hardest runs, No limit", start.route.limitButton.label)
        assertEquals("route-limit", start.route.limitButton.id)
    }

    @Test
    fun aLimitChangesTheRouteWithoutChoosingTheEndsAgain() = runTest {
        val unlimited = exampleRoute()
        val finding = unlimited.withLimit("Red (intermediate)")
        assertEquals("Hardest runs, Red (intermediate)", finding.route.limitButton.label)
        assertEquals("Finding a route…", finding.route.status)
        assertShowsNoRoute(finding)
        assertSame(unlimited.focus, finding.focus, "The map should move only once")

        val found = finding.withRouteFound()
        assertEquals("7 steps", found.route.status)
        assertEquals(
            listOf(
                "1. Médran 2, Lift",
                "2. Walk, About 40 metres",
                "3. Mix, Run, Red (intermediate)",
                "4. Route des Ruinettes, Run, Blue (easy)",
                "5. Combe, Run, Red (intermediate)",
                "6. Unnamed run, Run, Red (intermediate)",
                "7. Walk, About 20 metres",
            ),
            found.route.steps.map { it.label },
        )
        assertEquals(MapArea.around(routeLine(found.route.foundSteps)), found.focus.area)
        assertNotSame(unlimited.focus, found.focus)

        assertEquals(unlimited.route.steps, found.withLimit("No limit").withRouteFound().route.steps)
    }

    @Test
    fun saysWhichLimitWouldHelp() = runTest {
        val none = exampleRoute().withLimit("Blue (easy)").withRouteFound()
        assertEquals(
            "No route without runs harder than Blue (easy). There is one if you choose Red (intermediate).",
            none.route.status,
        )
        assertEquals("Hardest runs, Blue (easy)", none.route.limitButton.label)
        assertEquals(openingArea, none.focus.area)
        assertShowsNoRoute(none)
        assertEquals("7 steps", none.withLimit("Red (intermediate)").withRouteFound().route.status)

        val fis = start.withLimit("Red (intermediate)").chooseStart("Top of FIS").chooseEnd("Bottom of FIS")
        assertEquals(
            "No route without runs harder than Red (intermediate). There is one if you choose Black (advanced).",
            fis.withRouteFound().route.status,
        )
    }

    @Test
    fun namesNoOtherLimitWhenNoneWouldHelp() = runTest {
        val none = start.withLimit("Red (intermediate)").chooseStart(medran).chooseEnd("Top of Médran 4")
        assertEquals(noRoute, none.withRouteFound().route.status)
    }

    @Test
    fun eachLimitGivesItsOwnRouteDownCombe() = runTest {
        val unlimited = start.chooseStart("Top of Combe").chooseEnd("Bottom of Combe")
        assertEquals(listOf("Les Profs", "Combe"), unlimited.withRouteFound().stepNames())
        assertEquals(listOf("Combe"), unlimited.withLimit("Red (intermediate)").withRouteFound().stepNames())
        assertEquals(
            listOf("Route des Ruinettes", "Etiértses", "Chemin de Daboné"),
            unlimited.withLimit("Blue (easy)").withRouteFound().stepNames(),
        )
    }

    @Test
    fun aLimitWithoutBothEndsOnlyChangesItsButton() {
        for (state in listOf(start, start.chooseStart(medran))) {
            val limited = state.withLimit("Blue (easy)")
            assertEquals("Hardest runs, Blue (easy)", limited.route.limitButton.label)
            assertEquals(state.route.startButton.label, limited.route.startButton.label)
            assertNull(limited.route.status)
            assertNull(limited.route.request)
            assertEquals(state.route.canClear, limited.route.canClear)
            assertSame(state.focus, limited.focus)
            assertSame(state.choice, limited.choice)
        }
    }

    @Test
    fun theSamePlaceIsTheSamePlaceWhateverTheLimit() {
        val same = start.chooseStart("Top of Rouge").chooseEnd("Top of Le Rouge")
        val limited = same.withLimit("Green (novice)")
        assertEquals("The start and end are the same place.", limited.route.status)
        assertNull(limited.route.request)
        assertSame(same.focus, limited.focus)
    }

    @Test
    fun choosingTheCurrentLimitAgainChangesNothing() = runTest {
        val found = exampleRoute().withLimit("Red (intermediate)").withRouteFound()
        assertSame(found, found.withLimit("Red (intermediate)"))
    }

    @Test
    fun aNewLimitDoesNotMoveTheListOrScreenReader() = runTest {
        val unlimited = exampleRoute()
        assertSame(unlimited.choice, unlimited.withLimit("Red (intermediate)").withRouteFound().choice)
    }

    @Test
    fun ignoresTheAnswerForALimitThatHasSinceChanged() = runTest {
        val first = start.chooseStart(medran).chooseEnd(mayentzet)
        val second = first.withLimit("Red (intermediate)")
        val lateAnswer = assertNotNull(first.route.request).find()
        assertSame(second, second.answered(lateAnswer))

        val third = second.withLimit("No limit")
        assertSame(third, third.answered(assertNotNull(second.route.request).find()))
        assertSame(third, third.answered(lateAnswer), "It is for the same limit, but from an older request")
        assertEquals("8 steps", third.withRouteFound().route.status)
    }

    @Test
    fun aNewLimitKeepsTheSelectedItemAndTheMapOnIt() = runTest {
        val selected = exampleRoute().chooseItem("Combe")
        val found = selected.withLimit("Red (intermediate)").withRouteFound()
        assertEquals("7 steps", found.route.status)
        assertEquals(selected.selected, found.selected)
        assertEquals(3, found.features(MapSource.HIGHLIGHT).size)
        assertSame(selected.focus, found.focus)
        assertEquals(MapArea.around(routeLine(found.route.foundSteps)), found.cleared().focus.area)

        val none = found.withLimit("Blue (easy)").withRouteFound()
        assertEquals(selected.selected, none.selected)
        assertSame(selected.focus, none.focus)
    }

    @Test
    fun clearingTheRouteAndChangingAnEndKeepTheLimit() = runTest {
        val limited = exampleRoute().withLimit("Red (intermediate)").withRouteFound()
        val cleared = limited.routeCleared()
        assertEquals("From, Choose a start", cleared.route.startButton.label)
        assertEquals("Hardest runs, Red (intermediate)", cleared.route.limitButton.label)
        assertFalse(cleared.route.canClear)

        assertEquals("7 steps", cleared.chooseStart(medran).chooseEnd(mayentzet).withRouteFound().route.status)
    }

    @Test
    fun roundsWalksUpToTheNextTenMetres() {
        assertEquals("About 10 metres", Wording.walkLength(0.4))
        assertEquals("About 20 metres", Wording.walkLength(19.2))
        assertEquals("About 40 metres", Wording.walkLength(40.0))
        assertEquals("About 50 metres", Wording.walkLength(40.1))
    }

    @Test
    fun namesStepsWithoutANameByTheirKind() = runTest {
        val state = searchState(
            resort(
                start = at(0, 0),
                end = at(0, 1),
                runs = listOf(run("down", at(0, 9), at(5, 5))),
                lifts = listOf(lift("up", at(0, 0), at(0, 5)), Lift("next", null, listOf(at(0, 5), at(0, 9)))),
            ),
        )
        val found = state.chooseStart("Bottom of up").chooseEnd("Bottom of down").withRouteFound()
        assertEquals(listOf("1. up", "2. Unnamed lift", "3. down"), found.route.steps.map { it.title })
    }
}
