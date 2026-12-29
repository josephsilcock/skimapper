package skimapper.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.tan

/** The named peaks around a resort. A package made before there were any has no such file. */
@Serializable
internal data class PeakFile(val formatVersion: Int, val peaks: List<Peak>) {
    fun encode(): ByteArray = Json.encodeToString(this).encodeToByteArray()

    companion object {
        const val FORMAT_VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        /** @throws IllegalArgumentException if the file is damaged or in a format this app doesn't know. */
        fun decode(bytes: ByteArray): PeakFile {
            val text = bytes.decodeToString()
            // Checked first, because a later format may not fit the classes below.
            val version = requireNotNull(Json.parseToJsonElement(text).jsonObject["formatVersion"]) { "It has no format version" }
            require(version.jsonPrimitive.int == FORMAT_VERSION) { "Unknown peak format version $version" }
            return json.decodeFromString<PeakFile>(text).also { file ->
                require(file.peaks.all { abs(it.point.longitude) <= 180 && abs(it.point.latitude) <= 90 }) { "A peak isn't on the map" }
            }
        }
    }
}

/** [height] is in metres above the sea, or null if nobody has said. */
@Serializable
internal data class Peak(val name: String, val height: Int? = null, val point: Point) {
    /** The words on the map. */
    val label: String get() = if (height == null) name else "$name\n$height m"
}

/** The size of the map on a phone with the sheet at its middle height, and the room to leave around the resort, in points. */
private const val MAP_WIDTH = 390.0
private const val MAP_HEIGHT = 330.0
private const val MARGIN = 32.0

/** The room that a peak's words need, in points. */
private const val WORDS_WIDTH = 110.0
private const val WORDS_HEIGHT = 32.0

private const val MOST_MAIN_PEAKS = 4

/**
 * The peaks to show while the whole resort is in view: the highest whose words would be clear of each other and of every
 * run and lift on the map as it opens.
 */
internal fun mainPeaks(peaks: List<Peak>, resort: ResortFile): List<Peak> {
    val lines = (resort.runs.map { it.line } + resort.lifts.map { it.line }).map { line -> line.map(::onFlatWorld) }
    val points = lines.flatten()
    val west = points.minOf { it.x }
    val east = points.maxOf { it.x }
    val north = points.minOf { it.y }
    val south = points.maxOf { it.y }
    val scale = minOf((MAP_WIDTH - 2 * MARGIN) / (east - west), (MAP_HEIGHT - 2 * MARGIN) / (south - north))
    fun onPhone(place: Place) = Place(
        MAP_WIDTH / 2 + (place.x - (west + east) / 2) * scale,
        MAP_HEIGHT / 2 + (place.y - (north + south) / 2) * scale,
    )

    val drawn = lines.map { line -> line.map(::onPhone) }
    val chosen = mutableMapOf<Peak, Box>()
    for (peak in peaks.filter { it.height != null }.sortedByDescending { it.height }) {
        val box = Box(onPhone(onFlatWorld(peak.point)))
        if (box.isOnMap && chosen.values.none(box::overlaps) && drawn.none(box::touches)) chosen[peak] = box
        if (chosen.size == MOST_MAIN_PEAKS) break
    }
    return chosen.keys.toList()
}

/** A place on a flat map, from the left and the top. */
private data class Place(val x: Double, val y: Double)

/** Where a point is on a map of the world that is 1 wide, in the projection that MapLibre uses. */
private fun onFlatWorld(point: Point) =
    Place(point.longitude / 360, -asinh(tan(point.latitude * PI / 180)) / (2 * PI))

/** The room for the words around a peak at [middle]. */
private class Box(middle: Place) {
    private val left = middle.x - WORDS_WIDTH / 2
    private val right = middle.x + WORDS_WIDTH / 2
    private val top = middle.y - WORDS_HEIGHT / 2
    private val bottom = middle.y + WORDS_HEIGHT / 2

    val isOnMap get() = left >= 0 && right <= MAP_WIDTH && top >= 0 && bottom <= MAP_HEIGHT

    fun overlaps(other: Box) = left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun touches(line: List<Place>) = line.zipWithNext().any { (from, to) -> touches(from, to) }

    /** Cuts the line down to the part between the left and right sides, then between the top and bottom. */
    private fun touches(from: Place, to: Place): Boolean {
        var start = 0.0
        var end = 1.0
        for ((origin, change, sides) in listOf(
            Triple(from.x, to.x - from.x, left to right),
            Triple(from.y, to.y - from.y, top to bottom),
        )) {
            val (low, high) = sides
            if (change == 0.0) {
                if (origin !in low..high) return false
            } else {
                val crossings = listOf((low - origin) / change, (high - origin) / change)
                start = maxOf(start, crossings.min())
                end = minOf(end, crossings.max())
            }
        }
        return start <= end
    }
}
