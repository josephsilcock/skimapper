package skimapper.core

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import kotlin.random.Random

expect fun environmentVariable(name: String): String?

/** The trial package, read from the repository. */
internal val realPackage: PackageSource = object : PackageSource {
    override fun read(path: String): ByteArray = readFile(Path(realPackageLocation, path))
}

internal val realPackageLocation: Path
    get() = Path(checkNotNull(environmentVariable("RESORT_PACKAGE")) { "RESORT_PACKAGE isn't set" })

internal val trialBaseMapArea = MapArea(west = 7.190, south = 46.064, east = 7.282, north = 46.122)

internal val realResort: ResortFile get() = ResortFile.decode(realPackage.read(RESORT_PATH))

/** A tiny made-up package. [failOn] makes reading that file fail, as if the app had been closed at that point. */
internal class FakePackage(
    var version: String = "1",
    val files: MutableMap<String, ByteArray> = mutableMapOf(
        "a.txt" to "first".encodeToByteArray(),
        "folder/b.txt" to "second".encodeToByteArray(),
    ),
    var failOn: String? = null,
    var area: MapArea? = null,
) : PackageSource {
    val copied = mutableListOf<String>()

    override fun read(path: String): ByteArray {
        if (path == PackageManifest.PATH) {
            return PackageManifest(version, files.mapValues { sha256(it.value) }, area).encode()
        }
        check(path != failOn) { "Interrupted at $path" }
        copied += path
        return files.getValue(path)
    }
}

internal fun temporaryDirectory(): Path =
    Path(SystemTemporaryDirectory, "skimapper-test-${Random.nextLong().toULong()}").also(SystemFileSystem::createDirectories)

internal fun readFile(path: Path): ByteArray = SystemFileSystem.source(path).buffered().use { it.readByteArray() }

internal fun writeFile(path: Path, text: String) = SystemFileSystem.sink(path).buffered().use { it.writeString(text) }

/** Lays out points on a grid of about 100 metres, so that made-up resorts are easy to read. */
internal fun at(east: Int, north: Int) = Point(7.0 + east * 0.0013, 46.0 + north * 0.0009)

internal fun run(id: String, vararg line: Point, name: String? = id, difficulty: Difficulty = Difficulty.EASY) =
    Run(id, name, difficulty, line.toList())

internal fun lift(id: String, vararg line: Point) = Lift(id, id, line.toList())

internal fun walk(id: String, vararg line: Point) = WalkingLink(id, line.toList())

internal fun resort(
    start: Point,
    end: Point,
    runs: List<Run> = emptyList(),
    lifts: List<Lift> = emptyList(),
    links: List<WalkingLink> = emptyList(),
) = ResortFile(ResortFile.FORMAT_VERSION, "Test", "ODbL", "Credit", RouteEnds(start, end), runs, lifts, links)

internal fun ResortFile.findRoute(): List<RouteStep>? = RouteFinder(this).find(route)

/** The point this many metres east and north of a place in the middle of Verbier's base map. */
internal fun metres(east: Int, north: Int): Point {
    val metresPerDegree = metresBetween(Point(0.0, 46.09), Point(0.0, 47.09))
    val metresPerDegreeEast = metresBetween(Point(7.23, 46.09), Point(8.23, 46.09))
    return Point(7.23 + east / metresPerDegreeEast, 46.09 + north / metresPerDegree)
}

internal fun searchState(resort: ResortFile, limits: LimitStore = LimitStore(temporaryDirectory())): SearchState {
    val area = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })
    return SearchState(resort, area, limits)
}

/** Every row of the full list in search. */
internal fun ResortScreen.Ready.listedRows(): List<ListRow> = search.opened().everything.flatMap { it.items }.map { it.row }

/** For tests that don't start from the user's location. */
internal val unknownLocation = LocationState(resort(at(0, 0), at(0, 1)), trialBaseMapArea)

internal fun SearchState.withLimit(words: String, location: LocationState = unknownLocation): SearchState =
    limited(route.limitChoices.single { it.words == words }, location)

internal fun SearchState.chooseItem(name: String): SearchState = opened().choose(name)

internal fun SearchState.chooseStart(name: String): SearchState = openedForStart().choose(name)

internal fun SearchState.chooseEnd(name: String, location: LocationState = unknownLocation): SearchState =
    openedForEnd().choose(name, location)

internal fun SearchState.chooseMyLocation(location: LocationState): SearchState =
    openedForStart().run { chosen(results.single(), location) }

/** Types [title] without "Top of" or "Bottom of", which aren't part of any name, and chooses the result called that. */
private fun SearchState.choose(title: String, location: LocationState = unknownLocation): SearchState =
    typed(title.removePrefix("Top of ").removePrefix("Bottom of "))
        .run { chosen(results.first { it.row.title == title }, location) }

internal suspend fun SearchState.withRouteFound(): SearchState = answered(checkNotNull(route.request).find())
