package skimapper.job

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.zip.GZIPInputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.time.toKotlinDuration

internal const val RUNS_FILE = "runs.geojson"
internal const val LIFTS_FILE = "lifts.geojson"

/** What the job remembers about its downloads. Times are ISO 8601, in UTC. */
@Serializable
internal data class DownloadRecord(val lastAttempt: String, val files: Map<String, DownloadedFile> = emptyMap())

/** [serverDate] is the date the server gave for the file, if it gave one. */
@Serializable
internal data class DownloadedFile(val downloaded: String, val serverDate: String?)

/** OpenSkiData's files, which may be downloaded once a day. Downloading both can't take longer than [timeLimit]. */
internal class Downloads(
    val folder: Path,
    private val server: URI,
    private val clock: Clock,
    private val timeLimit: Duration = Duration.ofMinutes(30),
    private val print: (String) -> Unit,
) {
    private val recordFile = folder.resolve("downloads.json")

    fun record(): DownloadRecord? = try {
        if (recordFile.exists()) {
            Json.decodeFromString<DownloadRecord>(recordFile.readText()).also { Instant.parse(it.lastAttempt) }
        } else {
            null
        }
    } catch (error: SerializationException) {
        throw damaged(error)
    } catch (error: DateTimeParseException) {
        throw damaged(error)
    }

    private fun damaged(error: Exception) =
        JobException("$recordFile is damaged, so the time of the last download isn't known", error)

    /** Checks that both files are there, and returns the record of their download. */
    fun existing(): DownloadRecord {
        val record = record()
        val missing = listOf(RUNS_FILE, LIFTS_FILE).any { !folder.resolve(it).exists() || record?.files?.get(it) == null }
        if (record == null || missing) {
            throw JobException(
                "There are no downloaded files in $folder. Download them with:\n" +
                    "  ./gradlew :resortJob:run --args=\"download\"",
            )
        }
        return record
    }

    /** With [ifNeeded], files that are less than 24 hours old are used again, and not an error. */
    fun download(ifNeeded: Boolean = false) {
        folder.createDirectories()
        FileChannel.open(folder.resolve("lock"), CREATE, WRITE).use { channel ->
            // Closing the channel releases the lock.
            channel.tryLock() ?: throw JobException("Another download into $folder is running")
            downloadLocked(ifNeeded)
        }
    }

    private fun downloadLocked(ifNeeded: Boolean) {
        val previous = record()
        val now = clock.instant().truncatedTo(ChronoUnit.SECONDS)
        if (previous != null) {
            val next = Instant.parse(previous.lastAttempt) + Duration.ofHours(24)
            val isComplete = listOf(RUNS_FILE, LIFTS_FILE).all { name ->
                previous.files[name]?.downloaded == previous.lastAttempt && folder.resolve(name).exists()
            }
            if (ifNeeded && now < next && isComplete) {
                print("Using the files that were downloaded at ${previous.lastAttempt}")
                return
            }
            if (now < next) {
                val files = previous.files.map { (name, file) -> "$name was downloaded at ${file.downloaded}." }
                throw JobException(
                    (listOf("The last download was tried at ${previous.lastAttempt}.") +
                        files.ifEmpty { listOf("It didn't finish, and there are no earlier files.") } +
                        "OpenSkiData allows one a day, so try again after $next.").joinToString("\n"),
                )
            }
        }
        // Written first, so that an interrupted attempt counts too.
        write(DownloadRecord(now.toString(), previous?.files.orEmpty()))

        val names = listOf(RUNS_FILE, LIFTS_FILE)
        try {
            val dates = fetchAll(names)
            for (name in names) Files.move(part(name), folder.resolve(name), ATOMIC_MOVE, REPLACE_EXISTING)
            write(DownloadRecord(now.toString(), dates.mapValues { DownloadedFile(now.toString(), it.value) }))
        } catch (error: IOException) {
            val kept = if (previous?.files.isNullOrEmpty()) "" else " The earlier files are still there and can be used."
            throw JobException(
                "The download failed: ${error.message ?: error::class.simpleName}.$kept " +
                    "Try again after ${now + Duration.ofHours(24)}.",
                error,
            )
        } finally {
            names.forEach { part(it).deleteIfExists() }
        }
        print("Downloaded into $folder")
    }

    /** Returns the date the server gives for each file. */
    private fun fetchAll(names: List<String>): Map<String, String?> = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()
        .use { client ->
            // The HTTP client's own timeout stops once the headers arrive, so it can't catch a transfer that stalls later.
            Executors.newVirtualThreadPerTaskExecutor().use { executor ->
                val transfer = executor.submit(Callable { names.associateWith { fetch(client, it) } })
                try {
                    transfer.get(timeLimit.toMillis(), TimeUnit.MILLISECONDS)
                } catch (error: TimeoutException) {
                    transfer.cancel(true)
                    throw IOException("it took longer than ${timeLimit.toKotlinDuration()}", error)
                } catch (error: ExecutionException) {
                    throw error.cause ?: error
                }
            }
        }

    /** Returns the date the server gives for the file. */
    private fun fetch(client: HttpClient, name: String): String? {
        print("Downloading $name")
        // The server keeps the files compressed. A gzip file has a checksum at its end, so a cut-off one can't pass.
        val request = HttpRequest.newBuilder(server.resolve(name)).header("Accept-Encoding", "gzip").build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        response.body().use { body ->
            if (response.statusCode() != 200) throw IOException("the server answered ${response.statusCode()} for $name")
            val stream = when (val encoding = response.headers().firstValue("Content-Encoding").orElse("identity")) {
                "gzip" -> GZIPInputStream(body, 1 shl 16)
                "identity" -> body
                else -> throw IOException("the server sent $name in an unknown encoding, $encoding")
            }
            Files.copy(stream, part(name), REPLACE_EXISTING)
        }
        return response.headers().firstValue("Last-Modified").orElse(null)
    }

    private fun part(name: String) = folder.resolve("$name.part")

    private fun write(record: DownloadRecord) {
        val file = folder.resolve("downloads.json.part")
        file.writeText(Json.encodeToString(record))
        Files.move(file, recordFile, ATOMIC_MOVE, REPLACE_EXISTING)
    }
}
