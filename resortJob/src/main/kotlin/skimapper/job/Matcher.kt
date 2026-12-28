package skimapper.job

import skimapper.core.Point
import skimapper.core.metresBetween
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** How close one line must be to part of another to cover it, in metres. Short lines have a lower limit. */
private const val COVER_LIMIT = 20.0
private const val SMALLEST_COVER_LIMIT = 5.0

/** How much of a line must be covered, from 0 to 1. */
private const val ENOUGH_WITH_SAME_WAY = 0.5
private const val ENOUGH_WITH_SAME_NAME = 0.8
private const val ENOUGH_TO_BE_UNCERTAIN = 0.5

/**
 * A run or lift in the downloaded data. [line] is in the direction of travel, and [kind] is `run` or `lift`. Freeride runs
 * are matched last, so that they can't change the ID of any other run.
 */
internal class FoundLine(
    val kind: String,
    val source: String,
    val name: String?,
    val ways: List<Long>,
    val line: List<Point>,
    val isFreeride: Boolean = false,
)

/**
 * Finds the ID of every run and lift in [found], and returns the list to save. [saved] is null if there is none yet.
 * [sameAs] can name an ID that is first given out here. The result is the same as building once without that entry and
 * again with it.
 */
internal fun updateIds(
    saved: IdList?,
    found: List<FoundLine>,
    version: SourceVersion,
    sameAs: List<SameAs>,
): IdList {
    val states = saved?.entries.orEmpty().associate { it.id to it.state }
    // After a publish is undone, the list has the old ID in use and the new one gone. The pair can't be applied until the
    // run or lift has been matched to its new ID, which frees the old one.
    fun isUndone(pair: SameAs) = pair.same && states[pair.old] == IdState.IN_USE && states[pair.new] == IdState.GONE
    val (settled, waiting) = sameAs.partition { it.old in states && it.new in states && !isUndone(it) }
    val first = updateOnce(saved, found, version, settled)
    return if (waiting.isEmpty()) first else updateOnce(first, found, version, sameAs)
}

private fun updateOnce(saved: IdList?, found: List<FoundLine>, version: SourceVersion, sameAs: List<SameAs>): IdList {
    val isSameVersion = saved == null || saved.source == version
    val old = settle(saved?.entries.orEmpty(), sameAs).map {
        if (isSameVersion || it.state == IdState.REPLACED) it else it.copy(before = it.state)
    }
    // In a fixed order, so that the order of the source files doesn't matter.
    val sorted = found.sortedWith(compareBy({ it.kind }, { it.isFreeride }, { it.source }))
    val matches = mutableMapOf<FoundLine, IdEntry>()
    for ((group, lines) in sorted.groupBy { it.kind to it.isFreeride }) {
        matches += match(old.filter { it.kind == group.first && it !in matches.values }, lines)
    }

    val matched = matches.map { (line, entry) ->
        entry.copy(state = IdState.IN_USE, source = line.source, name = line.name, ways = line.ways, line = line.line)
    }
    val matchedIds = matched.map { it.id }.toSet()
    val unmatched = old.filter { it.id !in matchedIds }.map {
        if (it.state == IdState.IN_USE) it.copy(state = IdState.GONE) else it
    }
    val taken = old.map { it.id }.toMutableSet()
    val new = sorted.filter { it !in matches }.map { line ->
        val id = generateSequence(1) { it + 1 }
            .map { ourId(line.kind, if (it == 1) line.source else "${line.source} $it") }
            .first(taken::add)
        val mayBe = unmatched.filter { it.kind == line.kind && it.state == IdState.GONE && mayBeSame(it, line) }
        IdEntry(
            id, IdState.IN_USE, before = null, line.source, line.name, line.ways, line.line, mayBe.map { it.id }.sorted(),
        )
    }
    return IdList(
        formatVersion = IdList.FORMAT_VERSION,
        licence = LICENCE,
        credit = CREDIT,
        source = version,
        previousSource = if (isSameVersion) saved?.previousSource else saved.source,
        // An old ID that is in use again belongs to its own run or lift, so there is nothing left to settle.
        entries = (matched + unmatched + new).map { it.copy(mayBe = it.mayBe - matchedIds) }.sortedBy { it.id },
    )
}

/** Applies what the settings say about uncertain matches. Doing it again changes nothing. */
private fun settle(entries: List<IdEntry>, sameAs: List<SameAs>): List<IdEntry> {
    val byId = entries.associateBy { it.id }.toMutableMap()
    for (pair in sameAs) {
        fun fail(problem: String): Nothing = throw JobException("sameAs for ${pair.old} and ${pair.new}: $problem")
        fun entry(id: String) = byId[id] ?: fail("$id isn't in $IDS_FILE, and this build didn't give it out")
        val old = entry(pair.old)
        val new = entry(pair.new)
        if (old.kind != new.kind) fail("one is a run and the other a lift")
        if (!pair.same) {
            byId[new.id] = new.copy(mayBe = new.mayBe - old.id)
            continue
        }
        if (new.replacedBy == old.id) continue
        for (entry in listOf(old, new)) entry.replacedBy?.let { fail("${entry.id} has already been replaced by $it") }
        if (old.state == IdState.IN_USE) fail("${old.id} is in use by something else")

        byId[old.id] = new.copy(
            id = old.id,
            before = if (new.before == IdState.IN_USE) new.before else old.before,
            mayBe = old.mayBe,
        )
        byId[new.id] = new.copy(state = IdState.REPLACED, before = null, mayBe = emptyList(), replacedBy = old.id)
        // Anything that may be the same as the new ID may be the same as the old one.
        byId.replaceAll { id, entry ->
            if (new.id !in entry.mayBe) entry
            else entry.copy(mayBe = (entry.mayBe - new.id + old.id - id).distinct().sorted())
        }
    }
    return byId.values.toList()
}

/** Matches entries and lines of one kind. The table in docs/features/024-stable-resort-ids.md explains the steps. */
private fun match(entries: List<IdEntry>, lines: List<FoundLine>): Map<FoundLine, IdEntry> {
    val matches = mutableMapOf<FoundLine, IdEntry>()
    // Lines that fit several IDs equally well must stay uncertain, and not take the ID of something that is gone.
    val unclear = mutableSetOf<FoundLine>()
    for (state in listOf(IdState.IN_USE, IdState.GONE)) {
        val free = entries.filter { it.state == state }.sortedBy { it.id }.toMutableList()
        fun take(entry: IdEntry, line: FoundLine) {
            if (entry !in free || line in matches) return
            matches[line] = entry
            free -= entry
        }
        fun pairs() = lines.filter { it !in matches && it !in unclear }.let { left ->
            free.flatMap { entry -> left.map { entry to it } }
        }

        val bySource = free.groupBy { it.source }
        for (line in lines) if (line !in matches) bySource[line.source]?.let { take(it.first(), line) }

        pairs().filter { (entry, line) -> sharesWay(entry, line) }
            .map { (entry, line) -> Triple(entry, line, covered(entry.line, line.line)) }
            .filter { (entry, _, covered) -> isEnough(covered, entry.line, ENOUGH_WITH_SAME_WAY) }
            .sortedWith(
                compareByDescending<Triple<IdEntry, FoundLine, Double>> { (entry, line) -> entry.ways == line.ways }
                    // To the nearest centimetre, so that rounding errors don't settle a tie.
                    .thenByDescending { (_, _, covered) -> (covered * 100).roundToLong() }
                    .thenBy { it.first.id }
                    .thenBy { it.second.source },
            )
            .forEach { (entry, line) -> take(entry, line) }

        val sameName = pairs().filter { (entry, line) ->
            !line.name.isNullOrBlank() && entry.name == line.name && !sharesWay(entry, line) &&
                coverEachOther(entry.line, line.line, ENOUGH_WITH_SAME_NAME)
        }
        for ((entry, line) in sameName) {
            if (sameName.count { it.first == entry || it.second == line } == 1) take(entry, line) else unclear += line
        }
    }
    return matches
}

private fun sharesWay(entry: IdEntry, line: FoundLine) = entry.ways.any { it in line.ways }

private fun mayBeSame(entry: IdEntry, line: FoundLine) =
    sharesWay(entry, line) || coverEachOther(entry.line, line.line, ENOUGH_TO_BE_UNCERTAIN)

private fun coverEachOther(a: List<Point>, b: List<Point>, part: Double) =
    isEnough(covered(a, b), a, part) && isEnough(covered(b, a), b, part)

private fun isEnough(covered: Double, line: List<Point>, part: Double) = covered > 0 && covered >= length(line) * part

internal fun length(line: List<Point>) = line.zipWithNext(::metresBetween).sum()

private class Flat(val x: Double, val y: Double)

/** The metres of [line] that are covered by [other]. */
internal fun covered(line: List<Point>, other: List<Point>): Double {
    val limit = (min(length(line), length(other)) / 4).coerceIn(SMALLEST_COVER_LIMIT, COVER_LIMIT)
    // Metres on a flat map, which is accurate enough for lines that are close together.
    val origin = line.first()
    val metres = metresBetween(Point(0.0, 0.0), Point(0.0, 1.0))
    val east = metres * cos(origin.latitude * PI / 180)
    fun flat(points: List<Point>) =
        points.map { Flat((it.longitude - origin.longitude) * east, (it.latitude - origin.latitude) * metres) }

    val segments = flat(other).zipWithNext()
    return flat(line).zipWithNext().sumOf { (from, to) ->
        var end = 0.0
        val part = segments.mapNotNull { (a, b) -> partNear(from, to, a, b, limit) }.sortedBy { it.start }.sumOf {
            val added = max(0.0, it.endInclusive - max(it.start, end))
            end = max(end, it.endInclusive)
            added
        }
        part * hypot(to.x - from.x, to.y - from.y)
    }
}

/** The part of the way from [from] to [to], from 0 to 1, that is within [limit] of the segment from [a] to [b]. */
private fun partNear(from: Flat, to: Flat, a: Flat, b: Flat, limit: Double): ClosedFloatingPointRange<Double>? {
    val dx = to.x - from.x
    val dy = to.y - from.y

    /** Where `start + part * change` is between [low] and [high]. */
    fun between(start: Double, change: Double, low: Double, high: Double): ClosedFloatingPointRange<Double>? {
        if (change == 0.0) return if (start in low..high) 0.0..1.0 else null
        val ends = listOf((low - start) / change, (high - start) / change)
        return ends.min()..ends.max()
    }

    fun nearPoint(point: Flat): ClosedFloatingPointRange<Double>? {
        val x = from.x - point.x
        val y = from.y - point.y
        val squared = dx * dx + dy * dy
        if (squared == 0.0) return null
        val middle = -(x * dx + y * dy) / squared
        val root = middle * middle - (x * x + y * y - limit * limit) / squared
        return if (root < 0) null else (middle - sqrt(root))..(middle + sqrt(root))
    }

    fun besideSegment(): ClosedFloatingPointRange<Double>? {
        val length = hypot(b.x - a.x, b.y - a.y)
        if (length == 0.0) return null
        val alongX = (b.x - a.x) / length
        val alongY = (b.y - a.y) / length
        val x = from.x - a.x
        val y = from.y - a.y
        val along = between(x * alongX + y * alongY, dx * alongX + dy * alongY, 0.0, length) ?: return null
        val across = between(x * alongY - y * alongX, dx * alongY - dy * alongX, -limit, limit) ?: return null
        return (max(along.start, across.start)..min(along.endInclusive, across.endInclusive)).takeIf { !it.isEmpty() }
    }

    // Everything within the limit of a segment is a convex shape, so these always join up into one part.
    val parts = listOfNotNull(nearPoint(a), nearPoint(b), besideSegment())
    if (parts.isEmpty()) return null
    val near = max(0.0, parts.minOf { it.start })..min(1.0, parts.maxOf { it.endInclusive })
    return near.takeIf { !it.isEmpty() }
}
