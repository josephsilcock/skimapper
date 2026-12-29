package skimapper.job

import kotlinx.serialization.json.Json
import skimapper.core.Difficulty
import skimapper.core.Lift
import skimapper.core.PackageManifest
import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.RouteEnds
import skimapper.core.Run
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import java.util.zip.GZIPOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.readBytes
import kotlin.io.path.walk
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/** The trial's base map covers this area with the margin added. */
internal val trialArea = Area(south = 46.079, west = 7.21, north = 46.107, east = 7.262)

internal val Workspace.trialBaseMap: ByteArray get() = shared.resolve("basemap.pmtiles").readBytes()

/** Adds a resort with one lift, and a run from its top to its bottom, to the workspace. */
internal fun Workspace.resortInTrialArea(
    id: String = "test",
    runName: String? = "Run",
    liftName: String? = "Lift",
    area: Area = trialArea,
) {
    val bottom = Point(7.23, 46.09)
    val top = Point(7.24, 46.1)
    val middle = Point(7.24, 46.09)
    val route = RouteEnds(bottom, middle)
    val folder = data.resolve(id).createDirectories()
    folder.resolve("settings.json").writeText(Json.encodeToString(Settings(id, "Test resort", "CH", area, route)))
    val resort = ResortFile(
        ResortFile.FORMAT_VERSION, "Test resort", LICENCE, CREDIT, route,
        runs = listOf(Run("run-1", runName, Difficulty.EASY, listOf(top, middle, bottom))),
        lifts = listOf(Lift("lift-1", liftName, listOf(bottom, top))),
        walkingLinks = emptyList(),
        country = "CH",
    )
    folder.resolve(RESORT_FILE).writeBytes(resort.encode())
}

internal fun Workspace.baseMap(id: String = "test", bytes: ByteArray = trialBaseMap) =
    data.resolve(".base-maps").createDirectories().resolve("$id.pmtiles").writeBytes(bytes)

internal fun Workspace.packaged(id: String = "test"): Path = data.resolve(".packages").resolve(id)

internal fun Workspace.manifest(id: String = "test") =
    PackageManifest.decode(packaged(id).resolve(PackageManifest.PATH).readBytes())

/** A copy of the file with some bytes of its header replaced. */
internal fun ByteArray.with(position: Int, vararg bytes: Int): ByteArray =
    copyOf().also { copy -> bytes.forEachIndexed { index, byte -> copy[position + index] = byte.toByte() } }

internal fun ByteArray.withLong(position: Int, value: Long): ByteArray =
    copyOf().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putLong(position, value) }

/** Every file in a folder, with its contents. */
internal fun contents(folder: Path): Map<String, List<Byte>> =
    folder.walk().associate { folder.relativize(it).toString() to it.readBytes().asList() }

/** A field of a Protocol Buffers message that holds a number. */
internal fun numberField(id: Int, value: Int): ByteArray = numberBytes(id * 8L) + numberBytes(value.toLong())

/** A field of a Protocol Buffers message that holds bytes. */
internal fun bytesField(id: Int, value: ByteArray): ByteArray = numberBytes(id * 8L + 2) + numberBytes(value.size.toLong()) + value

internal fun textField(id: Int, value: String) = bytesField(id, value.encodeToByteArray())

internal fun numberBytes(value: Long): ByteArray {
    var rest = value
    val bytes = mutableListOf<Byte>()
    while (rest ushr 7 != 0L) {
        bytes += (rest and 0x7f or 0x80).toByte()
        rest = rest ushr 7
    }
    return (bytes + rest.toByte()).toByteArray()
}

/** A tile with one place for each name, and a road that has a name the map doesn't show. */
internal fun tile(vararg names: String): ByteArray = layer("roads", "дорога") + layer("places", *names)

private fun layer(name: String, vararg names: String): ByteArray {
    val features = names.indices.map { index ->
        bytesField(2, bytesField(2, numberBytes(0) + numberBytes(names.size.toLong()) + numberBytes(1) + numberBytes(index.toLong())))
    }
    val values = names.map { bytesField(4, textField(1, it)) } + bytesField(4, textField(1, "Не показано"))
    return bytesField(3, textField(1, name) + features.join() + textField(3, "name:ru") + textField(3, "name") + values.join())
}

private fun List<ByteArray>.join() = fold(ByteArray(0), ByteArray::plus)

/** A peak in a tile, whose place is in units from the left and the top. */
internal class PeakFeature(
    val name: String?,
    val right: Int,
    val down: Int,
    val height: Int? = null,
    val kind: String = "peak",
    /** The kind of number in the Protocol Buffers message: 4 and 5 are plain, and 6 can be negative. */
    val heightField: Int = 6,
)

/** A tile with these peaks, on a grid with this many units along each side. */
internal fun peakTile(vararg peaks: PeakFeature, extent: Int = 4096, layer: String = "pois"): ByteArray {
    fun signed(value: Int) = if (value < 0) -2 * value - 1 else 2 * value
    val values = mutableListOf<ByteArray>()
    val features = peaks.map { peak ->
        val tags = listOfNotNull(
            0 to textField(1, peak.kind),
            peak.name?.let { 1 to textField(1, it) },
            peak.height?.let { 2 to numberField(peak.heightField, if (peak.heightField == 6) signed(it) else it) },
        ).flatMap { (key, value) -> listOf(key, values.size).also { values += value } }
        // One "move to", then the place.
        val shape = listOf(9, signed(peak.right), signed(peak.down))
        fun numbers(list: List<Int>) = list.map { numberBytes(it.toLong()) }.join()
        bytesField(2, bytesField(2, numbers(tags)) + numberField(3, 1) + bytesField(4, numbers(shape)))
    }
    val keys = listOf("kind", "name", "elevation").map { textField(3, it) }
    return bytesField(3, textField(1, layer) + features.join() + keys.join() + values.map { bytesField(4, it) }.join() + numberField(5, extent))
}

/** A base map for the trial's area with these tiles, each given with its zoom. */
internal fun Workspace.baseMapOf(vararg tiles: Pair<Int, ByteArray>): ByteArray {
    val next = mutableMapOf<Int, Long>()
    val entries = tiles.map { (zoom, contents) ->
        val number = next.getOrElse(zoom) { firstTile(zoom) }
        next[zoom] = number + 1
        DirectoryEntry(number, 1, gzip(contents))
    }.sortedBy { it.firstTile }
    return archive(gzip(directory(entries)), ByteArray(0), entries.map { it.contents }.join())
}

/** A directory entry whose tiles come one after another. */
internal class DirectoryEntry(val firstTile: Long, val count: Long, val contents: ByteArray)

internal fun directory(entries: List<DirectoryEntry>): ByteArray {
    val differences = entries.indices.map { entries[it].firstTile - if (it == 0) 0 else entries[it - 1].firstTile }
    val offsets = entries.indices.map { if (it == 0) 1L else 0L }
    val sizes = entries.map { it.contents.size.toLong() }
    val numbers = listOf(entries.size.toLong()) + differences + entries.map { it.count } + sizes + offsets
    return numbers.map(::numberBytes).join()
}

/** A PMTiles file for the trial's area. */
internal fun Workspace.archive(root: ByteArray, leaves: ByteArray, tiles: ByteArray): ByteArray {
    var header = trialBaseMap.copyOf(127)
    var offset = header.size.toLong()
    for ((position, size) in listOf(8 to root.size, 24 to 0, 40 to leaves.size, 56 to tiles.size)) {
        header = header.withLong(position, offset).withLong(position + 8, size.toLong())
        offset += size
    }
    return header + root + leaves + tiles
}

internal fun gzip(bytes: ByteArray): ByteArray =
    ByteArrayOutputStream().also { output -> GZIPOutputStream(output).use { it.write(bytes) } }.toByteArray()

/** The number of the first tile at each zoom, written out so that the job's sum is checked. */
internal fun firstTile(zoom: Int): Long = listOf(0L, 1, 5, 21, 85, 341, 1365, 5461, 21845, 87381, 349525, 1398101, 5592405, 22369621, 89478485, 357913941)[zoom]
