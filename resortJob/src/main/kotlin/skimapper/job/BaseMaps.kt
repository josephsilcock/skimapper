package skimapper.job

import skimapper.core.BaseMap
import skimapper.core.MapArea
import java.io.IOException
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.inputStream
import kotlin.io.path.isExecutable
import kotlin.io.path.isRegularFile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.tan

private const val BUILDS = "https://build.protomaps.com"
private const val INSTRUCTIONS = "docs/development.md says how to get go-pmtiles"

/** How far the base map goes past the resort's area on each side, in ten-millionths of a degree. */
private const val MARGIN_EAST_WEST = 200_000L
private const val MARGIN_NORTH_SOUTH = 150_000L

private const val HEADER_SIZE = 127
private const val VECTOR_TILES = 1
internal const val MAX_ZOOM = 15

/** How far past the base map a large phone can show, in points: all that is below the middle of the uncovered map. */
private const val REACH_NEEDED = 600

/** The base maps cut from Protomaps' map of the world, one for each resort. They are in [chosenFolder] if it isn't null. */
internal class BaseMaps(private val data: Path, private val chosenFolder: Path?, private val print: (String) -> Unit) {
    private val folder = chosenFolder ?: data.resolve(".base-maps")

    fun file(id: String): Path = folder.resolve("$id.pmtiles")

    /** The command that cuts a resort's base map, to show to the person running the job. */
    fun command(id: String): String {
        val option = chosenFolder?.let { " --base-maps $it" }.orEmpty()
        return "  ./gradlew :resortJob:run --args=\"base-map $id --pmtiles /path/to/pmtiles --date YYYYMMDD$option\""
    }

    /** Cuts the base map of one resort, or of all of them if [id] is null, with the go-pmtiles program at [tool]. */
    fun cut(id: String?, tool: Path, date: String) = cut(chosenResorts(data, id), tool, date)

    /** Cuts only the base maps that are missing or can't be used. If there are none, [tool] and [date] can be null. */
    fun cutNeeded(id: String?, tool: Path?, date: String?) {
        val needed = chosenResorts(data, id).filter { resort ->
            val problem = problemWith(resort)
            print(if (problem == null) "$resort: the base map can be used again" else "$resort: needs a new base map, because $problem")
            problem != null
        }
        if (needed.isEmpty()) return
        if (tool == null || date == null) {
            throw JobException("These resorts need a new base map: ${needed.joinToString()}. Give the date of a recent Protomaps build")
        }
        cut(needed, tool, date)
    }

    private fun problemWith(id: String): String? {
        val area = readSettings(data, id).area
        if (!file(id).exists()) return "there isn't one"
        return try {
            checkBaseMap(file(id), area)
            null
        } catch (error: JobException) {
            error.message
        } catch (error: IOException) {
            throw JobException("The base map can't be read: ${error.message}", error)
        }
    }

    private fun cut(resorts: List<String>, tool: Path, date: String) {
        try {
            LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE)
        } catch (error: DateTimeException) {
            throw JobException("The date must be like 20261223, not $date", error)
        }
        if (!tool.isRegularFile() || !tool.isExecutable()) {
            throw JobException("There is no program that can be run at $tool. $INSTRUCTIONS")
        }
        val failed = mutableMapOf<String, Failure>()
        for (resort in resorts) {
            tryResort(resort, failed, print) { cutOne(resort, tool, date) }
        }
        if (failed.isNotEmpty()) throw JobException("Not cut: ${failed.keys.joinToString()}")
    }

    private fun cutOne(id: String, tool: Path, date: String) {
        val area = readSettings(data, id).area
        val kept = if (file(id).exists()) " The old base map is still there." else ""
        try {
            folder.createDirectories()
            val temporary = createTempDirectory(folder, ".$id-")
            try {
                print("$id: cutting the base map from the build of $date")
                val part = temporary.resolve("part.pmtiles")
                extract(tool, date, area, part, kept)
                print("$id: checking")
                try {
                    checkBaseMap(part, area)
                } catch (error: JobException) {
                    throw JobException("The new base map can't be used: ${error.message}.$kept", error)
                }
                Files.move(part, file(id), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                temporary.toFile().deleteRecursively()
            }
        } catch (error: IOException) {
            throw JobException("The base map can't be written: ${error.message}.$kept", error)
        }
        print("$id: the base map is ${file(id).fileSize()} bytes, in ${file(id)}")
    }

    private fun extract(tool: Path, date: String, area: Area, output: Path, kept: String) {
        val box = withMargin(area).joinToString(",") { BigDecimal.valueOf(it, 7).stripTrailingZeros().toPlainString() }
        val process = try {
            ProcessBuilder(
                tool.absolutePathString(), "extract", "$BUILDS/$date.pmtiles", output.absolutePathString(), "--bbox=$box",
            ).redirectErrorStream(true).start()
        } catch (error: IOException) {
            throw JobException("$tool can't be run: ${error.message}. $INSTRUCTIONS", error)
        }
        val message = process.inputStream.use { it.readAllBytes().decodeToString() }
        if (process.waitFor() != 0 || !output.exists()) {
            val lines = message.split('\n', '\r').map { it.printable().trim() }.filter { it.isNotEmpty() }.takeLast(5)
            throw JobException(
                (listOf("The base map couldn't be cut. go-pmtiles said:") + lines).joinToString("\n  ") +
                    "\nProtomaps keeps daily builds for about a week. If the one for $date is no longer there, " +
                    "try a newer date.$kept",
            )
        }
    }
}

/** The west, south, east and north of the base map for a resort, in ten-millionths of a degree, as PMTiles stores them. */
private fun withMargin(area: Area): List<Long> {
    fun units(degrees: Double) = (degrees * 1e7).roundToLong()
    return listOf(
        units(area.west) - MARGIN_EAST_WEST,
        units(area.south) - MARGIN_NORTH_SOUTH,
        units(area.east) + MARGIN_EAST_WEST,
        units(area.north) + MARGIN_NORTH_SOUTH,
    )
}

/**
 * Checks a base map's header.
 *
 * @return the area that it covers.
 * @throws JobException if it isn't the right base map for a resort with this [area].
 */
internal fun checkBaseMap(file: Path, area: Area): MapArea {
    val covered = checkHeader(file)
    // go-pmtiles rounds down, so a number can be one less than it should be.
    if (covered.zip(withMargin(area)).any { (actual, expected) -> abs(actual - expected) > 1 }) {
        throw JobException("it covers a different area, because the resort's settings have changed since it was cut")
    }
    return mapArea(covered)
}

/** Checks a base map's header, for a package that says that it covers this [area]. */
internal fun checkBaseMap(file: Path, area: MapArea): MapArea {
    if (mapArea(checkHeader(file)) != area) throw JobException("it covers a different area from the one in its package's manifest")
    return area
}

private fun mapArea(covered: List<Long>): MapArea {
    val (west, south, east, north) = covered.map { it / 1e7 }
    return MapArea(west = west, south = south, east = east, north = north)
}

/**
 * The apps fill the screen past a base map with the rest of its tiles from [BaseMap.WIDE_ZOOM].
 *
 * @return a warning for each side where those don't go far enough past [area] when the map is zoomed right out.
 */
internal fun shortSides(area: MapArea): List<String> {
    val tiles = 2.0.pow(BaseMap.WIDE_ZOOM)
    fun across(longitude: Double) = (longitude + 180) / 360 * tiles
    fun down(latitude: Double) = (1 - asinh(tan(latitude * PI / 180)) / PI) / 2 * tiles
    val pointsPerTile = 512 * 2.0.pow(BaseMap.MIN_ZOOM - BaseMap.WIDE_ZOOM)
    return listOf(
        "west" to across(area.west).let { it - floor(it) },
        "east" to across(area.east).let { ceil(it) - it },
        "north" to down(area.north).let { it - floor(it) },
        "south" to down(area.south).let { ceil(it) - it },
    ).map { (side, reach) -> side to (reach * pointsPerTile).toInt() }.filter { (_, points) -> points < REACH_NEEDED }
        .map { (side, points) ->
            "the map may not fill the screen on the $side side. It reaches $points points past the base map at zoom " +
                "${BaseMap.MIN_ZOOM.toInt()}, and a large phone can need $REACH_NEEDED"
        }
}

/**
 * Checks everything in the header but the area. https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md
 * describes it.
 *
 * @return the west, south, east and north of the area, in ten-millionths of a degree.
 */
private fun checkHeader(file: Path): List<Long> {
    val size = file.fileSize()
    val header = ByteBuffer.wrap(file.inputStream().use { it.readNBytes(HEADER_SIZE) }).order(ByteOrder.LITTLE_ENDIAN)
    if (header.limit() < HEADER_SIZE || header.array().decodeToString(0, 7) != "PMTiles") {
        throw JobException("it isn't a PMTiles file")
    }
    if (header[7].toInt() != 3) throw JobException("it is PMTiles version ${header[7]}, not 3")
    if (header[99].toInt() != VECTOR_TILES) throw JobException("its tiles aren't vector tiles")
    if (header[100].toInt() != 0 || header[101].toInt() != MAX_ZOOM) {
        throw JobException("it has zooms ${header[100]} to ${header[101]}, not 0 to $MAX_ZOOM")
    }

    // The root directory, metadata, leaf directories and tiles, each with an offset and a length.
    val ends = listOf(8, 24, 40, 56).map { position ->
        val offset = header.getLong(position)
        val length = header.getLong(position + 8)
        if (offset !in HEADER_SIZE..size || length !in 0..size - offset) {
            throw JobException("it is cut short or damaged, because its header describes more than its $size bytes")
        }
        offset + length
    }
    if (ends.max() != size) throw JobException("it is $size bytes long, but its header says ${ends.max()}")

    return listOf(102, 106, 110, 114).map { header.getInt(it).toLong() }
}
