package skimapper.job

import skimapper.core.Lift
import skimapper.core.ResortFile
import skimapper.core.ResortFormatException
import skimapper.core.RouteEnds
import skimapper.core.Run
import skimapper.core.WalkingLink
import skimapper.core.sha256
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

internal const val RESORT_FILE = "resort.json"
internal const val REPORT_FILE = "report.txt"

/** How far the wrong way round a line's heights must be before it is reversed, in metres. */
private const val DIRECTION_LIMIT = 2.0

private const val LICENCE = "This file is published under the Open Database License (ODbL) 1.0: " +
    "https://opendatacommons.org/licenses/odbl/1-0/"
private const val CREDIT = "Runs and lifts: OpenSkiData, from OpenSkiMap.org. " +
    "Data © OpenStreetMap contributors, under the ODbL, Skimap.org, Who's On First and © Mapterhorn. Base map: Protomaps."

/** The lines whose direction someone may want to look at. */
internal class Directions {
    val reversed = mutableListOf<String>()
    val unclear = mutableListOf<String>()
    val unknown = mutableListOf<String>()
}

/** Turns the downloaded files into resort files. */
internal class Builder(private val data: Path, private val downloads: Downloads, private val print: (String) -> Unit) {
    /** Builds one resort, or all of them if [id] is null. */
    fun build(id: String?) {
        val known = resortIds(data)
        if (known.isEmpty()) throw JobException("There are no resorts in $data")
        if (id != null && id !in known) {
            throw JobException("There is no resort called $id. The ones with settings are: ${known.joinToString()}")
        }
        val record = downloads.existing()
        val failed = mutableListOf<String>()
        val settings = (if (id == null) known else listOf(id)).mapNotNull { resort ->
            tryResort(resort, failed) { readSettings(data, resort) }
        }
        val selections = select(downloads.folder, settings.map { it.area }, print)
        for ((resort, selection) in settings.zip(selections)) {
            tryResort(resort.id, failed) { build(resort, selection, record) }
        }
        if (failed.isNotEmpty()) throw JobException("Not built: ${failed.sorted().joinToString()}")
    }

    /** A problem with one resort doesn't stop the others. */
    private fun <T> tryResort(id: String, failed: MutableList<String>, action: () -> T): T? = try {
        action()
    } catch (error: JobException) {
        print("$id failed. ${error.message}")
        failed += id
        null
    }

    private fun build(settings: Settings, selection: Selection, record: DownloadRecord) {
        val id = settings.id
        if (selection.runs.isEmpty()) throw JobException("There are no runs in its area")
        if (selection.lifts.isEmpty()) throw JobException("There are no lifts in its area")

        print("$id: joining ${selection.lifts.size} lifts and ${selection.runs.size} runs")
        val directions = Directions()
        val tracks = (selection.runs.map { track("run", it, directions) } +
            selection.lifts.map { track("lift", it, directions) }).sortedBy { it.id }
        val joiner = Joiner(tracks)
        settings.links.forEach(joiner::link)
        val route = RouteEnds(joiner.attach(settings.route.start).point, joiner.attach(settings.route.end).point)
        val joined = joiner.finish()

        val folder = data.resolve(id)
        val resortPart = folder.resolve("$RESORT_FILE.part")
        val reportPart = folder.resolve("$REPORT_FILE.part")
        try {
            resortPart.writeBytes(resortFile(settings, joined, route).encode())
            print("$id: checking")
            val resort = ResortFile.decode(resortPart.readBytes())
            val result = check(resort, settings, joined.links)
            val report = report(resort, settings, selection, directions, joined, result, record)
            if (result.problems.isNotEmpty()) {
                print(report)
                throw JobException((listOf("These checks failed:") + result.problems).joinToString("\n  "))
            }
            reportPart.writeText(report)
            Files.move(resortPart, folder.resolve(RESORT_FILE), ATOMIC_MOVE, REPLACE_EXISTING)
            Files.move(reportPart, folder.resolve(REPORT_FILE), ATOMIC_MOVE, REPLACE_EXISTING)
            result.slowestSample?.let { print("$id: the slowest sample route took ${it.inWholeMilliseconds} ms") }
            print("$id: built")
        } catch (error: ResortFormatException) {
            throw JobException("The core can't read the file: ${error.message}: ${error.cause?.message}", error)
        } catch (error: IOException) {
            throw JobException("Its files can't be written: ${error.message}", error)
        } finally {
            resortPart.deleteIfExists()
            reportPart.deleteIfExists()
        }
    }

    /** Gives a line our own ID and turns it to face the direction of travel. */
    private fun track(kind: String, source: SourceLine, directions: Directions): Track {
        val id = ourId(kind, source.id)
        val start = source.line.first().elevation
        val end = source.line.last().elevation
        val wrongBy = if (start == null || end == null) null else if (kind == "run") end - start else start - end
        val list = when {
            wrongBy == null -> directions.unknown
            wrongBy > DIRECTION_LIMIT -> directions.reversed
            wrongBy > 0 -> directions.unclear
            else -> null
        }
        list?.add(describe(id, source.name, source.line.first().point))
        val line = if (list === directions.reversed) source.line.reversed() else source.line
        return Track(id, source.name, source.difficulty, line)
    }

    private fun resortFile(settings: Settings, joined: Joined, route: RouteEnds): ResortFile {
        fun Track.points() = line.map { it.point }
        return ResortFile(
            formatVersion = ResortFile.FORMAT_VERSION,
            name = settings.name,
            licence = LICENCE,
            credit = CREDIT,
            route = route,
            runs = joined.tracks.mapNotNull { track ->
                track.difficulty?.let { Run(track.id, track.name, it, track.points()) }
            },
            lifts = joined.tracks.filter { it.isLift }.map { Lift(it.id, it.name, it.points()) },
            walkingLinks = joined.links.map { link ->
                val line = listOf(link.from.point, link.to.point).sortedWith(compareBy({ it.longitude }, { it.latitude }))
                WalkingLink(ourId("walk", line.joinToString { "${it.longitude} ${it.latitude}" }), line)
            }.sortedBy { it.id },
            country = settings.country,
        )
    }
}

/** A short code worked out from [source]. The core refuses a file where two items share an ID. */
internal fun ourId(kind: String, source: String): String = "$kind-${sha256(source.encodeToByteArray()).take(12)}"
