package skimapper.job

import skimapper.core.FreerideRun
import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.Run
import skimapper.core.metresBetween
import kotlin.math.max

// The limits for changes that can be published without anyone looking at them. docs/features/036-automatic-resort-updates.md
// gives the reason for each, and docs/features/032-freeride-runs.md covers the checks for freeride runs.

/**
 * How many runs can be added, removed or renamed: this many, or this percentage of the live runs if that is more. Freeride
 * runs are counted by themselves, with the same limits.
 */
private const val FEW_RUNS = 2
private const val FEW_RUNS_PERCENT = 2

/** How much of a line must still be in the same place, from 0 to 1. */
private const val SAME_PLACE = 0.8

/** Returns what looks wrong in [new], compared with the version that is live. */
internal fun suspiciousChanges(live: ResortFile, new: ResortFile): List<Finding> = buildList {
    fun add(problem: String, items: List<String>) {
        if (items.isNotEmpty()) add(Finding(problem, items))
    }
    fun addIfMany(kind: String, liveCount: Int, what: String, items: List<String>) {
        val most = max(FEW_RUNS, liveCount * FEW_RUNS_PERCENT / 100)
        if (items.size > most) add("${items.size} $kind $what. The limit is $most", items)
    }
    fun wasCalled(name: String?) = "It was ${name?.printable() ?: "no name"}"

    val liveLifts = live.lifts.associateBy { it.id }
    val newLifts = new.lifts.associateBy { it.id }
    add("Lifts were added", new.lifts.filter { it.id !in liveLifts }.map(::describe))
    add("Lifts were removed", live.lifts.filter { it.id !in newLifts }.map(::describe))

    val liveRuns = live.runs.associateBy { it.id }
    val newRuns = new.runs.associateBy { it.id }
    val runs = new.runs.mapNotNull { run -> liveRuns[run.id]?.let { it to run } }
    addIfMany("runs", live.runs.size, "were added", new.runs.filter { it.id !in liveRuns }.map(::describe))
    addIfMany("runs", live.runs.size, "were removed", live.runs.filter { it.id !in newRuns }.map(::describe))
    addIfMany(
        "runs", live.runs.size, "have another name",
        runs.filter { (old, run) -> old.name != run.name }
            .map { (old, run) -> "${describe(run)}. ${wasCalled(old.name)}" },
    )

    val liveFreeride = live.freeride?.runs.orEmpty().associateBy { it.id }
    val newFreeride = new.freeride?.runs.orEmpty().associateBy { it.id }
    val freeride = newFreeride.values.mapNotNull { run -> liveFreeride[run.id]?.let { it to run } }
    addIfMany("freeride runs", liveFreeride.size, "were added", (newFreeride - liveFreeride.keys).values.map(::describe))
    addIfMany("freeride runs", liveFreeride.size, "were removed", (liveFreeride - newFreeride.keys).values.map(::describe))
    addIfMany(
        "freeride runs", liveFreeride.size, "have another name",
        freeride.filter { (old, run) -> old.name != run.name }.map { (old, run) -> "${describe(run)}. ${wasCalled(old.name)}" },
    )

    add(
        "Runs became easier",
        runs.filter { (old, run) -> run.difficulty < old.difficulty }
            .map { (old, run) -> "${describe(run)}, from ${old.difficulty.name.lowercase()} to ${run.difficulty.name.lowercase()}" } +
            new.runs.filter { it.id in liveFreeride }.map { "${describe(it)}, from freeride to ${it.difficulty.name.lowercase()}" },
    )

    val lines = runs.map { (old, run) -> Triple(describe(run), old.line, run.line) } +
        freeride.map { (old, run) -> Triple(describe(run), old.line, run.line) } +
        new.lifts.mapNotNull { lift -> liveLifts[lift.id]?.let { Triple(describe(lift), it.line, lift.line) } }
    add("Runs or lifts now go the other way", lines.filter { (_, old, line) -> isTurnedRound(old, line) }.map { it.first })
    add(
        "Runs or lifts have moved, or are now something else",
        lines.filter { (_, old, line) -> !isMostlyCovered(old, line) || !isMostlyCovered(line, old) }.map { it.first },
    )

    val liveNetwork = Network(live)
    val network = Network(new)
    val wereInMainPart = liveNetwork.mainPart.map { it.id }.toSet()
    add("Lifts are no longer in the main part", network.liftsOutside.filter { it.id in wereInMainPart }.map(::describe))
    fun addNewIn(problem: String, before: List<Run>, now: List<Run>) {
        val ids = before.map { it.id }.toSet()
        add(problem, now.filter { it.id !in ids }.map(::describe))
    }
    fun addNewFreerideIn(problem: String, before: List<FreerideRun>, now: List<FreerideRun>) {
        val ids = before.map { it.id }.toSet()
        add(problem, now.filter { it.id !in ids }.map(::describe))
    }
    addNewIn("Runs can no longer be reached from the main part, or are new and can't be", liveNetwork.runsOutside, network.runsOutside)
    addNewIn("Runs no longer have a way back to a lift, or are new and have none", liveNetwork.runsWithNoWayBack, network.runsWithNoWayBack)

    val liveWithFreeride = Network(live, withFreeride = true)
    val withFreeride = Network(new, withFreeride = true)
    addNewFreerideIn(
        "Freeride runs can no longer be reached from the main part, or are new and can't be",
        liveWithFreeride.freerideOutside, withFreeride.freerideOutside,
    )
    addNewFreerideIn(
        "Freeride runs no longer have a way back to a lift, or are new and have none",
        liveWithFreeride.freerideWithNoWayBack, withFreeride.freerideWithNoWayBack,
    )
}

private fun isTurnedRound(old: List<Point>, new: List<Point>) =
    metresBetween(new.first(), old.last()) < metresBetween(new.first(), old.first()) &&
        metresBetween(new.last(), old.first()) < metresBetween(new.last(), old.last())

private fun isMostlyCovered(line: List<Point>, other: List<Point>) = covered(line, other) >= length(line) * SAME_PLACE
