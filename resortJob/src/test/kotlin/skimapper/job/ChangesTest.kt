package skimapper.job

import skimapper.core.Difficulty
import skimapper.core.Freeride
import skimapper.core.FreerideRun
import skimapper.core.Lift
import skimapper.core.ResortFile
import skimapper.core.RouteEnds
import skimapper.core.Run
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Each check that can hold back a resort because of its data, with a change that is just inside each limit. */
class ChangesTest {
    private val bottom = At(0, 0)
    private val top = At(0, 1000)
    private val lifts = listOf(lift(1, bottom, top), lift(2, bottom, At(300, 900)), lift(3, bottom, At(-300, 900)))

    /** Goes from the top of the first lift to its bottom, and each has its own way there. */
    private fun run(number: Int, name: String? = "Run $number", difficulty: Difficulty = Difficulty.INTERMEDIATE) =
        Run("run-$number", name, difficulty, listOf(top.point, At(30 * number, 500).point, bottom.point))

    private fun lift(number: Int, vararg places: At) = Lift("lift-$number", "Lift $number", places.map { it.point })
    private fun runs(count: Int) = List(count) { run(it + 1) }
    private val waysDown = listOf(
        Run("run-1001", "From 2", Difficulty.EASY, listOf(At(300, 900).point, bottom.point)),
        Run("run-1002", "From 3", Difficulty.EASY, listOf(At(-300, 900).point, bottom.point)),
    )

    private fun resort(runs: List<Run>, lifts: List<Lift> = this.lifts) = ResortFile(
        ResortFile.FORMAT_VERSION, "Test resort", LICENCE, CREDIT, RouteEnds(bottom.point, top.point),
        runs = runs + waysDown, lifts = lifts, walkingLinks = emptyList(), country = "CH",
    )

    /** As [run], but freeride. The two can share an ID in different versions. */
    private fun freeride(number: Int, name: String? = "Run $number") = FreerideRun("run-$number", name, run(number).line)
    private fun freeride(numbers: IntRange) = numbers.map { freeride(it) }
    private fun ResortFile.with(freeride: List<FreerideRun>) = copy(freeride = Freeride(freeride, walkingLinks = emptyList()))

    private val live = resort(runs(8))

    private fun assertFine(new: ResortFile, live: ResortFile = this.live) = assertEquals(emptyList(), suspiciousChanges(live, new))

    private fun assertFinds(new: ResortFile, problem: String, vararg items: String, live: ResortFile = this.live) {
        val findings = suspiciousChanges(live, new)
        val finding = findings.singleOrNull { it.problem.startsWith(problem) }
        assertTrue(finding != null, "$findings")
        assertEquals(items.size, finding.items.size, "$finding")
        for ((expected, actual) in items.zip(finding.items)) assertContains(actual, expected)
    }

    private fun with(changed: Run) = resort(runs(8).map { if (it.id == changed.id) changed else it })
    private fun with(changed: Lift) = resort(runs(8), lifts.map { if (it.id == changed.id) changed else it })

    @Test
    fun theSameResortIsFine() = assertFine(live)

    @Test
    fun anyLiftThatWasAddedOrRemoved() {
        val added = lift(4, bottom, At(0, 990))
        assertFinds(resort(runs(8), lifts + added), "Lifts were added", "lift-4, Lift 4, starts at 46.0, 7.0")
        assertFinds(resort(runs(8), lifts.dropLast(1)), "Lifts were removed", "lift-3, Lift 3")
    }

    @Test
    fun over2RunsThatWereAddedRemovedOrRenamedInASmallResort() {
        assertFine(resort(runs(10)))
        assertFinds(resort(runs(11)), "3 runs were added. The limit is 2", "run-9, Run 9", "run-10", "run-11")
        assertFine(resort(runs(6)))
        assertFinds(resort(runs(5)), "3 runs were removed. The limit is 2", "run-6, Run 6", "run-7", "run-8")
        fun renamed(count: Int) = resort(List(8) { if (it < count) run(it + 1, "Other") else run(it + 1) })
        assertFine(renamed(2))
        assertFinds(renamed(3), "3 runs have another name. The limit is 2", "run-1, Other, starts at 46.0089932, 7.0. It was Run 1", "run-2", "run-3")
    }

    @Test
    fun over2PercentOfTheRunsInALargeResort() {
        // With the two ways down, 365 runs.
        val large = resort(runs(363))
        fun renamed(count: Int) = resort(List(363) { if (it < count) run(it + 1, null) else run(it + 1) })
        assertFine(resort(runs(370)), large)
        assertFine(resort(runs(356)), large)
        assertFine(renamed(7), large)
        for ((new, problem) in listOf(resort(runs(371)) to "were added", resort(runs(355)) to "were removed", renamed(8) to "have another name")) {
            assertEquals(listOf("8 runs $problem. The limit is 7"), suspiciousChanges(large, new).map { it.problem })
        }
    }

    @Test
    fun anyRunThatBecameEasier() {
        assertFine(with(run(1, difficulty = Difficulty.ADVANCED)))
        assertFinds(with(run(1, difficulty = Difficulty.EASY)), "Runs became easier", "from intermediate to easy")
    }

    @Test
    fun anyRunOrLiftThatNowGoesTheOtherWay() {
        assertFinds(with(run(1).let { it.copy(line = it.line.reversed()) }), "Runs or lifts now go the other way", "run-1")
        assertFinds(with(lift(2, At(300, 900), bottom)), "Runs or lifts now go the other way", "lift-2")
        // Only one end has moved nearer to where the other was.
        val straight = run(1)
        for (line in listOf(listOf(At(30, 400).point, bottom.point), listOf(top.point, At(30, 600).point))) {
            val problems = suspiciousChanges(live, with(straight.copy(line = line))).map { it.problem }
            assertFalse(problems.any { "go the other way" in it }, "$problems")
        }
        // It ends where it starts, so its ends don't show which way it goes.
        val loop = run(1).copy(line = listOf(top.point, At(300, 500).point, bottom.point, top.point))
        assertFine(with(loop), with(loop))
    }

    @Test
    fun anyRunOrLiftThatIsUnder80PercentInTheSamePlace() {
        fun straight(metres: Int) = run(1).copy(line = listOf(top.point, At(0, 1000 - metres).point, bottom.point))
        val before = with(straight(500))
        // The old line is 1,000 metres long, and up to 20 metres past the end of the new one is still beside it.
        fun shortened(metres: Int) = with(run(1).copy(line = listOf(At(0, metres).point, bottom.point)))
        fun moved(new: ResortFile, old: ResortFile) = suspiciousChanges(old, new).filter { it.problem.startsWith("Runs or lifts have moved") }
        assertEquals(emptyList(), moved(shortened(790), before))
        assertContains(moved(shortened(770), before).single().items.single(), "run-1")
        assertEquals(emptyList(), moved(before, shortened(790)))
        assertContains(moved(before, shortened(770)).single().items.single(), "run-1")
        assertFinds(with(lift(2, bottom, At(-300, 900))), "Runs or lifts have moved", "lift-2")
    }

    @Test
    fun anyLiftThatIsNoLongerInTheMainPart() {
        val cutOff = resort(runs(8)).let { it.copy(runs = it.runs.filter { run -> run.id != "run-1001" }) }
        assertFinds(cutOff, "Lifts are no longer in the main part", "lift-2, Lift 2")
        assertFine(cutOff, cutOff)
    }

    @Test
    fun anyRunThatCanNoLongerBeReachedOrHasNoWayBack() {
        val unreachable = Run("run-20", "Unreachable", Difficulty.EASY, listOf(At(600, 900).point, bottom.point))
        val deadEnd = Run("run-21", "Dead end", Difficulty.EASY, listOf(top.point, At(900, 0).point))
        val withBoth = resort(runs(8) + unreachable + deadEnd)
        assertFinds(withBoth, "Runs can no longer be reached from the main part", "run-20, Unreachable")
        assertFinds(withBoth, "Runs no longer have a way back to a lift", "run-21, Dead end")
        assertFine(withBoth, withBoth)

        val dead = with(run(1).copy(line = listOf(top.point, At(30, 500).point)))
        assertFinds(dead, "Runs no longer have a way back to a lift", "run-1, Run 1")
        val high = with(run(1).copy(line = listOf(At(30, 990).point, At(30, 500).point, bottom.point)))
        assertFinds(high, "Runs can no longer be reached from the main part", "run-1, Run 1")
    }

    @Test
    fun over2FreerideRunsThatWereAddedRemovedOrRenamed() {
        val before = live.with(freeride(21..28))
        assertFine(live.with(freeride(21..22)))
        assertFinds(live.with(freeride(21..23)), "3 freeride runs were added. The limit is 2", "run-21, Run 21", "run-22", "run-23")
        assertFine(live.with(freeride(21..26)), before)
        assertFinds(live.with(freeride(21..25)), "3 freeride runs were removed. The limit is 2", "run-26", "run-27", "run-28", live = before)
        assertFinds(live, "8 freeride runs were removed", *Array(8) { "run-${21 + it}" }, live = before)
        fun renamed(count: Int) = live.with((21..28).map { if (it < 21 + count) freeride(it, "Other") else freeride(it) })
        assertFine(renamed(2), before)
        assertFinds(renamed(3), "3 freeride runs have another name", "run-21, Other, starts at 46.0089932, 7.0. It was Run 21", "run-22", "run-23", live = before)
        // Each kind is counted by itself.
        assertFine(resort(runs(10)).with(freeride(21..22)))
    }

    @Test
    fun over2PercentOfManyFreerideRuns() {
        val before = live.with(freeride(2001..2150))
        assertFine(live.with(freeride(2001..2153)), before)
        assertFine(live.with(freeride(2004..2150)), before)
        assertFinds(live.with(freeride(2001..2154)), "4 freeride runs were added. The limit is 3", *Array(4) { "run-215" }, live = before)
    }

    @Test
    fun anyFreerideRunThatIsNowOrdinary() {
        val before = resort(runs(7)).with(listOf(freeride(8)))
        assertFinds(resort(runs(8)), "Runs became easier", "run-8, Run 8, starts at 46.0089932, 7.0, from freeride to intermediate", live = before)
    }

    @Test
    fun aRunThatIsNowFreerideCountsAsRemovedAndAdded() {
        assertFine(resort(runs(6)).with(freeride(7..8)))
        val problems = suspiciousChanges(live, resort(runs(5)).with(freeride(6..8))).map { it.problem }
        assertEquals(listOf("3 runs were removed. The limit is 2", "3 freeride runs were added. The limit is 2"), problems)
    }

    @Test
    fun anyFreerideRunThatTurnsRoundOrMoves() {
        val before = live.with(listOf(freeride(21)))
        fun changed(vararg places: At) = live.with(listOf(freeride(21).copy(line = places.map { it.point })))
        assertFinds(changed(bottom, At(630, 500), top), "Runs or lifts now go the other way", "run-21", live = before)
        assertFinds(changed(top, At(-300, 500), bottom), "Runs or lifts have moved", "run-21", live = before)
        assertFine(changed(top, At(632, 500), bottom), before)
    }

    @Test
    fun anyFreerideRunThatCanNoLongerBeReachedOrHasNoWayBack() {
        val upper = FreerideRun("run-31", "Upper", listOf(top.point, At(900, 500).point))
        val lower = FreerideRun("run-32", "Lower", listOf(At(900, 500).point, bottom.point))
        val both = live.with(listOf(upper, lower))
        assertFine(both)
        val unreachable = "Freeride runs can no longer be reached from the main part"
        val noWayBack = "Freeride runs no longer have a way back to a lift"
        assertFinds(live.with(listOf(lower)), unreachable, "run-32, Lower", live = both)
        assertFinds(live.with(listOf(upper)), noWayBack, "run-31, Upper", live = both)
        // The same if they are new.
        assertFinds(live.with(listOf(lower)), unreachable, "run-32, Lower")
        assertFinds(live.with(listOf(upper)), noWayBack, "run-31, Upper")
        assertFine(live.with(listOf(upper)), live.with(listOf(upper)))
    }

    @Test
    fun everyReasonIsGivenAndNamesStayOnOneLine() {
        val name = "A\n::error::name"
        val new = resort(runs(5) + run(20, name), lifts.dropLast(1))
        assertEquals(
            listOf("Lifts were removed", "3 runs were removed. The limit is 2"),
            suspiciousChanges(live, new).map { it.problem }.take(2),
        )
        val renamed = with(run(1, name, Difficulty.EASY))
        assertFinds(renamed, "Runs became easier", "run-1, A ::error::name, starts at")
    }
}
