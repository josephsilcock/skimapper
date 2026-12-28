package skimapper.job

import skimapper.core.Difficulty
import skimapper.core.Point
import skimapper.core.metresBetween
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Two lines at most this far apart share a point, and nothing is moved further than this. In metres. */
internal const val SHARED_POINT_LIMIT = 5.0
internal const val LINK_LIMIT = 60.0
internal const val HAND_WRITTEN_LINK_LIMIT = 300.0
internal const val CLIMB_LIMIT = 15.0

/** How far a point in the settings may be from the lift end or run it means, in metres. */
private const val SETTINGS_POINT_LIMIT = 10.0

/** A run or lift with our own ID, in its direction of travel. [difficulty] is null for a lift or a freeride run. */
internal class Track(
    val id: String, val name: String?, val isLift: Boolean, val difficulty: Difficulty?, val line: List<Spot>,
) {
    val length = line.zipWithNext { a, b -> metresBetween(a.point, b.point) }.sum()
    val ends get() = listOf(line.first(), line.last())

    fun with(line: List<Spot>) = Track(id, name, isLift, difficulty, line)
}

internal class Link(val from: Spot, val to: Spot, val isHandWritten: Boolean) {
    val length = metresBetween(from.point, to.point)

    /** Null if a height isn't known. */
    val climb = if (from.elevation == null || to.elevation == null) null else abs(from.elevation - to.elevation)
}

/** [tooSteep] counts the gaps left open because a link would climb too far, or its heights aren't known. */
internal class Joined(
    val tracks: List<Track>,
    val links: List<Link>,
    val sharedPointsAdded: Int,
    val tooSteep: Int,
    val crossings: Int,
)

/**
 * Joins lifts and runs that don't meet. Call [link] and [attach] before [finish]. With [joined], it joins [original] to those
 * lifts and runs without changing them, and [finish] returns only what is new.
 */
internal class Joiner(original: List<Track>, joined: Joined? = null) {
    /** A place on a track: part of the way along one of its segments, from 0 to 1. */
    private class Place(val track: Track, val segment: Int, val part: Double, val spot: Spot) {
        val isNew get() = part > 0 && part < 1
    }

    private class Gap(val end: Place, val other: Place) {
        val length = metresBetween(end.spot.point, other.spot.point)
    }

    private val fixed = joined?.tracks.orEmpty().toSet()
    private val fixedLinks = joined?.links.orEmpty()
    private val tracks = mergeLiftEnds(original) + fixed

    /** Points to add to each run, by its ID. */
    private val additions = mutableMapOf<String, MutableList<Place>>()

    /** Where each pair of tracks is joined, by their IDs in order. The points are in the same order. */
    private val joints = mutableMapOf<Pair<String, String>, MutableList<Pair<Point, Point>>>()
    private val links = mutableListOf<Link>()
    private var sharedPointsAdded = 0
    private var tooSteep = 0

    init {
        findSharedPoints()
        closeGaps()
    }

    fun link(settings: HandWrittenLink) {
        val link = Link(attach(settings.from), attach(settings.to), isHandWritten = true)
        if (link.from.point == link.to.point) throw JobException("The hand-written link at ${settings.from} goes nowhere")
        add(link)
    }

    /** The lift end, or else the point on a run, that a point in the settings means. */
    fun attach(point: Point): Spot {
        fun nearest(places: List<Place>) = places.minByOrNull { metresBetween(point, it.spot.point) }
            ?.takeIf { metresBetween(point, it.spot.point) <= SETTINGS_POINT_LIMIT }

        val (lifts, runs) = tracks.partition { it.isLift }
        val place = nearest(lifts.flatMap(::ends)) ?: nearest(runs.map { nearest(it, point) })
            ?: throw JobException(
                "The settings use the point ${point.longitude}, ${point.latitude}, " +
                    "but no lift end or run is within ${SETTINGS_POINT_LIMIT.toInt()} metres of it",
            )
        addPoint(place)
        return place.spot
    }

    fun finish() = Joined(
        tracks = (tracks - fixed).map { track -> additions[track.id]?.let { track.with(withAdditions(track, it)) } ?: track },
        links = links,
        sharedPointsAdded = sharedPointsAdded,
        tooSteep = tooSteep,
        crossings = countCrossings(),
    )

    /** Lift ends that are close together become the same point, because nothing can be added part way along a lift. */
    private fun mergeLiftEnds(original: List<Track>): List<Track> {
        val kept = mutableListOf<Spot>()
        return original.map { track ->
            if (!track.isLift) return@map track
            fun merge(end: Spot, otherEnd: Spot): Spot =
                kept.filter { it.point != otherEnd.point && metresBetween(it.point, end.point) <= SHARED_POINT_LIMIT }
                    .minByOrNull { metresBetween(it.point, end.point) }
                    ?.also { if (it.point != end.point) sharedPointsAdded++ }
                    ?: end.also(kept::add)

            val bottom = merge(track.line.first(), track.line.last())
            val top = merge(track.line.last(), bottom)
            track.with(listOf(bottom) + track.line.drop(1).dropLast(1) + top)
        }
    }

    /** Lifts share only their ends, because nobody can get on or off part way. */
    private fun findSharedPoints() {
        tracks.flatMap { track ->
            (if (track.isLift) track.ends else track.line).map { it.point }.distinct().map { it to track }
        }.groupBy({ it.first }, { it.second }).forEach { (point, sharing) ->
            for ((index, track) in sharing.withIndex()) {
                for (other in sharing.drop(index + 1)) addJoint(track, point, other, point)
            }
        }
    }

    private fun closeGaps() {
        val gaps = tracks.flatMap { track ->
            ends(track).flatMap { end ->
                tracks.filter { it !== track && !(it in fixed && track in fixed) }.flatMap { other ->
                    when {
                        other.isLift -> ends(other)
                        other in fixed -> listOf(nearestExisting(other, end.spot.point))
                        else -> listOf(nearest(other, end.spot.point))
                    }
                }.map { Gap(end, it) }
            }
        }.filter { it.length <= LINK_LIMIT }

        val steep = mutableListOf<Gap>()
        // The shortest first, so that a longer link isn't added where there is a shorter one.
        val order = compareBy(Gap::length, { it.end.track.id }, { it.other.track.id }, { it.end.part }, { it.other.part })
        for (gap in gaps.sortedWith(order)) {
            if (isJoined(gap)) continue
            val (end, other) = gap.end to gap.other
            val link = Link(end.spot, other.spot, isHandWritten = false)
            when {
                gap.length <= SHARED_POINT_LIMIT && canChange(other.track) -> share(end.spot, other, gap)
                gap.length <= SHARED_POINT_LIMIT && canChange(end.track) -> share(other.spot, end, gap)
                link.climb == null || link.climb > CLIMB_LIMIT -> steep += gap
                else -> {
                    addPoint(other)
                    addJoint(end.track, end.spot.point, other.track, other.spot.point)
                    add(link)
                }
            }
        }
        tooSteep = steep.filterNot(::isJoined).distinctBy { setOf(it.end.track.id, it.other.track.id) }.size
    }

    private fun canChange(track: Track) = !track.isLift && track !in fixed

    /** Makes a run pass through a point that is close to [place]. */
    private fun share(spot: Spot, place: Place, gap: Gap) {
        additions.getOrPut(place.track.id, ::mutableListOf) += Place(place.track, place.segment, place.part, spot)
        addJoint(gap.end.track, spot.point, gap.other.track, spot.point)
        sharedPointsAdded++
    }

    private fun addPoint(place: Place) {
        if (place.isNew) additions.getOrPut(place.track.id, ::mutableListOf) += place
    }

    /** Several tracks can meet at each end, and one link is enough for all of them. */
    private fun add(link: Link) {
        val ends = setOf(link.from.point, link.to.point)
        if ((fixedLinks + links).none { setOf(it.from.point, it.to.point) == ends }) links += link
    }

    private fun addJoint(a: Track, onA: Point, b: Track, onB: Point) {
        if (a.id < b.id) {
            joints.getOrPut(a.id to b.id, ::mutableListOf) += onA to onB
        } else {
            joints.getOrPut(b.id to a.id, ::mutableListOf) += onB to onA
        }
    }

    /** Two tracks can meet in several places, such as a run that starts at the top of a lift and ends at its bottom. */
    private fun isJoined(gap: Gap): Boolean {
        val (first, second) = listOf(gap.end, gap.other).sortedBy { it.track.id }
        return joints[first.track.id to second.track.id].orEmpty().any { (onFirst, onSecond) ->
            isSamePlace(first.track, first.spot.point, onFirst) && isSamePlace(second.track, second.spot.point, onSecond)
        }
    }

    private fun isSamePlace(track: Track, a: Point, b: Point): Boolean =
        // Half its length keeps the two ends of a short run apart.
        if (track.isLift) a == b else metresBetween(a, b) <= min(LINK_LIMIT, track.length / 2)

    private fun ends(track: Track) =
        listOf(Place(track, 0, 0.0, track.line.first()), Place(track, track.line.size - 2, 1.0, track.line.last()))

    /** The nearest point that the line already has. */
    private fun nearestExisting(track: Track, point: Point): Place {
        val index = track.line.indices.minBy { metresBetween(track.line[it].point, point) }
        val isLast = index == track.line.lastIndex
        return Place(track, if (isLast) index - 1 else index, if (isLast) 1.0 else 0.0, track.line[index])
    }

    private fun nearest(track: Track, point: Point): Place {
        val east = cos(point.latitude * PI / 180)
        var best: Place? = null
        var bestDistance = Double.MAX_VALUE
        track.line.zipWithNext().forEachIndexed { segment, (from, to) ->
            // Degrees of latitude from the point, which is accurate enough over a few hundred metres.
            val x = (from.point.longitude - point.longitude) * east
            val y = from.point.latitude - point.latitude
            val dx = (to.point.longitude - from.point.longitude) * east
            val dy = to.point.latitude - from.point.latitude
            val squared = dx * dx + dy * dy
            val part = if (squared == 0.0) 0.0 else (-(x * dx + y * dy) / squared).coerceIn(0.0, 1.0)
            val distance = (x + dx * part).let { it * it } + (y + dy * part).let { it * it }
            if (distance < bestDistance) {
                bestDistance = distance
                best = Place(track, segment, part, between(from, to, part))
            }
        }
        return checkNotNull(best)
    }

    private fun withAdditions(track: Track, additions: List<Place>): List<Spot> {
        val sorted = additions.sortedWith(
            compareBy(Place::segment, Place::part, { it.spot.point.longitude }, { it.spot.point.latitude }),
        )
        return buildList {
            // A point beside the start comes before it, so that the whole run can be skied from there.
            addAll(sorted.filter { it.segment == 0 && it.part == 0.0 }.map { it.spot })
            for ((index, spot) in track.line.withIndex()) {
                add(spot)
                addAll(sorted.filter { it.segment == index && !(index == 0 && it.part == 0.0) }.map { it.spot })
            }
        }.let { line -> line.filterIndexed { index, spot -> index == 0 || spot.point != line[index - 1].point } }
    }

    /** Counts the places where two runs cross without a shared point. */
    private fun countCrossings(): Int {
        val runs = tracks.filter { !it.isLift }
        return runs.withIndex().sumOf { (index, run) ->
            runs.drop(index + 1).filterNot { run in fixed && it in fixed }.sumOf { other -> crossings(run, other) }
        }
    }

    private fun crossings(a: Track, b: Track): Int {
        if (!overlaps(a.line, b.line)) return 0
        val joined = joints[minOf(a.id, b.id) to maxOf(a.id, b.id)].orEmpty()
        return a.line.zipWithNext().sumOf { (a1, a2) ->
            if (!overlaps(listOf(a1, a2), b.line)) return@sumOf 0
            b.line.zipWithNext().count { (b1, b2) ->
                val crossing = crossing(a1.point, a2.point, b1.point, b2.point)
                crossing != null && joined.none { metresBetween(it.first, crossing) <= SHARED_POINT_LIMIT }
            }
        }
    }

    private fun overlaps(a: List<Spot>, b: List<Spot>): Boolean {
        fun overlap(value: (Point) -> Double) =
            max(a.minOf { value(it.point) }, b.minOf { value(it.point) }) <=
                min(a.maxOf { value(it.point) }, b.maxOf { value(it.point) })
        return overlap(Point::longitude) && overlap(Point::latitude)
    }

    /** Where two segments cross, or null if they don't or only touch. */
    private fun crossing(a1: Point, a2: Point, b1: Point, b2: Point): Point? {
        fun side(from: Point, to: Point, point: Point) =
            (to.longitude - from.longitude) * (point.latitude - from.latitude) -
                (to.latitude - from.latitude) * (point.longitude - from.longitude)

        val start = side(b1, b2, a1)
        val end = side(b1, b2, a2)
        if (start * end >= 0 || side(a1, a2, b1) * side(a1, a2, b2) >= 0) return null
        return between(Spot(a1, null), Spot(a2, null), start / (start - end)).point
    }
}

private fun between(from: Spot, to: Spot, part: Double): Spot {
    if (part == 0.0) return from
    if (part == 1.0) return to
    fun mix(a: Double, b: Double) = a + (b - a) * part
    // OpenStreetMap has 7 decimal places too, which is about a centimetre.
    fun round(degrees: Double) = (degrees * 1e7).roundToLong() / 1e7
    return Spot(
        Point(
            round(mix(from.point.longitude, to.point.longitude)),
            round(mix(from.point.latitude, to.point.latitude)),
        ),
        if (from.elevation == null || to.elevation == null) null else mix(from.elevation, to.elevation),
    )
}
