package skimapper.job

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import skimapper.core.Point
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readBytes

internal const val IDS_FILE = "ids.json"

/** Every run and lift ID that a resort has ever had, so that later builds can recognise the same runs and lifts. */
@Serializable
internal data class IdList(
    val formatVersion: Int,
    val licence: String,
    val credit: String,
    val source: SourceVersion,
    /** The last different version of the source that was built, which the report compares with. */
    val previousSource: SourceVersion? = null,
    /** In order of ID. Entries are never deleted. */
    val entries: List<IdEntry>,
) {
    private val byId get() = entries.associateBy { it.id }

    // Empty for the first version of the source, when there is nothing to compare with.
    val kept get() = changed(from = IdState.IN_USE, to = IdState.IN_USE)
    val new get() = changed(from = null, to = IdState.IN_USE)
    val back get() = changed(from = IdState.GONE, to = IdState.IN_USE)
    val gone get() = changed(from = IdState.IN_USE, to = IdState.GONE)

    /** Pairs of an old and a new ID that may be the same run or lift. */
    val uncertain get() = byId.let { ids -> entries.flatMap { new -> new.mayBe.map { ids.getValue(it) to new } } }

    private fun changed(from: IdState?, to: IdState) =
        if (previousSource == null) emptyList() else entries.filter { it.before == from && it.state == to }

    fun idOf(kind: String, source: String): String =
        entries.first { it.state == IdState.IN_USE && it.kind == kind && it.source == source }.id

    /**
     * `server/publish/id-list.ts` reads this exact layout, including in lists that were kept earlier. Change both
     * together, and keep the old layout readable.
     */
    fun encode(): String = Json.encodeToJsonElement(serializer(), this).jsonObject.map { (name, value) ->
        "\"$name\":" + if (name == "entries") value.jsonArray.joinToString(",\n", "[\n", "\n]") else value.toString()
    }.joinToString(",\n", "{\n", "\n}\n")

    companion object {
        const val FORMAT_VERSION = 1

        /** Returns null if there is no list. */
        fun read(file: Path): IdList? {
            if (!file.exists()) return null
            return try {
                val text = file.readBytes().decodeToString(throwOnInvalidSequence = true)
                // Checked first, because a later format may not fit the classes below.
                val version = Json.parseToJsonElement(text).jsonObject.getValue("formatVersion").jsonPrimitive.int
                if (version != FORMAT_VERSION) throw FaultException("$file has an unknown format version, $version. $GET_AGAIN")
                Json.decodeFromString<IdList>(text).also(::validate)
            } catch (error: IllegalArgumentException) { // Includes SerializationException.
                throw FaultException("$file is damaged. $GET_AGAIN", error)
            } catch (error: NoSuchElementException) {
                throw FaultException("$file is damaged. $GET_AGAIN", error)
            } catch (error: IOException) { // Includes CharacterCodingException.
                throw FaultException("$file can't be read. $GET_AGAIN", error)
            }
        }

        private fun validate(list: IdList) {
            val ids = list.entries.map { it.id }.toSet()
            require(ids.size == list.entries.size) { "Two entries share an ID" }
            val inUse = list.entries.filter { it.state == IdState.IN_USE }
            require(inUse.distinctBy { it.kind to it.source }.size == inUse.size) { "Two IDs are in use for the same line" }
            for (entry in list.entries) {
                require(Regex("(run|lift)-[0-9a-f]{12}").matches(entry.id)) { "An ID isn't a run's or a lift's" }
                require(entry.line.size >= 2) { "${entry.id} has no line" }
                require((entry.state == IdState.REPLACED) == (entry.replacedBy != null)) { "${entry.id} has the wrong state" }
                require(ids.containsAll(entry.mayBe + listOfNotNull(entry.replacedBy))) { "${entry.id} names an unknown ID" }
            }
        }
    }
}

/** The dates the server gave for the two files, or else the times they were downloaded. */
@Serializable
internal data class SourceVersion(val runs: String, val lifts: String)

internal fun DownloadRecord.version(): SourceVersion {
    fun date(name: String) = files.getValue(name).let { it.serverDate ?: it.downloaded }
    return SourceVersion(date(RUNS_FILE), date(LIFTS_FILE))
}

@Serializable
internal enum class IdState {
    @SerialName("in use") IN_USE,
    @SerialName("gone") GONE,

    /** Retired by a `sameAs` setting, and never matched or used again. */
    @SerialName("replaced") REPLACED,
}

/** What is known about the run or lift with an ID, from the last build that had it. */
@Serializable
internal data class IdEntry(
    /** Starts with `run-` or `lift-`. */
    val id: String,
    val state: IdState,
    /** The state in the last build from the list's `previousSource`, or null if it wasn't in the list. */
    val before: IdState? = null,
    /** OpenSkiData's ID, with the part number for a lift in several parts. */
    val source: String,
    val name: String? = null,
    /** The IDs of its OpenStreetMap ways, in order. */
    val ways: List<Long>,
    /** Its line in the direction of travel, before the job joined it to others. */
    val line: List<Point>,
    /** Old IDs that this may be the same as, until someone settles it. */
    val mayBe: List<String> = emptyList(),
    val replacedBy: String? = null,
) {
    val kind get() = id.substringBefore('-')
}
