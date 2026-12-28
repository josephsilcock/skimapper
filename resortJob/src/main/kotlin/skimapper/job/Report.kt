package skimapper.job

import skimapper.core.FreerideRun
import skimapper.core.Lift
import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.Run
import skimapper.core.StepKind
import skimapper.core.metresBetween
import kotlin.math.roundToInt

/** Text from OpenSkiData could hold line breaks, or codes that change the terminal. */
internal fun String.printable(): String = map { if (it.isISOControl()) ' ' else it }.joinToString("")

internal fun report(
    resort: ResortFile,
    settings: Settings,
    selection: Selection,
    directions: Directions,
    joined: Joined,
    result: CheckResult,
    record: DownloadRecord,
    ids: IdList,
): String = buildString {
    fun section(title: String, items: List<String>) {
        appendLine()
        appendLine("$title: ${items.size}")
        items.forEach { appendLine("  $it") }
    }

    appendLine("${settings.name} (${settings.id})")
    appendLine()
    appendLine("Source files, with the dates given by the server")
    for (name in listOf(RUNS_FILE, LIFTS_FILE)) appendLine("  $name: ${record.files[name]?.serverDate ?: "no date given"}")
    appendLine()
    appendLine("In the resort file")
    appendLine("  Runs: ${resort.runs.size}")
    appendLine("  Lifts: ${resort.lifts.size}")
    appendLine("  Walking links: ${resort.walkingLinks.size}")
    appendLine("  Shared points added: ${joined.sharedPointsAdded}")
    appendLine("  Freeride runs: ${resort.freeride?.runs.orEmpty().size}")
    appendLine("  Walking links for freeride runs: ${resort.freeride?.walkingLinks.orEmpty().size}")
    appendLine()
    appendLine("Left out, wholly or partly inside the area")
    for (reason in LeftOut.entries) appendLine("  ${reason.label}: ${selection.leftOut[reason] ?: 0}")
    appendLine("  runs whose name says they are closed: ${selection.closedRuns.size}")
    appendLine("  lifts whose name says they are closed: ${selection.closedLifts.size}")
    appendLine("  runs that cross its edge: ${selection.crossingRuns.size}")
    appendLine("  lifts that cross its edge: ${selection.crossingLifts.size}")
    appendLine()
    appendLine("Not joined")
    appendLine("  Places where two runs cross without a shared point: ${joined.crossings}")
    appendLine("  Pairs of lines close enough to link, but too steep or with no known height: ${joined.tooSteep}")
    appendLine()
    appendLine("Main part")
    val runsInside = resort.runs.size - result.network.runsOutside.size
    appendLine("  Lifts: ${result.network.mainPart.size} of ${resort.lifts.size}")
    appendLine("  Lifts, with freeride runs included: ${result.networkWithFreeride.mainPart.size} of ${resort.lifts.size}")
    appendLine("  Runs that can be reached from it: $runsInside of ${resort.runs.size}")
    settings.lowerLimits?.let {
        appendLine("  Lower limits: ${it.lifts}% of lifts and ${it.runs}% of runs. ${it.reason.printable()}")
    }

    appendLine()
    appendLine("IDs")
    val previous = ids.previousSource
    if (previous == null) {
        appendLine("  This is the first version of the source with a list of IDs, so there is nothing to compare with")
    } else {
        appendLine("  Compared with $RUNS_FILE: ${previous.runs}")
        appendLine("  Compared with $LIFTS_FILE: ${previous.lifts}")
        appendLine("  Kept: ${ids.kept.size}")
        section("New", ids.new.map(::describe))
        section("Back, with the ID it had before", ids.back.map(::describe))
        section("Gone", ids.gone.map(::describe))
    }
    section(
        "Uncertain, so given a new ID",
        ids.uncertain.map { (old, new) -> "${describe(new)}. It may be ${describe(old)}" },
    )

    val sources = (selection.runs + selection.freerideRuns).associateBy { ids.idOf("run", it.id) }
    val freerideRuns = resort.freeride?.runs.orEmpty()
    val named = resort.runs.map { Triple(it.id, it.name, it.line.first()) } +
        freerideRuns.map { Triple(it.id, it.name, it.line.first()) }
    section(
        "Names changed",
        named.mapNotNull { (id, name, start) ->
            val before = sources.getValue(id).name
            if (before == name) null else "$id, ${before?.printable()} -> ${describe(name, start)}"
        },
    )
    section(
        "Joined names left as they are",
        named.filter { (id, name, _) ->
            val source = sources.getValue(id)
            nameParts(name).size > 1 && source.ways.size + source.relations.size > 1
        }.map { (id, name, start) -> describe(id, name, start) },
    )

    section("Lifts outside the main part", result.network.liftsOutside.map(::describe))
    section("Runs that can't be reached from the main part", result.network.runsOutside.map(::describe))
    section(
        "Runs that can only be joined part way along",
        result.network.runsJoinedPartWay.map { (run, missed) -> "${describe(run)}, first $missed m missed" },
    )
    section("Runs with no way back to a lift", result.network.runsWithNoWayBack.map(::describe))
    section("Freeride runs", freerideRuns.map(::describe))
    section(
        "Counted as freeride because of their name",
        freerideRuns.mapNotNull { run ->
            sources.getValue(run.id).difficulty?.let { "${describe(run)}. The source says ${it.name.lowercase()}" }
        },
    )
    section(
        "Freeride runs that can't be reached from the main part, even on other freeride runs",
        result.networkWithFreeride.freerideOutside.map(::describe),
    )
    section("Freeride runs with no way back to a lift", result.networkWithFreeride.freerideWithNoWayBack.map(::describe))
    section("Runs that cross the area's edge", selection.crossingRuns.map(::describe).sorted())
    section("Lifts that cross the area's edge", selection.crossingLifts.map(::describe).sorted())
    section(
        "Left out because their name says they are closed",
        selection.closedLifts.map { "Lift: ${describe(it)}" }.sorted() + selection.closedRuns.map { "Run: ${describe(it)}" }.sorted(),
    )
    section("Reversed, because they were mapped the wrong way round", directions.reversed.sorted())
    section("Kept in the mapped direction, though it seems slightly wrong", directions.unclear.sorted())
    section("Kept in the mapped direction, because their heights aren't known", directions.unknown.sorted())
    section(
        "Hand-written links",
        settings.links.map { "${metresBetween(it.from, it.to).roundToInt()} m: ${it.reason.printable()}" },
    )
    section(
        "Steps of the example route",
        result.exampleRoute.orEmpty().map { step ->
            val metres = step.line.zipWithNext(::metresBetween).sum().roundToInt()
            val name = step.name?.printable() ?: "no name"
            val label = when (step.kind) {
                StepKind.RUN -> "Run: $name (${step.difficulty?.name?.lowercase()})"
                StepKind.LIFT -> "Lift: $name"
                StepKind.WALK -> "Walk"
            }
            "$label, $metres m"
        },
    )
}

internal fun describe(run: Run) = describe(run.id, run.name, run.line.first())
internal fun describe(run: FreerideRun) = describe(run.id, run.name, run.line.first())
internal fun describe(lift: Lift) = describe(lift.id, lift.name, lift.line.first())
private fun describe(entry: IdEntry) = describe(entry.id, entry.name, entry.line.first())

/** A line that isn't in the resort file, so it has no ID of ours. */
private fun describe(line: SourceLine) = describe(line.name, line.line.first().point)

internal fun describe(id: String, name: String?, start: Point) = "$id, ${describe(name, start)}"

private fun describe(name: String?, start: Point) =
    "${name?.printable() ?: "no name"}, starts at ${start.latitude}, ${start.longitude}"
