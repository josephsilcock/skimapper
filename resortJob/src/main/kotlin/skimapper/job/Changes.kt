package skimapper.job

import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.Run
import skimapper.core.metresBetween
import kotlin.math.max

// The limits for changes that can be published without anyone looking at them. docs/features/036-automatic-resort-updates.md
// gives the reason for each.

/** How many runs can be added, removed or renamed: this many, or this percentage of the live runs if that is more. */
private const val FEW_RUNS = 2
private const val FEW_RUNS_PERCENT = 2

/** How much of a line must still be in the same place, from 0 to 1. */
private const val SAME_PLACE = 0.8

/** Returns what looks wrong in [new], compared with the version that is live. */
internal fun suspiciousChanges(live: ResortFile, new: ResortFile): List<Finding> = buildList {
    fun add(problem: String, items: List<String>) {
        if (items.isNotEmpty()) add(Finding(problem, items))
    }
    val mostRuns = max(FEW_RUNS, live.runs.size * FEW_RUNS_PERCENT / 100)
    fun addIfMany(what: String, items: List<String>) {
        if (items.size > mostRuns) {
            add("${items.size} runs $what. The limit is $mostRuns", items)
        }
    }

    val liveLifts = live.lifts.associateBy { it.id }
    val newLifts = new.lifts.associateBy { it.id }
    add("Lifts were added", new.lifts.filter { it.id !in liveLifts }.map(::describe))
    add("Lifts were removed", live.lifts.filter { it.id !in newLifts }.map(::describe))

    val liveRuns = live.runs.associateBy { it.id }
    val newRuns = new.runs.associateBy { it.id }
    val runs = new.runs.mapNotNull { run -> liveRuns[run.id]?.let { it to run } }
    addIfMany("were added", new.runs.filter { it.id !in liveRuns }.map(::describe))
    addIfMany("were removed", live.runs.filter { it.id !in newRuns }.map(::describe))
    addIfMany(
        "have another name",
        runs.filter { (old, run) -> old.name != run.name }
            .map { (old, run) -> "${describe(run)}. It was ${old.name?.printable() ?: "no name"}" },
    )
    add(
        "Runs became easier",
        runs.filter { (old, run) -> run.difficulty < old.difficulty }
            .map { (old, run) -> "${describe(run)}, from ${old.difficulty.name.lowercase()} to ${run.difficulty.name.lowercase()}" },
    )

    val lines = runs.map { (old, run) -> Triple(describe(run), old.line, run.line) } +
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
    addNewIn("Runs can no longer be reached from the main part, or are new and can't be", liveNetwork.runsOutside, network.runsOutside)
    addNewIn("Runs no longer have a way back to a lift, or are new and have none", liveNetwork.runsWithNoWayBack, network.runsWithNoWayBack)
}

private fun isTurnedRound(old: List<Point>, new: List<Point>) =
    metresBetween(new.first(), old.last()) < metresBetween(new.first(), old.first()) &&
        metresBetween(new.last(), old.first()) < metresBetween(new.last(), old.last())

private fun isMostlyCovered(line: List<Point>, other: List<Point>) = covered(line, other) >= length(line) * SAME_PLACE
