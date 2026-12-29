package skimapper.job

import skimapper.core.MapArea
import skimapper.core.Peak
import skimapper.core.PeakFile
import skimapper.core.Point
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.roundToLong
import kotlin.math.sinh

/** The base map has almost no peaks further out than this. */
private const val LOWEST_PEAK_ZOOM = 13

/**
 * Reads the named peaks inside [area] from a base map whose header [checkBaseMap] has accepted. The same base map always
 * gives the same list.
 *
 * @throws DamagedException if the contents can't be read.
 */
internal fun readPeaks(baseMap: ByteArray, area: MapArea): PeakFile {
    val archive = Archive(baseMap)
    val found = mutableListOf<Pair<Int, Peak>>()
    archive.forEachPlace(LOWEST_PEAK_ZOOM) { place, tiles ->
        val peaks = peaksIn(archive.tile(place))
        if (peaks.isNotEmpty()) for (tile in tiles) for (peak in peaks) found += zoomOf(tile) to peak.inTile(tile)
    }
    val order = compareByDescending<Peak, Int?>(nullsFirst()) { it.height }
        .thenBy { it.name }.thenBy { it.point.longitude }.thenBy { it.point.latitude }
    // The closest zoom has the best place for a peak.
    val peaks = found.filter { (_, peak) -> peak.point.run { longitude in area.west..area.east && latitude in area.south..area.north } }
        .sortedWith(compareByDescending<Pair<Int, Peak>> { it.first }.thenBy(order) { it.second })
        .map { it.second }.distinctBy { it.name to it.height }.sortedWith(order)
    return PeakFile(PeakFile.FORMAT_VERSION, peaks)
}

/** A peak whose place is [right] and [down] from the top left of its tile, as parts of the tile's side. */
private class TilePeak(val name: String, val height: Int?, val right: Double, val down: Double) {
    fun inTile(number: Long): Peak {
        val (left, top) = columnAndRow(number)
        val side = 1.0 / (1L shl zoomOf(number))
        val longitude = (left + right) * side * 360 - 180
        val latitude = atan(sinh(PI * (1 - 2 * (top + down) * side))) * 180 / PI
        return Peak(name, height, Point(rounded(longitude), rounded(latitude)))
    }

    /** To about a metre. */
    private fun rounded(degrees: Double) = (degrees * 1e5).roundToLong() / 1e5
}

private fun peaksIn(tile: ProtocolBuffer): List<TilePeak> =
    layersIn(tile).filter { it.name == "pois" }.flatMap { layer ->
        layer.features.mapNotNull { feature ->
            val tags = feature.tags.toMap()
            val name = tags["name"]?.text()
            if (tags["kind"]?.text() != "peak" || name.isNullOrBlank()) return@mapNotNull null
            val (right, down) = feature.firstPoint
            TilePeak(name, tags["elevation"]?.wholeNumber()?.toInt(), right.toDouble() / layer.extent, down.toDouble() / layer.extent)
        }
    }.toList()
