package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RouteFinderTest {
    private val bottom = at(0, 0)
    private val middle = at(0, 5)
    private val top = at(0, 10)

    private fun List<RouteStep>?.names() = this?.map { it.name ?: it.kind.name }

    @Test
    fun ridesUpAndSkisDown() {
        val lift = lift("Lift", bottom, top)
        val run = run("Run", top, middle, at(3, 0))

        val steps = resort(bottom, at(3, 0), listOf(run), listOf(lift)).findRoute()

        assertEquals(
            listOf(
                RouteStep(StepKind.LIFT, "Lift", null, lift.line),
                RouteStep(StepKind.RUN, "Run", Difficulty.EASY, run.line),
            ),
            steps,
        )
    }

    @Test
    fun doesNotSkiUphill() {
        assertNull(resort(bottom, top, runs = listOf(run("Run", top, bottom))).findRoute())
    }

    @Test
    fun doesNotRideALiftDown() {
        assertNull(resort(top, bottom, lifts = listOf(lift("Lift", bottom, top))).findRoute())
    }

    @Test
    fun doesNotGetOffALiftPartWay() {
        assertNull(resort(bottom, middle, lifts = listOf(lift("Lift", bottom, middle, top))).findRoute())
    }

    @Test
    fun doesNotGetOnALiftPartWay() {
        assertNull(resort(middle, top, lifts = listOf(lift("Lift", bottom, middle, top))).findRoute())
    }

    @Test
    fun changesRunsWhereTheyShareAPoint() {
        val runs = listOf(run("Upper", top, middle, at(-3, 0)), run("Lower", at(4, 9), middle, bottom))
        val steps = resort(top, bottom, runs).findRoute()

        assertEquals(listOf("Upper", "Lower"), steps.names())
        assertEquals(listOf(top, middle, bottom), routeLine(assertNotNull(steps)))
    }

    @Test
    fun doesNotChangeRunsThatOnlyCross() {
        val runs = listOf(run("Down", top, bottom), run("Across", at(-1, 5), at(1, 5)))
        assertNull(resort(top, at(1, 5), runs).findRoute())
    }

    @Test
    fun walksALinkInEitherDirection() {
        val link = walk("Link", bottom, at(1, 0))
        assertEquals(listOf("WALK"), resort(bottom, at(1, 0), links = listOf(link)).findRoute().names())
        assertEquals(listOf("WALK"), resort(at(1, 0), bottom, links = listOf(link)).findRoute().names())
    }

    @Test
    fun takesTheQuickestWayNotTheShortest() {
        // 500 metres on foot takes longer than riding 1,000 metres up and skiing 1,100 metres back.
        val steps = resort(
            start = bottom,
            end = at(5, 0),
            runs = listOf(run("Run", top, at(5, 0))),
            lifts = listOf(lift("Lift", bottom, top)),
            links = listOf(walk("Link", bottom, at(5, 0))),
        ).findRoute()

        assertEquals(listOf("Lift", "Run"), steps.names())
    }

    @Test
    fun countsTheTimeToBoardALift() {
        // Riding 500 metres is quicker than walking 100, but not once two minutes to board are added.
        val steps = resort(
            start = bottom,
            end = at(1, 0),
            lifts = listOf(lift("Lift", bottom, at(1, 2), at(1, 0))),
            links = listOf(walk("Link", bottom, at(1, 0))),
        ).findRoute()

        assertEquals(listOf("WALK"), steps.names())
    }

    @Test
    fun settlesATieTheSameWayWhateverTheOrderOfTheFile() {
        val runs = listOf(run("A", top, at(1, 5), bottom), run("B", top, at(-1, 5), bottom), run("C", top, at(1, 5), bottom))
        val routes = listOf(runs, runs.reversed(), listOf(runs[1], runs[2], runs[0])).map {
            resort(top, bottom, it).findRoute()
        }

        assertNotNull(routes[0])
        assertEquals(1, routes.distinct().size, "$routes")
    }

    @Test
    fun settlesATieBetweenRunsOnTheSamePoints() {
        val runs = listOf(run("A", top, middle, bottom), run("C", top, middle, bottom))
        for (order in listOf(runs, runs.reversed())) {
            assertEquals(listOf("A"), resort(top, bottom, order).findRoute().names())
        }
    }

    @Test
    fun joinsPiecesOfOneRunIntoOneStep() {
        val runs = listOf(run("run-1", top, middle, name = "Mix"), run("run-2", middle, bottom, name = "Mix"))
        val steps = resort(top, bottom, runs).findRoute()

        assertEquals(listOf("Mix"), steps.names())
        assertEquals(listOf(top, middle, bottom), steps?.single()?.line)
    }

    @Test
    fun keepsDifferentUnnamedRunsApart() {
        val runs = listOf(run("run-1", top, middle, name = null), run("run-2", middle, bottom, name = null))
        assertEquals(2, resort(top, bottom, runs).findRoute()?.size)
    }

    @Test
    fun findsNoRouteToSomewhereThatIsNotInTheResort() {
        assertNull(resort(top, at(9, 9), listOf(run("Run", top, bottom))).findRoute())
    }
}
