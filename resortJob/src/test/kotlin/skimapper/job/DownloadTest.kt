package skimapper.job

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.zip.GZIPOutputStream
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DownloadTest {
    private val workspace = Workspace()
    private val requests = mutableListOf<String>()
    private var answer: (HttpExchange) -> Unit = { it.sendGzip("first ${it.requestURI.path}") }
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            requests += exchange.requestURI.path
            exchange.use(answer)
        }
        start()
    }

    init {
        workspace.server = URI("http://localhost:${server.address.port}/geojson/")
    }

    @AfterTest
    fun stop() = server.stop(0)

    private fun gzip(text: String) =
        ByteArrayOutputStream().also { bytes -> GZIPOutputStream(bytes).use { it.write(text.encodeToByteArray()) } }.toByteArray()

    private fun HttpExchange.sendGzip(text: String, cutOff: Int = 0) {
        responseHeaders.add("Content-Encoding", "gzip")
        responseHeaders.add("Last-Modified", "Thu, 24 Dec 2026 06:15:08 GMT")
        val body = gzip(text)
        // No length, so only the compressed data itself can show that it was cut off.
        sendResponseHeaders(200, 0)
        responseBody.write(body, 0, body.size - cutOff)
    }

    private fun file(name: String) = workspace.source.resolve(name).readText()

    private fun waitADay() {
        workspace.clock.now += Duration.ofHours(24)
    }

    @Test
    fun downloadsBothFilesAndRecordsTheirDates() {
        assertEquals(0, workspace.run("download"))

        assertEquals("first /geojson/runs.geojson", file(RUNS_FILE))
        assertEquals("first /geojson/lifts.geojson", file(LIFTS_FILE))
        val record = Downloads(workspace.source, workspace.server, workspace.clock) {}.existing()
        assertEquals(
            DownloadedFile("2026-12-24T08:00:00Z", "Thu, 24 Dec 2026 06:15:08 GMT"),
            record.files[RUNS_FILE],
        )
    }

    @Test
    fun makesNoRequestWithin24Hours() {
        workspace.run("download")
        requests.clear()
        workspace.clock.now += Duration.ofHours(24) - Duration.ofSeconds(1)

        assertEquals(1, workspace.run("download"))
        assertEquals(emptyList(), requests)
        val output = workspace.output.joinToString("\n")
        assertContains(output, "$RUNS_FILE was downloaded at 2026-12-24T08:00:00Z")
        assertContains(output, "try again after 2026-12-25T08:00:00Z")

        workspace.clock.now += Duration.ofSeconds(1)
        assertEquals(0, workspace.run("download"))
        assertEquals(2, requests.size)
    }

    @Test
    fun anInterruptedDownloadLeavesTheOldFilesInPlace() {
        workspace.run("download")
        waitADay()
        // The first file arrives in full, and the second is cut off.
        answer = { it.sendGzip("second", cutOff = if ("lifts" in it.requestURI.path) 6 else 0) }

        assertEquals(1, workspace.run("download"))
        assertContains(workspace.output.last(), "The earlier files are still there")
        assertEquals("first /geojson/runs.geojson", file(RUNS_FILE))
        assertEquals("first /geojson/lifts.geojson", file(LIFTS_FILE))
        assertEquals(
            setOf(RUNS_FILE, LIFTS_FILE, "downloads.json", "lock"),
            workspace.source.listDirectoryEntries().map { it.name }.toSet(),
        )

        requests.clear()
        assertEquals(1, workspace.run("download"))
        assertEquals(emptyList(), requests, "A failed attempt counts")
        assertContains(workspace.output.last(), "$RUNS_FILE was downloaded at 2026-12-24T08:00:00Z")
    }

    @Test
    fun aDownloadThatStallsFailsAndLeavesTheOldFilesInPlace() {
        workspace.run("download")
        waitADay()
        val testIsOver = CountDownLatch(1)
        answer = {
            it.sendGzip("second", cutOff = 6)
            it.responseBody.flush()
            testIsOver.await()
        }

        val error = try {
            assertFailsWith<JobException> {
                Downloads(workspace.source, workspace.server, workspace.clock, Duration.ofSeconds(1)) {}.download()
            }
        } finally {
            testIsOver.countDown()
        }
        assertEquals(
            "The download failed: it took longer than 1s. The earlier files are still there and can be used. " +
                "Try again after 2026-12-26T08:00:00Z.",
            error.message,
        )
        assertEquals("first /geojson/runs.geojson", file(RUNS_FILE))
        assertEquals("first /geojson/lifts.geojson", file(LIFTS_FILE))
        assertFalse(workspace.source.resolve("$RUNS_FILE.part").exists())
    }

    @Test
    fun aRefusalOrNoConnectionCountsAsAnAttempt() {
        answer = { it.sendResponseHeaders(503, -1) }
        assertEquals(1, workspace.run("download"))
        assertContains(workspace.output.last(), "503")
        assertFalse(workspace.source.resolve(RUNS_FILE).exists())

        waitADay()
        server.stop(0)
        assertEquals(1, workspace.run("download"))
        assertContains(workspace.output.last(), "The download failed")
        assertEquals(1, workspace.run("download"))
        assertContains(workspace.output.last(), "try again after")
    }

    @Test
    fun usesFilesLessThan24HoursOldAgainIfAskedTo() {
        assertEquals(0, workspace.run("download", "--if-needed"))
        assertEquals(2, requests.size)
        requests.clear()
        workspace.clock.now += Duration.ofHours(24) - Duration.ofSeconds(1)
        assertEquals(0, workspace.run("download", "--if-needed"))
        assertEquals(listOf("Using the files that were downloaded at 2026-12-24T08:00:00Z"), workspace.output)
        assertEquals(emptyList(), requests)

        workspace.clock.now += Duration.ofSeconds(1)
        assertEquals(0, workspace.run("download", "--if-needed"))
        assertEquals(2, requests.size)
    }

    @Test
    fun doesNotUseOlderFilesAfterAFailureEvenIfAskedTo() {
        workspace.run("download")
        waitADay()
        answer = { it.sendResponseHeaders(503, -1) }
        assertEquals(1, workspace.run("download", "--if-needed"))
        assertContains(workspace.output.last(), "Try again after 2026-12-26T08:00:00Z")
        requests.clear()
        assertEquals(1, workspace.run("download", "--if-needed"))
        assertEquals(emptyList(), requests)
        assertContains(workspace.output.last(), "try again after 2026-12-26T08:00:00Z")
    }

    @Test
    fun stopsIfTheTimeOfTheLastDownloadCannotBeRead() {
        workspace.settings("test", At(0, 0), At(0, 1000))
        workspace.sources(emptyList(), emptyList())
        val record = workspace.source.resolve("downloads.json")
        val text = Json.encodeToString(Json.decodeFromString<DownloadRecord>(record.readText()).copy(lastAttempt = "yesterday"))
        record.writeText(text)
        for (command in listOf(listOf("download"), listOf("download", "--if-needed"), listOf("build"))) {
            assertEquals(1, workspace.run(*command.toTypedArray()))
            assertEquals(listOf("$record is damaged, so the time of the last download isn't known"), workspace.output)
            assertEquals(text, record.readText())
        }
        assertEquals(emptyList(), requests)
    }

    @Test
    fun canKeepTheFilesSomewhereElse() {
        val folder = workspace.data.resolve("shared")
        assertEquals(0, workspace.run("download", "--source", folder.toString()))
        assertEquals("first /geojson/runs.geojson", folder.resolve(RUNS_FILE).readText())
    }
}
