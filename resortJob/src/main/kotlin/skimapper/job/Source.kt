package skimapper.job

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import skimapper.core.Difficulty
import skimapper.core.Point
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.file.Path
import kotlin.io.path.inputStream
import kotlin.io.path.name

/** A point with its height in metres, if OpenSkiData has one. */
internal data class Spot(val point: Point, val elevation: Double?)

/**
 * A run or lift from OpenSkiData. [difficulty] is the source's, or null for a lift or a run that it calls freeride. [ways] and [relations] are the OpenStreetMap IDs of what
 * it was made from. Only the ways help to recognise it later, because one relation can cover hundreds of runs.
 */
internal data class SourceLine(
    val id: String,
    val name: String?,
    val difficulty: Difficulty?,
    val ways: List<Long>,
    val relations: List<Long>,
    val line: List<Spot>,
)

internal enum class LeftOut(val label: String) {
    RUN_NOT_OPERATING("runs that aren't operating"),
    NOT_DOWNHILL("runs that aren't for downhill skiing"),
    EXTREME("runs with difficulty extreme"),
    NO_DIFFICULTY("runs with no difficulty"),
    DRAWN_AS_AREA("runs drawn as an area"),
    NOT_PATROLLED("freeride runs that aren't patrolled"),
    LIFT_NOT_OPERATING("lifts that aren't operating"),
    PRIVATE("private lifts"),
    RAILWAY("railways"),
}

/** The runs and lifts of one area. */
internal class Selection(private val area: Area) {
    /** Without [freerideRuns]. */
    val runs = mutableListOf<SourceLine>()

    /** Runs that the source calls freeride, and those that only their name shows to be, which have a difficulty. */
    val freerideRuns = mutableListOf<SourceLine>()
    val lifts = mutableListOf<SourceLine>()
    val leftOut = mutableMapOf<LeftOut, Int>()

    /** Usable runs and lifts that are only partly inside the area. */
    val crossingRuns = mutableListOf<SourceLine>()
    val crossingLifts = mutableListOf<SourceLine>()

    /** Runs and lifts left out only because their name says they are closed. */
    val closedRuns = mutableListOf<SourceLine>()
    val closedLifts = mutableListOf<SourceLine>()

    fun addRun(feature: Feature) {
        val points = feature.lines.flatten()
        if (points.none { it.point in area }) return
        if (feature.shape == "MultiLineString") throw SourceException("a run's geometry is a MultiLineString")
        val known = feature.text("difficulty")
        val difficulty = when (known) {
            null, "freeride", "extreme" -> null
            "novice" -> Difficulty.NOVICE
            "easy" -> Difficulty.EASY
            "intermediate" -> Difficulty.INTERMEDIATE
            "advanced" -> Difficulty.ADVANCED
            "expert" -> Difficulty.EXPERT
            else -> throw SourceException("difficulty is $known, which isn't known")
        }
        val name = feature.text("name")
        val isFreeride = known == "freeride" || (difficulty != null && isNamedAsFreeride(name))
        val isUnpatrolled = isFreeride && feature.flag("patrolled") == false
        val isOperating = isOperating(feature)
        val uses = feature.texts("uses")
        val ways = feature.sources("way")
        val relations = feature.sources("relation")
        val reason = when {
            !isOperating -> LeftOut.RUN_NOT_OPERATING
            "downhill" !in uses -> LeftOut.NOT_DOWNHILL
            known == "extreme" -> LeftOut.EXTREME
            difficulty == null && !isFreeride -> LeftOut.NO_DIFFICULTY
            feature.shape != "LineString" -> LeftOut.DRAWN_AS_AREA
            isUnpatrolled -> LeftOut.NOT_PATROLLED
            else -> null
        }
        if (reason != null) {
            leftOut.merge(reason, 1, Int::plus)
            return
        }
        val run = SourceLine(feature.id, name, difficulty, ways, relations, points)
        val list = when {
            isNamedAsClosed(name) -> closedRuns
            points.any { it.point !in area } -> crossingRuns
            isFreeride -> freerideRuns
            else -> runs
        }
        list.add(run)
    }

    fun addLift(feature: Feature) {
        val points = feature.lines.flatten()
        if (points.none { it.point in area }) return
        if ("Polygon" in feature.shape) throw SourceException("a lift's geometry is a ${feature.shape}")
        val type = feature.text("liftType")
        if (type !in LIFT_TYPES) throw SourceException("liftType is $type, which isn't known")
        val access = feature.text("access")
        if (access != null && access != "private") throw SourceException("access is $access, which isn't known")
        val isOperating = isOperating(feature)
        val ways = feature.sources("way")
        val relations = feature.sources("relation")
        val reason = when {
            !isOperating -> LeftOut.LIFT_NOT_OPERATING
            access != null -> LeftOut.PRIVATE
            type == "railway" -> LeftOut.RAILWAY
            else -> null
        }
        if (reason != null) {
            leftOut.merge(reason, 1, Int::plus)
            return
        }
        val name = feature.text("name")
        val parts = feature.lines.mapIndexed { index, line ->
            val id = if (feature.lines.size == 1) feature.id else "${feature.id} part ${index + 1}"
            SourceLine(id, name, null, ways, relations, line)
        }
        val list = when {
            isNamedAsClosed(name) -> closedLifts
            points.all { it.point in area } -> lifts
            else -> crossingLifts
        }
        list.addAll(parts)
    }

    private fun isOperating(feature: Feature) = when (val status = feature.text("status")) {
        "operating" -> true
        "proposed", "planned", "construction", "disused", "abandoned" -> false
        else -> throw SourceException("status is $status, which isn't known")
    }

    private companion object {
        val LIFT_TYPES = setOf(
            "cable_car", "gondola", "chair_lift", "mixed_lift", "drag_lift", "t-bar", "j-bar", "platter", "rope_tow",
            "magic_carpet", "funicular", "railway",
        )
    }
}

/** Reads both files once and picks out what is in each area. */
internal fun select(folder: Path, areas: List<Area>, print: (String) -> Unit): List<Selection> {
    val selections = areas.map(::Selection)
    for ((name, add) in listOf(RUNS_FILE to Selection::addRun, LIFTS_FILE to Selection::addLift)) {
        print("Reading $name")
        val ids = mutableSetOf<String>()
        readFeatures(folder.resolve(name)) { feature ->
            if (!ids.add(feature.id)) throw SourceException("another feature has the same ID")
            selections.forEach { add(it, feature) }
        }
    }
    return selections
}

/** Something in OpenSkiData's files that isn't as expected. */
internal class SourceException(message: String) : IllegalArgumentException(message)

/** One feature of a GeoJSON file. Reading a field that isn't there or has the wrong type is an error. */
internal class Feature(json: JsonObject) {
    private val properties = json.member("properties") as? JsonObject ?: throw SourceException("it has no properties")
    private val geometry = json.member("geometry") as? JsonObject ?: throw SourceException("it has no geometry")
    val id = text("id") ?: throw SourceException("its ID is null")
    val shape = geometry.text("type") ?: throw SourceException("its geometry has no type")

    /** The feature's line, the parts of its line, or the edges of its area. */
    val lines: List<List<Spot>> = run {
        val coordinates = geometry.member("coordinates")
        val lines = when (shape) {
            "LineString" -> listOf(coordinates)
            "MultiLineString", "Polygon" -> coordinates.items()
            "MultiPolygon" -> coordinates.items().flatMap { it.items() }
            else -> throw SourceException("its geometry is a $shape")
        }
        lines.map { line -> line.items().map(::spot) }.onEach {
            if (it.size < 2) throw SourceException("it has a line with fewer than two points")
        }
    }

    /** The text, or null if the file says `null`. */
    fun text(name: String): String? = properties.text(name)

    /** True or false, or null if the file says `null`, which means that it isn't known. */
    fun flag(name: String): Boolean? = when (val value = properties.member(name)) {
        JsonNull -> null
        JsonPrimitive(true) -> true
        JsonPrimitive(false) -> false
        else -> throw SourceException("$name is $value, which isn't known")
    }

    fun texts(name: String): List<String> =
        properties.member(name).items().map { it.text() ?: throw SourceException("$name holds something that isn't text") }

    /** The IDs of the OpenStreetMap items it was made from that are of this [kind], `way` or `relation`. */
    fun sources(kind: String): List<Long> = properties.member("sources").items().mapNotNull { element ->
        val source = element as? JsonObject ?: throw SourceException("sources holds something that isn't an object")
        val type = source.text("type")
        if (type != "openstreetmap") throw SourceException("a source's type is $type, which isn't known")
        val id = source.text("id").orEmpty()
        val number = id.substringAfter('/').takeIf { digits -> digits.all { it in '0'..'9' } }?.toLongOrNull()
        val itsKind = id.substringBefore('/')
        if (number == null || itsKind !in listOf("way", "relation")) {
            throw SourceException("a source's ID is $id, which isn't a way or a relation")
        }
        number.takeIf { itsKind == kind }
    }.distinct().sorted()

    private fun spot(element: JsonElement): Spot {
        val numbers = element.items().map { (it as? JsonPrimitive)?.takeIf { number -> !number.isString }?.doubleOrNull }
        val (longitude, latitude) = numbers + listOf(null, null)
        val isRight = longitude != null && longitude in -180.0..180.0 && latitude != null && latitude in -90.0..90.0
        if (!isRight || numbers.size > 3 || null in numbers) {
            throw SourceException("$element isn't a longitude, a latitude and an optional elevation")
        }
        return Spot(Point(longitude, latitude), numbers.getOrNull(2))
    }

    private fun JsonObject.member(name: String) = get(name) ?: throw SourceException("it has no $name")

    private fun JsonObject.text(name: String): String? {
        val value = member(name)
        return if (value == JsonNull) null else value.text() ?: throw SourceException("$name isn't text")
    }

    private fun JsonElement.text() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonElement.items(): List<JsonElement> = this as? JsonArray ?: throw SourceException("$this isn't a list")
}

/** Reads a GeoJSON file one feature at a time, because the files are too big for memory. */
internal fun readFeatures(file: Path, use: (Feature) -> Unit) {
    var count = 0
    try {
        file.inputStream().use { stream ->
            val splitter = FeatureSplitter(stream)
            while (true) {
                val text = splitter.next() ?: break
                count++
                use(Feature(Json.parseToJsonElement(text).jsonObject))
            }
        }
    } catch (error: EOFException) {
        throw JobException("${file.name} is damaged: it ends too early, after $count features", error)
    } catch (error: IllegalArgumentException) { // Includes SerializationException and SourceException.
        val problem = error.message.orEmpty().lineSequence().first().take(300)
        throw JobException("${file.name} isn't as expected, at feature $count: ${problem.printable()}", error)
    }
}

/** Cuts a feature collection into the JSON text of each feature. */
private class FeatureSplitter(stream: InputStream) {
    private val input = stream.buffered(1 shl 16)
    private var started = false

    /** Returns null after the last feature. */
    fun next(): String? {
        if (!started) {
            skipToFeatures()
            started = true
        }
        var byte = readPastSpace()
        if (byte == ','.code) byte = readPastSpace()
        if (byte == ']'.code) {
            // Only the end of the collection may follow, or some features would be missed without anyone knowing.
            while (true) {
                val rest = input.read()
                if (rest == '}'.code) break
                if (rest < 0) throw EOFException()
                if (!isSpace(rest)) throw SourceException("something follows the list of features")
            }
            while (true) {
                val rest = input.read()
                if (rest < 0) return null
                if (!isSpace(rest)) throw SourceException("something follows the end of the feature collection")
            }
        }
        if (byte != '{'.code) throw SourceException("the list of features holds something else")
        return readObject()
    }

    private fun skipToFeatures() {
        val start = StringBuilder()
        do {
            if (start.length > 10_000) throw SourceException("there is no list of features near the start")
            start.append(read().toChar())
        } while (!start.endsWith("[") || !Regex("\"features\"\\s*:\\s*\\[$").containsMatchIn(start))
        if (!Regex("^\\s*\\{.*\"type\"\\s*:\\s*\"FeatureCollection\"", RegexOption.DOT_MATCHES_ALL).containsMatchIn(start)) {
            throw SourceException("it isn't a feature collection")
        }
    }

    private fun readObject(): String {
        val bytes = ByteArrayOutputStream()
        var depth = 1
        var inString = false
        var escaped = false
        bytes.write('{'.code)
        while (depth > 0) {
            val byte = read()
            bytes.write(byte)
            when {
                escaped -> escaped = false
                inString -> if (byte == '\\'.code) escaped = true else if (byte == '"'.code) inString = false
                byte == '"'.code -> inString = true
                byte == '{'.code -> depth++
                byte == '}'.code -> depth--
            }
        }
        return bytes.toString(Charsets.UTF_8)
    }

    private fun readPastSpace(): Int {
        while (true) read().let { if (!isSpace(it)) return it }
    }

    private fun read(): Int = input.read().also { if (it < 0) throw EOFException() }

    private fun isSpace(byte: Int) = byte == ' '.code || byte == '\n'.code || byte == '\r'.code || byte == '\t'.code
}
