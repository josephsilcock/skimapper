package skimapper.job

import skimapper.core.FreerideRun
import skimapper.core.Lift
import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.RouteEnds
import skimapper.core.RouteFinder
import skimapper.core.RouteStep
import skimapper.core.Run
import skimapper.core.StepKind
import skimapper.core.metresBetween
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.measureTimedValue

/** The percentage of lifts and of runs that must join up, unless the settings give a lower one. */
internal const val USUAL_LIMIT = 90
private const val SAMPLE_ROUTES = 50

/** What can be reached from where in a finished resort file, using its freeride runs only if [withFreeride] is true. */
internal class Network(resort: ResortFile, withFreeride: Boolean = false) {
    /** The largest group of lifts where each can be reached from all the others. */
    val mainPart: List<Lift>
    val liftsOutside: List<Lift>
    val runsOutside: List<Run>

    /** Runs whose start can't be reached, with the metres that are missed before the first point that can be. */
    val runsJoinedPartWay: List<Pair<Run, Int>>
    val runsWithNoWayBack: List<Run>

    /** Both are empty without freeride runs. */
    val freerideOutside: List<FreerideRun>
    val freerideWithNoWayBack: List<FreerideRun>

    init {
        val freeride = resort.freeride.takeIf { withFreeride }
        val freerideRuns = freeride?.runs.orEmpty()
        val ways = (resort.runs.map { it.line } + freerideRuns.map { it.line }).flatMap { it.zipWithNext() } +
            resort.lifts.map { it.line.first() to it.line.last() } +
            (resort.walkingLinks + freeride?.walkingLinks.orEmpty()).flatMap { listOf(it.line.first() to it.line.last(), it.line.last() to it.line.first()) }
        val onward = ways.groupBy({ it.first }, { it.second })
        val back = ways.groupBy({ it.second }, { it.first })

        // From any lift in a group, everything that can both reach it and be reached from it is in the same group.
        val groups = mutableListOf<List<Lift>>()
        val remaining = resort.lifts.toMutableList()
        while (remaining.isNotEmpty()) {
            val lift = remaining.first()
            val after = reach(listOf(lift.line.last()), onward)
            val before = reach(listOf(lift.line.first()), back)
            val group = remaining.filter {
                it === lift || (it.line.first() in after && it.line.last() in before)
            }
            groups += group
            remaining -= group.toSet()
        }
        mainPart = groups.maxByOrNull { it.size }.orEmpty()
        liftsOutside = resort.lifts - mainPart.toSet()
        val reachable = reach(mainPart.map { it.line.last() }, onward)
        // The end of a run doesn't count, because there is nothing left to ski.
        fun firstPoint(line: List<Point>) = line.dropLast(1).indexOfFirst { it in reachable }
        val firstPoints = resort.runs.associateWith { firstPoint(it.line) }
        runsOutside = resort.runs.filter { firstPoints.getValue(it) < 0 }
        runsJoinedPartWay = resort.runs.filter { firstPoints.getValue(it) > 0 }.map { run ->
            run to run.line.take(firstPoints.getValue(run) + 1).zipWithNext(::metresBetween).sum().roundToInt()
        }
        val leadsToLift = reach(resort.lifts.map { it.line.first() }, back)
        // The way to a lift can leave the run just before its end.
        fun hasWayBack(line: List<Point>) = line.any { it in leadsToLift && metresBetween(it, line.last()) <= LINK_LIMIT }
        runsWithNoWayBack = resort.runs.filterNot { hasWayBack(it.line) }
        freerideOutside = freerideRuns.filter { firstPoint(it.line) < 0 }
        freerideWithNoWayBack = freerideRuns.filterNot { hasWayBack(it.line) }
    }

    private fun reach(from: List<Point>, ways: Map<Point, List<Point>>): Set<Point> {
        val reached = from.toMutableSet()
        val waiting = ArrayDeque(from)
        while (waiting.isNotEmpty()) {
            for (next in ways[waiting.removeFirst()].orEmpty()) if (reached.add(next)) waiting += next
        }
        return reached
    }
}

/** [problems] is empty if the resort can be used. */
internal class CheckResult(
    val network: Network,
    val networkWithFreeride: Network,
    val exampleRoute: List<RouteStep>?,
    val slowestSample: Duration?,
    val problems: List<String>,
)

internal fun check(resort: ResortFile, settings: Settings, links: List<Link>): CheckResult {
    val problems = mutableListOf<String>()

    for (link in links) {
        val limit = if (link.isHandWritten) HAND_WRITTEN_LINK_LIMIT else LINK_LIMIT
        val place = "The walking link at ${link.from.point.longitude}, ${link.from.point.latitude}"
        if (link.length > limit) problems += "$place is ${link.length.toInt()} metres long. The limit is ${limit.toInt()}"
        when {
            link.climb == null -> problems += "$place has an end with no known height"
            link.climb > CLIMB_LIMIT ->
                problems += "$place climbs ${link.climb.toInt()} metres. The limit is ${CLIMB_LIMIT.toInt()}"
        }
    }
    val expected = links.map { setOf(it.from.point, it.to.point) }.toSet()
    if (resort.walkingLinks.map { it.line.toSet() }.toSet() != expected) problems += "The file's walking links are wrong"
    val lines = resort.runs.map { it.id to it.line } + resort.lifts.map { it.id to it.line } +
        resort.walkingLinks.map { it.id to it.line }
    for ((id, line) in lines) if (line.any { it !in settings.area }) problems += "$id is partly outside the area"

    val network = Network(resort)
    val limits = settings.lowerLimits
    fun checkShare(what: String, part: Int, whole: Int, limit: Int) {
        if (part * 100 < whole * limit) problems += "The resort doesn't join up: only $part of $whole $what, under $limit%"
    }
    checkShare("lifts are in its main part", network.mainPart.size, resort.lifts.size, limits?.lifts ?: USUAL_LIMIT)
    checkShare(
        "runs can be reached from its main part",
        resort.runs.size - network.runsOutside.size, resort.runs.size, limits?.runs ?: USUAL_LIMIT,
    )

    val finder = RouteFinder(resort)
    val exampleRoute = finder.find(resort.route)
    if (exampleRoute == null) {
        problems += "There is no example route between the ends in the settings"
    } else {
        for (kind in listOf(StepKind.LIFT, StepKind.RUN)) {
            if (exampleRoute.none { it.kind == kind }) problems += "The example route has no ${kind.name.lowercase()}"
        }
    }

    val times = samplePairs(network.mainPart).map { (from, to) ->
        val (route, time) = measureTimedValue { finder.find(RouteEnds(from.line.first(), to.line.last())) }
        if (route == null) problems += "There is no route from ${from.id} to ${to.id}"
        time
    }
    return CheckResult(network, Network(resort, withFreeride = true), exampleRoute, times.maxOrNull(), problems)
}

/** The lifts to find sample routes between: spread evenly over every pair, and the same each time. */
internal fun samplePairs(mainPart: List<Lift>): List<Pair<Lift, Lift>> {
    val lifts = mainPart.sortedBy { it.id }
    val pairs = lifts.flatMap { from -> lifts.filter { it !== from }.map { from to it } }
    return if (pairs.size <= SAMPLE_ROUTES) pairs else List(SAMPLE_ROUTES) { pairs[it * pairs.size / SAMPLE_ROUTES] }
}
