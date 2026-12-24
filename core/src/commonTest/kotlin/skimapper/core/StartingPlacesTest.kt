package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTimedValue

class StartingPlacesTest {
    private val here = metres(0, 0)

    private fun near(runs: List<Run> = emptyList(), lifts: List<Lift> = emptyList(), position: Point = here) =
        StartingPlaces(resort(here, here, runs, lifts)).near(position)

    private fun ids(runs: List<Run> = emptyList(), lifts: List<Lift> = emptyList()) = near(runs, lifts).map { it.id }

    /** A run that starts this far north, and goes further away. */
    private fun runFrom(north: Int, id: String = "run") = run(id, metres(0, north), metres(0, north + 100))

    private fun liftFrom(north: Int, id: String = "lift") = lift(id, metres(0, north), metres(0, north + 100))

    @Test
    fun aRunIsMeasuredToThePlaceBetweenTwoPointsOfItsLine() {
        val place = near(listOf(run("a", metres(-300, 30), metres(-100, 30), metres(100, 30), metres(300, 30)))).single()
        assertEquals(1, place.indexBefore)
        assertEquals(3000, place.centimetres)
        assertTrue(metresBetween(metres(0, 30), place.point) < 0.01, "${place.point}")
    }

    @Test
    fun aDiagonalRunIsMeasuredToItsClosestPlace() {
        // A degree east is shorter than a degree north here, which only matters to a line that goes both ways.
        val place = near(listOf(run("a", metres(-100, 0), metres(100, 200)))).single()
        assertTrue(metresBetween(metres(-50, 50), place.point) < 0.1, "${place.point}")
        assertTrue(place.centimetres in 7065..7077, "${place.centimetres}")
    }

    @Test
    fun aRunCanBeJoinedAtItsStartOrAtAPointOfItsLine() {
        val start = metres(0, 30)
        assertEquals(StartingPlace("a", 3000, start, 0), near(listOf(run("a", start, metres(0, 90)))).single())

        val bend = metres(0, 30)
        val bent = run("a", metres(-100, 100), bend, metres(100, 100))
        assertEquals(StartingPlace("a", 3000, bend, 1), near(listOf(bent)).single())
    }

    @Test
    fun aRunDoesNotCountAtItsEnd() {
        assertEquals(emptyList(), ids(listOf(run("a", metres(0, 100), here))))
        assertEquals(emptyList(), ids(listOf(run("a", metres(0, 100), metres(0, 20)))))
        assertEquals(emptyList(), ids(listOf(run("a", metres(0, 100), metres(0, 20), metres(0, 20)))))
        assertEquals(listOf("a"), ids(listOf(run("a", metres(0, 100), metres(0, -5)))))
    }

    @Test
    fun aRunThatEndsWhereItStartsCountsThere() {
        val place = near(listOf(run("a", here, metres(100, 0), metres(100, 100), here))).single()
        assertEquals(0, place.indexBefore)
    }

    @Test
    fun aLiftIsMeasuredToItsBottomStation() {
        val overhead = lift("overhead", metres(0, -300), metres(0, 300))
        assertEquals(StartingPlace("overhead", 30_000, metres(0, -300), 0), near(lifts = listOf(overhead)).single())
        assertEquals(listOf("run", "overhead"), ids(listOf(runFrom(200)), listOf(overhead)))
        assertEquals(emptyList(), ids(lifts = listOf(lift("top", metres(0, 600), here))))
    }

    @Test
    fun aLiftCountsAs20MetresCloser() {
        assertEquals(listOf("lift", "run"), ids(listOf(runFrom(11)), listOf(liftFrom(30))))
        assertEquals(listOf("run", "lift"), ids(listOf(runFrom(9)), listOf(liftFrom(30))))
        assertEquals(3000, near(lifts = listOf(liftFrom(30))).single().centimetres)
    }

    @Test
    fun tiesGoToALiftAndThenTheLowerId() {
        assertEquals(listOf("lift", "a"), ids(listOf(runFrom(10, "a")), listOf(liftFrom(30))))
        assertEquals(listOf("a", "b"), ids(listOf(runFrom(10, "b"), runFrom(10, "a"))))
        assertEquals(listOf("a", "b"), ids(lifts = listOf(liftFrom(10, "b"), liftFrom(10, "a"))))
    }

    @Test
    fun onlyPlacesWithin500MetresCount() {
        assertEquals(listOf("lift", "run"), ids(listOf(runFrom(500)), listOf(liftFrom(500))))
        assertEquals(emptyList(), ids(listOf(runFrom(501)), listOf(liftFrom(501))))
    }

    @Test
    fun givesEveryPlaceBestFirst() {
        assertEquals(
            listOf("lift-b", "run-a", "run-c", "lift-a", "run-b"),
            ids(
                listOf(runFrom(15, "run-a"), runFrom(400, "run-b"), runFrom(80, "run-c"), runFrom(700, "run-d")),
                listOf(liftFrom(120, "lift-a"), liftFrom(30, "lift-b")),
            ),
        )
    }

    @Test
    fun findsPlacesInALargeResortInUnder50Milliseconds() {
        fun line(index: Int) = (0..60).map { metres(index % 40 * 100 + it, index / 40 * 100 + it * 15) }
        val runs = (0 until 800).map { run("run-$it", *line(it).toTypedArray()) }
        val lifts = (800 until 1000).map { lift("lift-$it", *line(it).toTypedArray()) }
        val places = StartingPlaces(resort(here, here, runs, lifts))
        repeat(20) { places.near(here) } // Leaves out the time the JVM takes to warm up.
        val (found, time) = measureTimedValue { places.near(here) }
        assertTrue(found.isNotEmpty())
        assertTrue(time < 50.milliseconds, "It took $time")
    }
}
