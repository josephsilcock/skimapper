package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Nothing in the app shows or uses freeride runs, so a resort with them must look and behave as it does without. */
class FreerideTest {
    private val without = realResort

    /** Far from the ordinary runs, and a short cut from the top of the first lift to the bottom of the last. */
    private val with = without.copy(
        freeride = Freeride(
            listOf(
                FreerideRun("run-freeride", "Jean Blanc", listOf(without.lifts.first().line.last(), without.lifts.last().line.first())),
                FreerideRun("run-remote", "Remote", listOf(remote, Point(remote.longitude, remote.latitude - 0.001))),
            ),
            listOf(WalkingLink("walk-freeride", listOf(without.lifts.first().line.first(), without.lifts.last().line.last()))),
        ),
    )

    private val remote get() = metres(8_000, 8_000)

    private fun ready(resort: ResortFile) =
        ResortScreen.Ready(resort, trialBaseMapArea, mapStyle = "", loadedFrom = "", LimitStore(temporaryDirectory()))

    @Test
    fun theMapKeyAndListAreTheSame() {
        val (before, after) = ready(without) to ready(with)
        assertEquals(before.resortGeoJson, after.resortGeoJson)
        assertEquals(before.mapArea, after.mapArea)
        assertEquals(before.runs, after.runs)
        assertEquals(before.lifts, after.lifts)
        assertEquals(mapKey(without, hasRoute = true), mapKey(with, hasRoute = true))
    }

    @Test
    fun searchFindsTheSame() {
        val (before, after) = ResortSearch(without) to ResortSearch(with)
        assertEquals(emptyList(), after.find("Jean Blanc"))
        assertEquals(emptyList(), after.findEnds("Remote"))
        for (text in listOf("a", "e", "Mix", "Médran", "run")) {
            assertEquals(before.find(text).map { it.row }, after.find(text).map { it.row }, text)
            assertEquals(before.findEnds(text).map { it.row to it.point }, after.findEnds(text).map { it.row to it.point }, text)
        }
    }

    @Test
    fun routesAreTheSame() {
        val (before, after) = RouteFinder(without) to RouteFinder(with)
        for (from in without.lifts) {
            for (to in without.lifts) {
                val ends = RouteEnds(from.line.first(), to.line.last())
                for (limit in RouteLimit.entries) assertEquals(before.find(ends, limit), after.find(ends, limit), "${from.id} ${to.id}")
            }
        }
        val run = with.freeride!!.runs.last()
        assertNull(after.find(RouteEnds(run.line.first(), run.line.last())))
    }

    @Test
    fun theNearestRunOrLiftIsTheSame() {
        val (before, after) = StartingPlaces(without) to StartingPlaces(with)
        assertEquals(emptyList(), after.near(remote))
        val places = without.lifts.flatMap { it.line } + with.freeride!!.runs.first().line.let { (top, bottom) ->
            (1..9).map { Point(top.longitude + (bottom.longitude - top.longitude) * it / 10, top.latitude + (bottom.latitude - top.latitude) * it / 10) }
        }
        assertTrue(places.any { before.near(it).isNotEmpty() })
        for (place in places) assertEquals(before.near(place), after.near(place))
    }
}
