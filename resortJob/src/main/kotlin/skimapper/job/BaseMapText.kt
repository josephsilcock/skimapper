package skimapper.job

import skimapper.core.BaseMap
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/** MapLibre also loads tiles this many zooms further out than the map, to have something to show quickly. */
private const val EARLY_ZOOMS = 4

/** The furthest out that the apps load tiles. */
internal val LOWEST_ZOOM = (BaseMap.MIN_ZOOM.toInt() - EARLY_ZOOMS).coerceAtLeast(0)

/** The most that a compressed tile or directory can expand to. The largest tile so far is half a megabyte. */
internal const val EXPANDED_LIMIT = 10 * 1024 * 1024

private const val NOT_COMPRESSED = 1
private const val GZIP = 2

/** Text that the map shows from the base map: a [field] of everything in the source layer called [layer]. */
internal data class MapText(val layer: String, val field: String)

/**
 * Reads the text that phones can load from a base map whose header [checkBaseMap] has accepted.
 *
 * @return each different text, with the lowest zoom from [LOWEST_ZOOM] where it appears.
 * @throws DamagedException if the contents can't be read.
 */
internal fun readMapTexts(baseMap: ByteArray, wanted: Set<MapText>): Map<String, Int> {
    val found = mutableMapOf<String, Int>()
    if (wanted.isEmpty()) return found
    val archive = Archive(baseMap)
    // Neighbouring tiles with the same contents, such as empty forest, are stored once.
    val zooms = mutableMapOf<Archive.Place, Int>()
    archive.forEachPlace(LOWEST_ZOOM) { place, tiles -> zooms.merge(place, zoomOf(tiles.first), ::minOf) }
    for ((place, zoom) in zooms) {
        for (text in textsIn(archive.tile(place), wanted)) found.merge(text, zoom, ::minOf)
    }
    return found
}

/** Reads tiles from a PMTiles file: https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md. */
internal class Archive(private val bytes: ByteArray) {
    /** Where something is within its section of the file. */
    data class Place(val offset: Long, val length: Long)

    private val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val leaves = section(40)
    private val tiles = section(56)

    private fun section(position: Int) = Place(header.getLong(position), header.getLong(position + 8))

    fun tile(place: Place) = ProtocolBuffer(expand(tiles, place, header[98].toInt()))

    /** Calls [use] for each place with a tile from [lowestZoom], and the numbers of the tiles that are there. */
    fun forEachPlace(lowestZoom: Int, use: (place: Place, tiles: LongRange) -> Unit) {
        val root = section(8)
        val waiting = ArrayDeque(listOf(root to Place(0, root.length)))
        val seen = mutableSetOf<Place>()
        while (waiting.isNotEmpty()) {
            val (section, place) = waiting.removeFirst()
            for (entry in readDirectory(ProtocolBuffer(expand(section, place, header[97].toInt())))) {
                if (entry.count == 0L) {
                    if (!seen.add(entry.place)) throw DamagedException("two of its directories are the same")
                    waiting += leaves to entry.place
                } else if (entry.firstTile + entry.count > firstTile(lowestZoom)) {
                    use(entry.place, maxOf(entry.firstTile, firstTile(lowestZoom))..<entry.firstTile + entry.count)
                }
            }
        }
    }

    /** A tile, or several in a row that are the same. If [count] is 0, it is another directory. */
    private class Entry(val firstTile: Long, val count: Long, val place: Place)

    private fun readDirectory(directory: ProtocolBuffer): List<Entry> {
        val size = directory.number()
        // Each entry is at least four bytes.
        if (size !in 1..directory.remaining / 4) throw DamagedException("it has a directory of the wrong size")
        fun column() = LongArray(size.toInt()) { directory.number() }

        val limit = firstTile(MAX_ZOOM + 1)
        var tile = 0L
        val firstTiles = column().map { difference ->
            if (difference !in 0..<limit - tile) throw DamagedException("it has a tile beyond zoom $MAX_ZOOM")
            tile += difference
            tile
        }
        val counts = column()
        val lengths = column()
        var next = 0L
        return column().mapIndexed { index, number ->
            if (counts[index] !in 0..limit - firstTiles[index]) throw DamagedException("it has a tile beyond zoom $MAX_ZOOM")
            // 0 means straight after the one before.
            val offset = if (number == 0L && index > 0) next else number - 1
            val place = Place(offset, lengths[index])
            next = offset + lengths[index]
            Entry(firstTiles[index], counts[index], place)
        }
    }

    private fun expand(section: Place, place: Place, compression: Int): ByteArray {
        if (place.offset !in 0..section.length || place.length !in 1..section.length - place.offset) {
            throw DamagedException("part of it is missing")
        }
        val start = (section.offset + place.offset).toInt()
        return when (compression) {
            NOT_COMPRESSED -> bytes.copyOfRange(start, start + place.length.toInt())
            GZIP -> {
                val expanded = try {
                    GZIPInputStream(ByteArrayInputStream(bytes, start, place.length.toInt())).use { it.readNBytes(EXPANDED_LIMIT + 1) }
                } catch (error: IOException) {
                    throw DamagedException("part of it can't be decompressed", error)
                }
                if (expanded.size > EXPANDED_LIMIT) throw DamagedException("part of it expands to more than $EXPANDED_LIMIT bytes")
                expanded
            }
            else -> throw DamagedException("it has an unknown type of compression")
        }
    }
}

/** Tiles are numbered from zoom 0, which has one, and each zoom has four times as many as the last. */
private fun firstTile(zoom: Int): Long = ((1L shl 2 * zoom) - 1) / 3

internal fun zoomOf(tile: Long): Int = (0..MAX_ZOOM).first { tile < firstTile(it + 1) }

/** Where a tile is in its zoom. They are numbered along a Hilbert curve, which keeps neighbours close together. */
internal fun columnAndRow(tile: Long): Pair<Long, Long> {
    val zoom = zoomOf(tile)
    var rest = tile - firstTile(zoom)
    var column = 0L
    var row = 0L
    for (level in 0..<zoom) {
        val side = 1L shl level
        val right = rest shr 1 and 1
        val down = (rest xor right) and 1
        if (down == 0L) {
            if (right == 1L) {
                column = side - 1 - column
                row = side - 1 - row
            }
            column = row.also { row = column }
        }
        column += side * right
        row += side * down
        rest = rest shr 2
    }
    return column to row
}

/** Reads a tile: https://github.com/mapbox/vector-tile-spec/tree/master/2.1. */
private fun textsIn(tile: ProtocolBuffer, wanted: Set<MapText>): Set<String> {
    val texts = mutableSetOf<String>()
    for (layer in layersIn(tile)) {
        val fields = wanted.filter { it.layer == layer.name }.map { it.field }
        if (fields.isEmpty()) continue
        for (feature in layer.features) {
            // A value that isn't text is a number, true or false. The font file for those is always needed.
            feature.tags.filter { it.first in fields }.mapNotNullTo(texts) { it.second.text() }
        }
    }
    return texts
}

internal fun layersIn(tile: ProtocolBuffer): Sequence<TileLayer> = tile.fields().filter { it.id == 3L }.map { TileLayer(it.content()) }

internal class TileLayer(contents: ProtocolBuffer) {
    private val parts = contents.fields().groupBy { it.id }
    private fun part(id: Long) = parts[id].orEmpty()

    val name = part(1).lastOrNull()?.content()?.text()

    /** How many units each side of the tile is divided into. */
    val extent: Long
        get() = (part(5).lastOrNull()?.number() ?: 4096).also { if (it < 1) throw DamagedException("a tile has no size") }

    val features: Sequence<TileFeature>
        get() {
            val keys = part(3).map { it.content().text() }
            val values = part(4)
            return part(2).asSequence().map { TileFeature(it.content().fields().toList(), keys, values) }
        }
}

internal class TileFeature(private val parts: List<ProtocolBuffer.Field>, keys: List<String>, values: List<ProtocolBuffer.Field>) {
    val tags: List<Pair<String, TagValue>> = parts.filter { it.id == 2L }.flatMap { tags ->
        tags.content().numbers().chunked(2).map { tag ->
            if (tag.size != 2 || tag[0] !in keys.indices || tag[1] !in values.indices) {
                throw DamagedException("a tile refers to something that isn't there")
            }
            keys[tag[0].toInt()] to TagValue(values[tag[1].toInt()])
        }
    }

    /** The first point of the shape, in the layer's units from the left and the top of the tile. */
    val firstPoint: Pair<Long, Long>
        get() {
            val numbers = parts.filter { it.id == 4L }.flatMap { it.content().numbers() }
            if (numbers.size < 3) throw DamagedException("a tile has a shape with no points")
            return signed(numbers[1]) to signed(numbers[2])
        }
}

internal class TagValue(private val value: ProtocolBuffer.Field) {
    private val parts get() = value.content().fields()

    fun text(): String? = parts.lastOrNull { it.id == 1L }?.content()?.text()

    /** Null for text, true, false or a number that may not be whole. */
    fun wholeNumber(): Long? = parts.lastOrNull { it.id in 4L..6L }?.let { if (it.id == 6L) signed(it.number()) else it.number() }
}

/** Small negative numbers are stored as small positive ones. */
private fun signed(number: Long): Long = (number ushr 1) xor -(number and 1)
