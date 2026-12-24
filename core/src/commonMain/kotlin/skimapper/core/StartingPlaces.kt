package skimapper.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

/** Somewhere to get on a lift, or to join a run. */
internal data class StartingPlace(
    /** The run or lift's ID in the resort file. */
    val id: String,
    /** In whole centimetres, so that every phone settles ties in the same way. */
    val centimetres: Long,
    val point: Point,
    /** Which point of the line comes just before [point], or is [point]. The other neighbour is the next one. */
    val indexBefore: Int,
)

/** Finds the runs and lifts that someone could sensibly start from, given where they are. */
internal class StartingPlaces(private val resort: ResortFile) {
    /** Every run and lift that is close enough, best first. */
    fun near(position: Point): List<StartingPlace> {
        // Nobody can get on a lift halfway, so only its bottom station counts.
        val lifts = resort.lifts.map { lift ->
            val bottom = lift.line.first()
            Candidate(StartingPlace(lift.id, centimetresBetween(position, bottom), bottom, indexBefore = 0), isLift = true)
        }
        val runs = resort.runs.mapNotNull { run ->
            closestPlace(run, position)?.let { Candidate(it, isLift = false) }
        }
        return (lifts + runs).filter { it.place.centimetres <= REACH_CENTIMETRES }
            .sortedWith(compareBy({ it.order }, { !it.isLift }, { it.place.id }))
            .map { it.place }
    }

    private class Candidate(val place: StartingPlace, val isLift: Boolean) {
        // Runs often end or pass beside the bottom of a lift.
        val order = if (isLift) place.centimetres - LIFT_ALLOWANCE_CENTIMETRES else place.centimetres
    }

    /** Null if the closest place is the end of the run, because there is nothing left to ski. */
    private fun closestPlace(run: Run, position: Point): StartingPlace? {
        // Flat enough at this size. One degree east is shorter than one degree north, so it is scaled.
        val scale = cos(position.latitude * PI / 180)
        var shortest = Double.MAX_VALUE
        var closest = run.line.first()
        var index = 0
        for (segment in 0 until run.line.lastIndex) {
            val from = run.line[segment]
            val to = run.line[segment + 1]
            val part = partAlong(from, to, position, scale)
            val point = when (part) {
                0.0 -> from
                1.0 -> to
                else -> Point(
                    from.longitude + (to.longitude - from.longitude) * part,
                    from.latitude + (to.latitude - from.latitude) * part,
                )
            }
            val east = (point.longitude - position.longitude) * scale
            val north = point.latitude - position.latitude
            val distance = east * east + north * north
            if (distance < shortest) {
                shortest = distance
                closest = point
                index = segment
            }
        }
        val metresLeft = metresBetween(closest, run.line[index + 1]) +
            run.line.drop(index + 1).zipWithNext(::metresBetween).sum()
        if (metresLeft < END_METRES) return null
        // Where two segments meet, the point belongs to the second.
        if (closest == run.line[index + 1]) index++
        return StartingPlace(run.id, centimetresBetween(position, closest), closest, index)
    }

    /** How far along the segment its closest place to [position] is, from 0 to 1. */
    private fun partAlong(from: Point, to: Point, position: Point, scale: Double): Double {
        val east = (to.longitude - from.longitude) * scale
        val north = to.latitude - from.latitude
        val length = east * east + north * north
        if (length == 0.0) return 0.0
        val along = (position.longitude - from.longitude) * scale * east + (position.latitude - from.latitude) * north
        return (along / length).coerceIn(0.0, 1.0)
    }

    private fun centimetresBetween(a: Point, b: Point): Long = (metresBetween(a, b) * 100).roundToLong()

    companion object {
        const val REACH_METRES = 500
        private const val REACH_CENTIMETRES = REACH_METRES * 100L
        private const val LIFT_ALLOWANCE_CENTIMETRES = 20 * 100L

        /** Closer to the end than this is the end. It only allows for rounding. */
        private const val END_METRES = 1.0
    }
}
