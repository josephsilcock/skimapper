package skimapper.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sqrt

internal enum class StepKind { RUN, LIFT, WALK }

/** One instruction in a route, with the line it follows. */
internal data class RouteStep(
    val kind: StepKind,
    val name: String?,
    val difficulty: Difficulty?,
    val line: List<Point>,
)

/** A route, and the place near the user that it starts from, or null if the user chose the start themselves. */
internal class FoundRoute(val steps: List<RouteStep>, val place: StartingPlace? = null)

/**
 * Finds the quickest route through a resort.
 *
 * Times are whole milliseconds and ties are settled by comparing IDs and positions, so that every phone gives the
 * same answer. The speeds are placeholders, not estimates to show anyone.
 */
internal class RouteFinder(private val resort: ResortFile) {
    /** A part of a line that can be travelled in one go: a piece of a run, a whole lift or a walking link. */
    private class Edge(
        val lineId: String,
        val kind: StepKind,
        val name: String?,
        val difficulty: Difficulty?,
        val line: List<Point>,
        val milliseconds: Long,
    ) {
        val from get() = line.first()
        val to get() = line.last()
    }

    /** Edges to follow in order. */
    private class Path(val edges: List<Edge>, val milliseconds: Long)

    private val startingPlaces = StartingPlaces(resort)

    private val edges: List<Edge> = buildList {
        for (run in resort.runs) {
            for (line in run.line.windowed(2)) {
                add(runEdge(run, line))
            }
        }
        for (lift in resort.lifts) {
            val time = milliseconds(lift.line, LIFT_SPEED) + BOARDING_MILLISECONDS
            add(Edge(lift.id, StepKind.LIFT, lift.name, null, lift.line, time))
        }
        for (link in resort.walkingLinks) {
            for (line in listOf(link.line, link.line.reversed())) {
                val time = milliseconds(line, WALKING_SPEED) + WALK_START_MILLISECONDS
                add(Edge(link.id, StepKind.WALK, null, null, line, time))
            }
        }
    }.sortedBy { it.lineId }

    private val points = edges.flatMap { listOf(it.from, it.to) }.distinct()
        .sortedWith(compareBy(Point::longitude, Point::latitude))
    private val indexes = points.withIndex().associate { (index, point) -> point to index }
    private val edgesFrom = edges.groupBy { indexes.getValue(it.from) }

    /** Returns the steps in order, or null if the end can't be reached without a run that [limit] doesn't allow. */
    fun find(ends: RouteEnds, limit: RouteLimit = RouteLimit.NONE): List<RouteStep>? =
        path(ends, limit)?.let { steps(it.edges) }

    /** Where someone at [position] could start, best first. Further places could mean crossing unknown ground. */
    fun placesNear(position: Point): List<StartingPlace> {
        val places = startingPlaces.near(position)
        val closest = places.minOfOrNull { it.centimetres } ?: return emptyList()
        return places.filter { it.centimetres <= closest + EXTRA_WALK_CENTIMETRES }
    }

    /**
     * Returns the quickest route from any of [places], counting the walk there in a straight line, or null if there is
     * none. It has no steps if the best place is the end itself.
     */
    fun findFrom(places: List<StartingPlace>, end: Point, limit: RouteLimit): FoundRoute? = places
        .mapNotNull { place -> path(place, end, limit)?.let { place to it } }
        // The first of a tie wins.
        .minByOrNull { (place, path) -> path.milliseconds + (place.centimetres * 10 / WALKING_SPEED).roundToLong() }
        ?.let { (place, path) -> FoundRoute(steps(path.edges), place) }

    private fun path(place: StartingPlace, end: Point, limit: RouteLimit): Path? {
        if (place.point == end) return Path(emptyList(), 0)
        val run = resort.runs.find { it.id == place.id } ?: return path(RouteEnds(place.point, end), limit)
        if (!limit.allows(run.difficulty)) return null
        val first = runEdge(run, listOf(place.point, run.line[place.indexBefore + 1]))
        return path(RouteEnds(first.to, end), limit)?.let { rest ->
            Path(listOf(first) + rest.edges, first.milliseconds + rest.milliseconds)
        }
    }

    private fun path(ends: RouteEnds, limit: RouteLimit): Path? {
        val start = indexes[ends.start] ?: return null
        val end = indexes[ends.end] ?: return null

        // Dijkstra's algorithm. Scanning for the nearest point is fast enough for a resort the size of Verbier.
        val times = LongArray(points.size) { Long.MAX_VALUE }
        val arrivals = arrayOfNulls<Edge>(points.size)
        val done = BooleanArray(points.size)
        times[start] = 0
        while (!done[end]) {
            var nearest = -1
            for (index in points.indices) {
                if (!done[index] && times[index] != Long.MAX_VALUE && (nearest < 0 || times[index] < times[nearest])) {
                    nearest = index
                }
            }
            if (nearest < 0) return null
            done[nearest] = true
            for (edge in edgesFrom[nearest].orEmpty()) {
                if (edge.difficulty != null && !limit.allows(edge.difficulty)) continue
                val to = indexes.getValue(edge.to)
                val time = times[nearest] + edge.milliseconds
                // On a tie the first arrival stays, and the order points and edges are visited in is fixed.
                if (time < times[to]) {
                    times[to] = time
                    arrivals[to] = edge
                }
            }
        }

        val edges = generateSequence(arrivals[end]) { edge ->
            if (edge.from == ends.start) null else arrivals[indexes.getValue(edge.from)]
        }.toList().asReversed()
        return Path(edges, times[end])
    }

    private fun steps(path: List<Edge>): List<RouteStep> {
        val steps = mutableListOf<RouteStep>()
        var previous: Edge? = null
        for (edge in path) {
            if (previous != null && isSameStep(previous, edge)) {
                // Not removeLast(), which on Android compiles to a List method that only API 35 and later have.
                val step = steps[steps.lastIndex]
                steps[steps.lastIndex] = step.copy(line = step.line + edge.line.drop(1))
            } else {
                steps += RouteStep(edge.kind, edge.name, edge.difficulty, edge.line)
            }
            previous = edge
        }
        return steps
    }

    /** One run is often several lines in the data, so pieces with the same name and difficulty belong together. */
    private fun isSameStep(a: Edge, b: Edge): Boolean =
        a.lineId == b.lineId ||
            (a.kind == StepKind.RUN && b.kind == StepKind.RUN && a.name != null &&
                a.name == b.name && a.difficulty == b.difficulty)

    private companion object {
        const val SKIING_SPEED = 6.0
        const val LIFT_SPEED = 5.0
        const val WALKING_SPEED = 1.0
        const val BOARDING_MILLISECONDS = 120_000L
        const val WALK_START_MILLISECONDS = 5_000L

        /** How much further away than the closest place to start another one can be. */
        const val EXTRA_WALK_CENTIMETRES = 50 * 100L

        fun runEdge(run: Run, line: List<Point>) =
            Edge(run.id, StepKind.RUN, run.name, run.difficulty, line, milliseconds(line, SKIING_SPEED))

        /** Never zero, so that a route can't go round in circles for free. */
        fun milliseconds(line: List<Point>, metresPerSecond: Double): Long =
            (lengthInMetres(line) / metresPerSecond * 1000).roundToLong().coerceAtLeast(1)
    }
}

internal fun lengthInMetres(line: List<Point>): Double = line.zipWithNext(::metresBetween).sum()

internal const val EARTH_RADIUS_METRES = 6_371_008.8

/** Accurate to well under a metre at the size of a ski resort. */
internal fun metresBetween(a: Point, b: Point): Double {
    val radians = PI / 180
    val north = (b.latitude - a.latitude) * radians
    val east = (b.longitude - a.longitude) * radians * cos((a.latitude + b.latitude) / 2 * radians)
    return sqrt(north * north + east * east) * EARTH_RADIUS_METRES
}

/** Whether any part of one line is within [metres] of any part of the other. */
internal fun areWithin(metres: Double, a: List<Point>, b: List<Point>): Boolean {
    val segments = b.zipWithNext()
    return a.zipWithNext().any { (from, to) ->
        segments.any { (otherFrom, otherTo) ->
            cross(from, to, otherFrom, otherTo) ||
                metresToSegment(from, otherFrom, otherTo) <= metres || metresToSegment(to, otherFrom, otherTo) <= metres ||
                metresToSegment(otherFrom, from, to) <= metres || metresToSegment(otherTo, from, to) <= metres
        }
    }
}

private fun cross(a: Point, b: Point, c: Point, d: Point): Boolean =
    side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0

/** Positive on one side of the line from [from] to [to], and negative on the other. */
private fun side(from: Point, to: Point, point: Point): Double =
    (to.longitude - from.longitude) * (point.latitude - from.latitude) -
        (to.latitude - from.latitude) * (point.longitude - from.longitude)

private fun metresToSegment(point: Point, from: Point, to: Point): Double {
    val part = partAlong(from, to, point, scale = cos(point.latitude * PI / 180))
    val nearest = Point(
        from.longitude + (to.longitude - from.longitude) * part,
        from.latitude + (to.latitude - from.latitude) * part,
    )
    return metresBetween(point, nearest)
}

/**
 * How far along the segment its closest place to [position] is, from 0 to 1. One degree east is shorter than one degree
 * north, so [scale] is how much shorter.
 */
internal fun partAlong(from: Point, to: Point, position: Point, scale: Double): Double {
    val east = (to.longitude - from.longitude) * scale
    val north = to.latitude - from.latitude
    val length = east * east + north * north
    if (length == 0.0) return 0.0
    val along = (position.longitude - from.longitude) * scale * east + (position.latitude - from.latitude) * north
    return (along / length).coerceIn(0.0, 1.0)
}
