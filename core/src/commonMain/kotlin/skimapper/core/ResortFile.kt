package skimapper.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The trial resort format. Lines run in the direction of travel: runs downhill, lifts uphill. */
@Serializable
internal data class ResortFile(
    val formatVersion: Int,
    val name: String,
    val licence: String,
    val credit: String,
    val route: RouteEnds,
    val runs: List<Run>,
    val lifts: List<Lift>,
    val walkingLinks: List<WalkingLink>,
    /** A two-letter ISO 3166-1 code in capitals, which decides how difficulties are shown. */
    val country: String? = null,
    /** Null if there are no freeride runs. */
    val freeride: Freeride? = null,
) {
    fun encode(): ByteArray = Json.encodeToString(this).encodeToByteArray()

    companion object {
        const val FORMAT_VERSION = 1

        /** @throws ResortFormatException if the file is damaged or in a format this app doesn't know. */
        fun decode(bytes: ByteArray): ResortFile = try {
            val text = bytes.decodeToString(throwOnInvalidSequence = true)
            // Checked first, because a later format may not fit the classes below.
            val version = Json.parseToJsonElement(text).jsonObject.getValue("formatVersion").jsonPrimitive.int
            if (version != FORMAT_VERSION) throw ResortFormatException("Unknown resort format version $version")
            Json.decodeFromString<ResortFile>(text).also(::validate)
        } catch (error: IllegalArgumentException) { // Includes SerializationException.
            throw ResortFormatException("The resort file is damaged", error)
        } catch (error: NoSuchElementException) {
            throw ResortFormatException("The resort file has no format version", error)
        } catch (error: CharacterCodingException) {
            throw ResortFormatException("The resort file isn't text", error)
        }

        private fun validate(resort: ResortFile) {
            val lines = resort.runs.map { it.id to it.line } +
                resort.lifts.map { it.id to it.line } +
                resort.walkingLinks.map { it.id to it.line } +
                resort.freeride?.runs.orEmpty().map { it.id to it.line } +
                resort.freeride?.walkingLinks.orEmpty().map { it.id to it.line }
            lines.forEach { (id, line) -> require(line.size >= 2) { "$id has no line" } }
            require(lines.distinctBy { it.first }.size == lines.size) { "Two items share an ID" }
        }
    }
}

internal class ResortFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Serializable
internal data class RouteEnds(val start: Point, val end: Point)

@Serializable
internal data class Run(
    val id: String,
    val name: String? = null,
    val difficulty: Difficulty,
    val line: List<Point>,
)

@Serializable
internal data class Lift(val id: String, val name: String? = null, val line: List<Point>)

/** A short walk between two points, usable both ways. */
@Serializable
internal data class WalkingLink(val id: String, val line: List<Point>)

/**
 * Runs that aren't groomed and may not be made safe from avalanches. They are kept apart from [ResortFile.runs] so that
 * nothing can show or use one as an ordinary run by accident.
 */
@Serializable
internal data class Freeride(
    val runs: List<FreerideRun>,
    /** The links that join these runs to the resort. A route may use one only when it may use these runs. */
    val walkingLinks: List<WalkingLink>,
)

/** It has no difficulty on purpose, because a colour would make it look like a groomed run. */
@Serializable
internal data class FreerideRun(val id: String, val name: String? = null, val line: List<Point>)

/** Easiest first. */
@Serializable
internal enum class Difficulty {
    @SerialName("novice") NOVICE,
    @SerialName("easy") EASY,
    @SerialName("intermediate") INTERMEDIATE,
    @SerialName("advanced") ADVANCED,
    @SerialName("expert") EXPERT,
}

@Serializable(with = PointSerializer::class)
internal data class Point(val longitude: Double, val latitude: Double)

/** Stores a point as GeoJSON does: `[longitude, latitude]`. */
internal object PointSerializer : KSerializer<Point> {
    private val numbers = ListSerializer(Double.serializer())
    override val descriptor: SerialDescriptor = SerialDescriptor("skimapper.core.Point", numbers.descriptor)

    override fun serialize(encoder: Encoder, value: Point) =
        encoder.encodeSerializableValue(numbers, listOf(value.longitude, value.latitude))

    override fun deserialize(decoder: Decoder): Point {
        val values = decoder.decodeSerializableValue(numbers)
        if (values.size != 2) throw SerializationException("A point needs a longitude and a latitude")
        return Point(values[0], values[1])
    }
}
