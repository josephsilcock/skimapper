package skimapper.job

import kotlinx.serialization.json.Json
import skimapper.core.Difficulty
import skimapper.core.Lift
import skimapper.core.PackageManifest
import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.RouteEnds
import skimapper.core.Run
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readBytes
import kotlin.io.path.walk
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/** The trial's base map covers this area with the margin added. */
internal val trialArea = Area(south = 46.079, west = 7.21, north = 46.107, east = 7.262)

internal val Workspace.trialBaseMap: ByteArray get() = shared.resolve("basemap.pmtiles").readBytes()

/** Adds a resort with one lift, and a run from its top to its bottom, to the workspace. */
internal fun Workspace.resortInTrialArea(
    id: String = "test",
    runName: String? = "Run",
    liftName: String? = "Lift",
    area: Area = trialArea,
) {
    val bottom = Point(7.23, 46.09)
    val top = Point(7.24, 46.1)
    val middle = Point(7.24, 46.09)
    val route = RouteEnds(bottom, middle)
    val folder = data.resolve(id).createDirectories()
    folder.resolve("settings.json").writeText(Json.encodeToString(Settings(id, "Test resort", "CH", area, route)))
    val resort = ResortFile(
        ResortFile.FORMAT_VERSION, "Test resort", LICENCE, CREDIT, route,
        runs = listOf(Run("run-1", runName, Difficulty.EASY, listOf(top, middle, bottom))),
        lifts = listOf(Lift("lift-1", liftName, listOf(bottom, top))),
        walkingLinks = emptyList(),
        country = "CH",
    )
    folder.resolve(RESORT_FILE).writeBytes(resort.encode())
}

internal fun Workspace.baseMap(id: String = "test", bytes: ByteArray = trialBaseMap) =
    data.resolve(".base-maps").createDirectories().resolve("$id.pmtiles").writeBytes(bytes)

internal fun Workspace.packaged(id: String = "test"): Path = data.resolve(".packages").resolve(id)

internal fun Workspace.manifest(id: String = "test") =
    PackageManifest.decode(packaged(id).resolve(PackageManifest.PATH).readBytes())

/** A copy of the file with some bytes of its header replaced. */
internal fun ByteArray.with(position: Int, vararg bytes: Int): ByteArray =
    copyOf().also { copy -> bytes.forEachIndexed { index, byte -> copy[position + index] = byte.toByte() } }

internal fun ByteArray.withLong(position: Int, value: Long): ByteArray =
    copyOf().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putLong(position, value) }

/** Every file in a folder, with its contents. */
internal fun contents(folder: Path): Map<String, List<Byte>> =
    folder.walk().associate { folder.relativize(it).toString() to it.readBytes().asList() }
