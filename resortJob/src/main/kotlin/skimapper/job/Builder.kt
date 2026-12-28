package skimapper.job

import skimapper.core.Freeride
import skimapper.core.FreerideRun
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
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

internal const val RESORT_FILE = "resort.json"
internal const val REPORT_FILE = "report.txt"

/** What to do if a resort's files are missing or damaged. */
internal const val GET_AGAIN = "Get the published files again with \"npm run get-data\" in server/"

/** How far the wrong way round a line's heights must be before it is reversed, in metres. */
private const val DIRECTION_LIMIT = 2.0

internal const val LICENCE = "This file is published under the Open Database License (ODbL) 1.0: " +
    "https://opendatacommons.org/licenses/odbl/1-0/"
internal const val CREDIT = "Runs and lifts: OpenSkiData, from OpenSkiMap.org. " +
    "Data © OpenStreetMap contributors, under the ODbL, Skimap.org, Who's On First and © Mapterhorn. Base map: Protomaps."

/** The lines whose direction someone may want to look at. */
internal class Directions {
    val reversed = mutableListOf<String>()
    val unclear = mutableListOf<String>()
    val unknown = mutableListOf<String>()
}

/** Turns the downloaded files into resort files. */
internal class Builder(private val data: Path, private val downloads: Downloads, private val print: (String) -> Unit) {
    /** Builds the resorts with these [ids], or all of them if there are none, and returns what happened to each. */
    fun build(ids: List<String>): Map<String, Outcome> {
        val chosen = if (ids.isEmpty()) chosenResorts(data, null) else ids.distinct().flatMap { chosenResorts(data, it) }
        val record = downloads.existing()
        val failed = mutableMapOf<String, Failure>()
        val made = mutableMapOf<String, Outcome>()
        val settings = chosen.mapNotNull { resort ->
            tryResort(resort, failed, print) { readSettings(data, resort) }
        }
        val selections = select(downloads.folder, settings.map { it.area }, print)
        for ((resort, selection) in settings.zip(selections)) {
            tryResort(resort.id, failed, print) {
                build(resort, selection, record) { made[resort.id] = it }
            }
        }
        return chosen.associateWith { id ->
            val outcome = made[id] ?: Outcome(failure = null, findings = emptyList(), report = null)
            outcome.copy(failure = failed[id])
        }
    }

    /** Calls [onMade] once there is a new resort to compare with the last build, even if it then fails its checks. */
    private fun build(settings: Settings, selection: Selection, record: DownloadRecord, onMade: (Outcome) -> Unit) {
        val id = settings.id
        if (selection.runs.isEmpty()) throw JobException("There are no runs in its area")
        if (selection.lifts.isEmpty()) throw JobException("There are no lifts in its area")

        val folder = data.resolve(id)
        val before = lastBuild(folder.resolve(RESORT_FILE))
        val ids = ids(settings, selection, record, folder, before)

        print("$id: joining ${selection.lifts.size} lifts, ${selection.runs.size} runs and ${selection.freerideRuns.size} freeride runs")
        val directions = Directions()
        val tracks = (withOwnNames(selection.runs).map { track("run", it, ids, directions) } +
            selection.lifts.map { track("lift", it, ids, directions) }).sortedBy { it.id }
        val joiner = Joiner(tracks)
        settings.links.forEach(joiner::link)
        val route = RouteEnds(joiner.attach(settings.route.start).point, joiner.attach(settings.route.end).point)
        val joined = joiner.finish()
        // After everything else, so that freeride runs can't change the ordinary resort.
        val freeride = if (selection.freerideRuns.isEmpty()) null else {
            val named = withOwnNames(selection.runs + selection.freerideRuns).drop(selection.runs.size)
            Joiner(named.map { track("run", it.copy(difficulty = null), ids, directions) }.sortedBy { it.id }, joined).finish()
        }

        val idsPart = folder.resolve("$IDS_FILE.part")
        val resortPart = folder.resolve("$RESORT_FILE.part")
        val reportPart = folder.resolve("$REPORT_FILE.part")
        try {
            resortPart.writeBytes(resortFile(settings, joined, freeride, route).encode())
            print("$id: checking")
            val resort = ResortFile.decode(resortPart.readBytes())
            val result = check(resort, settings, joined.links)
            val report = report(resort, settings, selection, directions, joined, result, record, ids)
            onMade(Outcome(failure = null, before?.let { suspiciousChanges(it, resort) }.orEmpty(), report))
            if (result.problems.isNotEmpty()) {
                print(report)
                throw JobException((listOf("These checks failed:") + result.problems).joinToString("\n  "))
            }
            idsPart.writeText(ids.encode())
            reportPart.writeText(report)
            // Before the resort file, so that every ID in the resort file is in the list even if the job is stopped here.
            Files.move(idsPart, folder.resolve(IDS_FILE), ATOMIC_MOVE, REPLACE_EXISTING)
            Files.move(resortPart, folder.resolve(RESORT_FILE), ATOMIC_MOVE, REPLACE_EXISTING)
            Files.move(reportPart, folder.resolve(REPORT_FILE), ATOMIC_MOVE, REPLACE_EXISTING)
            result.slowestSample?.let { print("$id: the slowest sample route took ${it.inWholeMilliseconds} ms") }
            print("$id: ${ids.new.size} new, ${ids.gone.size} gone and ${ids.uncertain.size} uncertain")
            print("$id: built")
        } catch (error: ResortFormatException) {
            throw JobException("The core can't read the file: ${error.message}: ${error.cause?.message}", error)
        } catch (error: IOException) {
            throw FaultException("Its files can't be written: ${error.message}", error)
        } finally {
            idsPart.deleteIfExists()
            resortPart.deleteIfExists()
            reportPart.deleteIfExists()
        }
    }

    /** Finds the ID of each run and lift, using the list from the last build. */
    private fun ids(
        settings: Settings, selection: Selection, record: DownloadRecord, folder: Path, before: ResortFile?,
    ): IdList {
        val saved = IdList.read(folder.resolve(IDS_FILE))
        val inFile = before?.let { resort ->
            resort.runs.map { it.id } + resort.lifts.map { it.id } + resort.freeride?.runs.orEmpty().map { it.id }
        }.orEmpty().toSet()
        fun check(list: IdList, problem: String) {
            val missing = inFile - list.entries.map { it.id }.toSet()
            if (missing.isNotEmpty()) {
                throw FaultException("$problem: ${missing.sorted().joinToString()}. $GET_AGAIN")
            }
        }

        val found = selection.runs.map { found("run", it) } + selection.lifts.map { found("lift", it) } +
            selection.freerideRuns.map { found("run", it, isFreeride = true) }
        if (saved == null) {
            check(updateIds(null, found, record.version(), emptyList()), "There is no $IDS_FILE, and these IDs would change")
        } else {
            check(saved, "$RESORT_FILE has IDs that aren't in $IDS_FILE")
        }
        return updateIds(saved, found, record.version(), settings.sameAs)
    }

    /** Returns the resort file from the last build, or null if there isn't one. */
    private fun lastBuild(file: Path): ResortFile? {
        if (!file.exists()) return null
        return try {
            ResortFile.decode(file.readBytes())
        } catch (error: ResortFormatException) {
            throw FaultException("$file is damaged, so its IDs can't be checked. $GET_AGAIN", error)
        } catch (error: IOException) {
            throw FaultException("$file can't be read, so its IDs can't be checked", error)
        }
    }

    private fun found(kind: String, source: SourceLine, isFreeride: Boolean = false) = FoundLine(
        kind, source.id, source.name, source.ways, inDirectionOfTravel(source, wrongBy(kind, source)).map { it.point }, isFreeride,
    )

    /** How far the wrong way round a line's heights are, in metres, or null if they aren't known. */
    private fun wrongBy(kind: String, source: SourceLine): Double? {
        val start = source.line.first().elevation
        val end = source.line.last().elevation
        return if (start == null || end == null) null else if (kind == "run") end - start else start - end
    }

    private fun inDirectionOfTravel(source: SourceLine, wrongBy: Double?) =
        if (wrongBy != null && wrongBy > DIRECTION_LIMIT) source.line.reversed() else source.line

    /** Gives a line our own ID and turns it to face the direction of travel. */
    private fun track(kind: String, source: SourceLine, ids: IdList, directions: Directions): Track {
        val id = ids.idOf(kind, source.id)
        val wrongBy = wrongBy(kind, source)
        val list = when {
            wrongBy == null -> directions.unknown
            wrongBy > DIRECTION_LIMIT -> directions.reversed
            wrongBy > 0 -> directions.unclear
            else -> null
        }
        list?.add(describe(id, source.name, source.line.first().point))
        return Track(id, source.name, kind == "lift", source.difficulty, inDirectionOfTravel(source, wrongBy))
    }

    private fun resortFile(settings: Settings, joined: Joined, freeride: Joined?, route: RouteEnds): ResortFile {
        fun Track.points() = line.map { it.point }
        fun walkingLinks(links: List<Link>) = links.map { link ->
            val line = listOf(link.from.point, link.to.point).sortedWith(compareBy({ it.longitude }, { it.latitude }))
            WalkingLink(ourId("walk", line.joinToString { "${it.longitude} ${it.latitude}" }), line)
        }.sortedBy { it.id }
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
            walkingLinks = walkingLinks(joined.links),
            country = settings.country,
            freeride = freeride?.let {
                Freeride(it.tracks.map { track -> FreerideRun(track.id, track.name, track.points()) }, walkingLinks(it.links))
            },
        )
    }
}

/** A short code worked out from [source]. The core refuses a file where two items share an ID. */
internal fun ourId(kind: String, source: String): String = "$kind-${sha256(source.encodeToByteArray()).take(12)}"
