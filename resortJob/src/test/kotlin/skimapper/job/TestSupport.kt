package skimapper.job

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import skimapper.core.Point
import skimapper.core.ResortFile
import java.net.URI
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

private const val METRES_PER_DEGREE = 6_371_008.8 * PI / 180

/** A place given in metres east and north of the corner of the made-up resorts, and metres above the sea. */
internal class At(east: Number, north: Number, val height: Number? = 1000) {
    val point = Point(
        round(7.0 + east.toDouble() / (METRES_PER_DEGREE * cos(46.0 * PI / 180))),
        round(46.0 + north.toDouble() / METRES_PER_DEGREE),
    )
    val json = JsonArray(listOfNotNull(point.longitude, point.latitude, height).map(::JsonPrimitive))

    private fun round(degrees: Double) = (degrees * 1e7).roundToLong() / 1e7
}

internal fun line(vararg places: At): JsonObject = shape("LineString", JsonArray(places.map { it.json }))

internal fun shape(type: String, coordinates: JsonElement) = buildJsonObject {
    put("type", type)
    put("coordinates", coordinates)
}

internal fun sourceRun(
    id: String,
    vararg places: At,
    name: String? = id,
    difficulty: String? = "easy",
    uses: List<String> = listOf("downhill"),
    status: String? = "operating",
    geometry: JsonObject = line(*places),
    sources: List<String> = listOf(wayFor(id)),
    patrolled: JsonPrimitive = JsonNull,
    grooming: String? = null,
) = feature(geometry, "id" to JsonPrimitive(id), "name" to JsonPrimitive(name), "difficulty" to JsonPrimitive(difficulty),
    "uses" to JsonArray(uses.map(::JsonPrimitive)), "status" to JsonPrimitive(status), "sources" to sourcesOf(sources),
    "patrolled" to patrolled, "grooming" to JsonPrimitive(grooming))

internal fun sourceLift(
    id: String,
    vararg places: At,
    name: String? = id,
    type: String = "chair_lift",
    status: String? = "operating",
    access: String? = null,
    geometry: JsonObject = line(*places),
    sources: List<String> = listOf(wayFor(id)),
) = feature(geometry, "id" to JsonPrimitive(id), "name" to JsonPrimitive(name), "liftType" to JsonPrimitive(type),
    "status" to JsonPrimitive(status), "access" to JsonPrimitive(access),
    "sources" to sourcesOf(sources))

/** A way ID that differs for each of OpenSkiData's IDs. */
private fun wayFor(id: String) = "way/${id.hashCode().toUInt()}"

private fun sourcesOf(ids: List<String>) = JsonArray(ids.map { id ->
    buildJsonObject {
        put("id", id)
        put("type", "openstreetmap")
    }
})

private fun feature(geometry: JsonObject, vararg properties: Pair<String, JsonElement>) = buildJsonObject {
    put("type", "Feature")
    put("properties", JsonObject(properties.toMap() + ("skiAreas" to JsonArray(listOf(JsonNull)))))
    put("geometry", geometry)
}

internal fun JsonObject.without(property: String): JsonObject =
    JsonObject(this + ("properties" to JsonObject((getValue("properties") as JsonObject) - property)))

internal class FakeClock(var now: Instant = Instant.parse("2026-12-24T08:00:00Z")) : Clock() {
    override fun instant() = now
    override fun getZone() = ZoneOffset.UTC
    override fun withZone(zone: java.time.ZoneId) = this
}

/** Runs the job in a temporary folder, on made-up data. */
internal class Workspace {
    val data: Path = createTempDirectory("resort-job-test")
    val source: Path = data.resolve(".source")
    val clock = FakeClock()
    val output = mutableListOf<String>()
    /** The style, fonts and icons for every package, and the trial's base map. */
    var shared: Path = Path(checkNotNull(System.getenv("RESORT_PACKAGE")) { "RESORT_PACKAGE isn't set" })
    var server = URI("http://localhost:1/")
    var onPrint: (String) -> Unit = {}

    fun run(vararg arguments: String): Int {
        output.clear()
        return runJob(arguments.toList(), data, shared, server, clock) {
            output += it
            onPrint(it)
        }
    }

    fun sources(runs: List<JsonObject>, lifts: List<JsonObject>, day: Int = 24) {
        source.createDirectories()
        source.resolve(RUNS_FILE).writeText(collection(runs))
        source.resolve(LIFTS_FILE).writeText(collection(lifts))
        val file = DownloadedFile("2026-12-24T07:00:00Z", "$day Dec 2026 06:15:08 GMT")
        val record = DownloadRecord("2026-12-24T07:00:00Z", mapOf(RUNS_FILE to file, LIFTS_FILE to file))
        source.resolve("downloads.json").writeText(Json.encodeToString(record))
    }

    /** The area is 2,000 metres square. */
    fun settings(
        id: String,
        start: At,
        end: At,
        links: List<HandWrittenLink> = emptyList(),
        limits: LowerLimits? = null,
        sameAs: List<SameAs> = emptyList(),
        west: Int = -500,
    ) {
        val corners = At(west, -500).point to At(west + 2000, 1500).point
        val area = Area(corners.first.latitude, corners.first.longitude, corners.second.latitude, corners.second.longitude)
        val settings =
            Settings(id, "Test resort", "CH", area, skimapper.core.RouteEnds(start.point, end.point), links, limits, sameAs)
        data.resolve(id).createDirectories().resolve("settings.json").writeText(Json.encodeToString(settings))
    }

    fun resort(id: String = "test") = ResortFile.decode(data.resolve(id).resolve(RESORT_FILE).readBytes())
    fun ids(id: String = "test") = checkNotNull(IdList.read(data.resolve(id).resolve(IDS_FILE)))
    fun report(id: String = "test") = data.resolve(id).resolve(REPORT_FILE).readText()

    companion object {
        fun collection(features: List<JsonObject>) =
            """{"type":"FeatureCollection","features":[""" + "\n" + features.joinToString(",\n") + "\n]}\n"
    }
}
