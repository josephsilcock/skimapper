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

/**
 * Finds the quickest route through a resort.
 *
 * Times are whole milliseconds and ties are settled by comparing IDs and positions, so that every phone gives the
 * same answer. The speeds are placeholders, not estimates to show anyone.
 */
internal class RouteFinder(resort: ResortFile) {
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

    private val edges: List<Edge> = buildList {
        for (run in resort.runs) {
            for (line in run.line.windowed(2)) {
                add(Edge(run.id, StepKind.RUN, run.name, run.difficulty, line, milliseconds(line, SKIING_SPEED)))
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

    /** Returns the steps in order, or null if the end can't be reached. */
    fun find(ends: RouteEnds): List<RouteStep>? {
        val start = indexes[ends.start] ?: return null
        val end = indexes[ends.end] ?: return null

        // Dijkstra's algorithm. Scanning for the nearest point is fast enough for one small resort.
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
                val to = indexes.getValue(edge.to)
                val time = times[nearest] + edge.milliseconds
                // On a tie the first arrival stays, and the order points and edges are visited in is fixed.
                if (time < times[to]) {
                    times[to] = time
                    arrivals[to] = edge
                }
            }
        }

        val path = generateSequence(arrivals[end]) { edge ->
            if (edge.from == ends.start) null else arrivals[indexes.getValue(edge.from)]
        }.toList().asReversed()
        return steps(path)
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

        /** Never zero, so that a route can't go round in circles for free. */
        fun milliseconds(line: List<Point>, metresPerSecond: Double): Long =
            (line.zipWithNext(::metresBetween).sum() / metresPerSecond * 1000).roundToLong().coerceAtLeast(1)
    }
}

/** Accurate to well under a metre at the size of a ski resort. */
internal fun metresBetween(a: Point, b: Point): Double {
    val radians = PI / 180
    val north = (b.latitude - a.latitude) * radians
    val east = (b.longitude - a.longitude) * radians * cos((a.latitude + b.latitude) / 2 * radians)
    return sqrt(north * north + east * east) * 6_371_008.8
}
