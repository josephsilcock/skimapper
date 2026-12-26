package skimapper.job

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import skimapper.core.Point
import skimapper.core.RouteEnds
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/** What to include in one resort. Points are written as GeoJSON does: `[longitude, latitude]`. */
@Serializable
internal data class Settings(
    val id: String,
    val name: String,
    /** A two-letter code, such as CH. */
    val country: String,
    val area: Area,
    val route: RouteEnds,
    val links: List<HandWrittenLink> = emptyList(),
    val lowerLimits: LowerLimits? = null,
    val sameAs: List<SameAs> = emptyList(),
)

@Serializable
internal data class Area(val south: Double, val west: Double, val north: Double, val east: Double) {
    operator fun contains(point: Point) = point.latitude in south..north && point.longitude in west..east
}

/** A walking link that the job wouldn't add itself. */
@Serializable
internal data class HandWrittenLink(val from: Point, val to: Point, val reason: String)

/** Replaces the usual percentage of lifts and runs that must join up. */
@Serializable
internal data class LowerLimits(val lifts: Int, val runs: Int, val reason: String)

/** Says whether the run or lift now called [new] is the one that was called [old]. */
@Serializable
internal data class SameAs(val old: String, val new: String, val same: Boolean, val reason: String)

private const val SETTINGS_FILE = "settings.json"

/** The same as in `formats/resort-list.schema.json`. */
private val idPattern = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

internal fun resortIds(data: Path): List<String> =
    if (!data.isDirectory()) emptyList()
    else data.listDirectoryEntries().filter { it.resolve(SETTINGS_FILE).exists() }.map { it.name }.sorted()

/** Returns [id] if there is such a resort, or every resort if it is null. */
internal fun chosenResorts(data: Path, id: String?): List<String> {
    val known = resortIds(data)
    if (known.isEmpty()) throw JobException("There are no resorts in $data")
    if (id != null && id !in known) {
        throw JobException("There is no resort called $id. The ones with settings are: ${known.joinToString()}")
    }
    return if (id == null) known else listOf(id)
}

/** A problem with one resort doesn't stop the others. It is added to [failed]. */
internal fun <T> tryResort(id: String, failed: MutableMap<String, Failure>, print: (String) -> Unit, action: () -> T): T? = try {
    action()
} catch (error: JobException) {
    print("$id failed. ${error.message}")
    failed[id] = Failure(error.message.orEmpty(), error is FaultException)
    null
}

internal fun readSettings(data: Path, id: String): Settings {
    val file = data.resolve(id).resolve(SETTINGS_FILE)
    fun check(isRight: Boolean, problem: String) {
        if (!isRight) throw JobException("$file: $problem")
    }
    val settings = try {
        Json.decodeFromString<Settings>(file.readText())
    } catch (error: IllegalArgumentException) { // Includes SerializationException.
        throw JobException("$file can't be read: ${error.message}", error)
    } catch (error: IOException) {
        throw FaultException("$file can't be read: ${error::class.simpleName}, ${error.message}", error)
    }
    check(
        idPattern.matches(settings.id),
        "the ID must be lower-case letters a to z and digits, with single hyphens between words, such as crans-montana",
    )
    check(settings.id == id, "the ID must be the same as the folder's name")
    check(settings.name.isNotBlank(), "the name is empty")
    check(Regex("[A-Z]{2}").matches(settings.country), "the country must be a two-letter code in capitals")
    val area = settings.area
    check(area.south < area.north && area.west < area.east, "the area is empty")
    check(settings.links.all { it.reason.isNotBlank() }, "every link needs a reason")
    check(settings.sameAs.all { it.reason.isNotBlank() }, "every sameAs needs a reason")
    check(settings.sameAs.none { it.old == it.new }, "the two IDs of a sameAs must be different")
    settings.lowerLimits?.let {
        check(it.reason.isNotBlank(), "the lower limits need a reason")
        check(it.lifts in 0..USUAL_LIMIT && it.runs in 0..USUAL_LIMIT, "the lower limits must be from 0 to $USUAL_LIMIT")
    }
    return settings
}
