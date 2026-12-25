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
    archive.forEachTile { place, zoom -> zooms.merge(place, zoom, ::minOf) }
    for ((place, zoom) in zooms) {
        for (text in textsIn(archive.tile(place), wanted)) found.merge(text, zoom, ::minOf)
    }
    return found
}

/** Reads tiles from a PMTiles file: https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md. */
private class Archive(private val bytes: ByteArray) {
    /** Where something is within its section of the file. */
    data class Place(val offset: Long, val length: Long)

    private val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val leaves = section(40)
    private val tiles = section(56)

    private fun section(position: Int) = Place(header.getLong(position), header.getLong(position + 8))

    fun tile(place: Place) = ProtocolBuffer(expand(tiles, place, header[98].toInt()))

    /** Calls [use] for each tile that phones can load. */
    fun forEachTile(use: (place: Place, zoom: Int) -> Unit) {
        val root = section(8)
        val waiting = ArrayDeque(listOf(root to Place(0, root.length)))
        val seen = mutableSetOf<Place>()
        while (waiting.isNotEmpty()) {
            val (section, place) = waiting.removeFirst()
            for (entry in readDirectory(ProtocolBuffer(expand(section, place, header[97].toInt())))) {
                if (entry.count == 0L) {
                    if (!seen.add(entry.place)) throw DamagedException("two of its directories are the same")
                    waiting += leaves to entry.place
                } else if (entry.firstTile + entry.count > firstTile(LOWEST_ZOOM)) {
                    use(entry.place, (LOWEST_ZOOM..MAX_ZOOM).first { entry.firstTile < firstTile(it + 1) })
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

/** Reads a tile: https://github.com/mapbox/vector-tile-spec/tree/master/2.1. */
private fun textsIn(tile: ProtocolBuffer, wanted: Set<MapText>): Set<String> {
    val texts = mutableSetOf<String>()
    for (layer in tile.fields().filter { it.id == 3L }) {
        val parts = layer.content().fields().groupBy { it.id }
        fun part(id: Long) = parts[id].orEmpty()

        val name = part(1).lastOrNull()?.content()?.text()
        val fields = wanted.filter { it.layer == name }.map { it.field }
        if (fields.isEmpty()) continue
        val keys = part(3).map { it.content().text() }
        val values = part(4)
        for (feature in part(2)) {
            for (tags in feature.content().fields().filter { it.id == 2L }) {
                for (tag in tags.content().numbers().chunked(2)) {
                    if (tag.size != 2 || tag[0] !in keys.indices || tag[1] !in values.indices) {
                        throw DamagedException("a tile refers to something that isn't there")
                    }
                    // A value that isn't text is a number, true or false. The font file for those is always needed.
                    if (keys[tag[0].toInt()] in fields) {
                        values[tag[1].toInt()].content().fields().filter { it.id == 1L }.mapTo(texts) { it.content().text() }
                    }
                }
            }
        }
    }
    return texts
}
