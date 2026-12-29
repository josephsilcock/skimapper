package skimapper.job

import skimapper.core.MapArea
import skimapper.core.PEAKS_PATH
import skimapper.core.PackageManifest
import skimapper.core.PackageSource
import skimapper.core.PackageStore
import skimapper.core.ResortFile
import skimapper.core.ResortFormatException
import skimapper.core.RouteFinder
import skimapper.core.STYLE_PATH
import skimapper.core.sha256
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.Locale
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeBytes

private const val BASE_MAP_FILE = "basemap.pmtiles"
private val LICENCE_FILES = listOf("fonts/OFL.txt", "sprites/LICENSE-maki.txt")

/** How to get the package that [Packager.makeForApps] needs. */
internal const val GET_PACKAGE = "Run \"npm ci\" and then \"npm run get-package\" in server/"
private const val GET_NEWER_PACKAGE = "$GET_PACKAGE, in case a newer one has been published"

/** The largest file that a Cloudflare Worker can publish, in bytes. */
internal const val FILE_LIMIT = 25L * 1024 * 1024

/** Makes everything the apps need for a resort. [shared] has the style, fonts and icons, which are the same for all. */
internal class Packager(
    private val data: Path,
    private val shared: Path,
    private val baseMaps: BaseMaps,
    private val print: (String) -> Unit,
) {
    private val packages = data.resolve(".packages")

    /** Makes the package of one resort, or of all of them if [id] is null, and returns what happened to each. */
    fun make(id: String?): Map<String, Outcome> {
        val chosen = chosenResorts(data, id)
        val failed = mutableMapOf<String, Failure>()
        for (resort in chosen) {
            tryResort(resort, failed, print) {
                explainingFileProblems { makeOne(resort) }
            }
        }
        return chosen.associateWith { Outcome(failed[it], findings = emptyList(), report = null) }
    }

    /**
     * Makes the package that the apps include, in [finished], from a published package in the folder [published]. Only
     * its resort file, base map and area are used, so a change to the style can be tried before it is published, and a
     * package from before there was a list of peaks gets one.
     */
    fun makeForApps(published: Path, finished: Path) = explainingFileProblems {
        val manifestFile = published.resolve(PackageManifest.PATH)
        if (!manifestFile.exists()) throw JobException("There is no downloaded package in $published. $GET_PACKAGE")
        val manifest = try {
            PackageManifest.decode(manifestFile.readBytes())
        } catch (error: IllegalArgumentException) { // Includes SerializationException.
            throw JobException("$manifestFile can't be read. $GET_PACKAGE", error)
        }
        for (path in listOf(RESORT_FILE, BASE_MAP_FILE)) {
            val file = published.resolve(path)
            if (!file.exists() || sha256(file.readBytes()) != manifest.files[path]) {
                throw JobException("$file is missing or damaged. $GET_PACKAGE")
            }
        }
        val area = manifest.baseMapArea ?: throw JobException("$manifestFile has no baseMapArea")
        val parts = Parts(
            published.resolve(RESORT_FILE), published.resolve(BASE_MAP_FILE),
            resortHelp = GET_NEWER_PACKAGE, baseMapHelp = GET_NEWER_PACKAGE,
        ) { checkBaseMap(it, area) }
        assemble(finished.name, parts, finished)
    }

    private fun explainingFileProblems(action: () -> Unit) = try {
        action()
    } catch (error: IOException) {
        throw FaultException("A file can't be read or written: ${error::class.simpleName}, ${error.message}", error)
    }

    /** What differs between packages, how to get each part again, and a check that the base map is the right one. */
    private class Parts(
        val resortFile: Path,
        val baseMap: Path,
        val resortHelp: String,
        val baseMapHelp: String,
        val checkBaseMap: (Path) -> MapArea,
    )

    private fun makeOne(id: String) {
        val settings = readSettings(data, id)
        val resortFile = data.resolve(id).resolve(RESORT_FILE)
        if (!resortFile.exists()) throw JobException("There is no $resortFile. $GET_AGAIN, or build the resort")
        val baseMap = baseMaps.file(id)
        if (!baseMap.exists()) throw JobException("There is no base map at $baseMap. Cut one with:\n${baseMaps.command(id)}")
        val parts = Parts(
            resortFile, baseMap,
            resortHelp = "$GET_AGAIN, or build the resort",
            baseMapHelp = "Cut it again with:\n${baseMaps.command(id)}",
        ) { checkBaseMap(it, settings.area) }
        assemble(id, parts, packages.resolve(id))
    }

    /** Puts a package together and checks it, then replaces [finished] with it. */
    private fun assemble(id: String, parts: Parts, finished: Path) {
        finished.createParentDirectories()
        val temporary = createTempDirectory(finished.parent, ".$id-")
        try {
            print("$id: packaging")
            val part = temporary.resolve("part")
            fun add(file: Path, path: String) {
                file.copyTo(part.resolve(path).createParentDirectories())
            }
            add(parts.resortFile, RESORT_FILE)
            add(parts.baseMap, BASE_MAP_FILE)
            for (path in sharedFiles()) add(shared.resolve(path), path)

            print("$id: checking")
            for (path in filesIn(part)) {
                val size = part.resolve(path).fileSize()
                if (size > FILE_LIMIT) throw JobException("$path is $size bytes. The limit is $FILE_LIMIT")
            }
            fun unusable(error: Exception) =
                JobException("${parts.baseMap} can't be used: ${error.message}. ${parts.baseMapHelp}", error)
            val area = try {
                parts.checkBaseMap(part.resolve(BASE_MAP_FILE))
            } catch (error: JobException) {
                throw unusable(error)
            }
            for (warning in shortSides(area)) print("$id: $warning")
            val baseMap = part.resolve(BASE_MAP_FILE).readBytes()
            fun <T> readContents(read: () -> T): T = try {
                read()
            } catch (error: DamagedException) {
                throw unusable(DamagedException("it is damaged, because ${error.message}", error))
            }
            val peaks = readContents { readPeaks(baseMap, area) }
            part.resolve(PEAKS_PATH).writeBytes(peaks.encode())
            val paths = filesIn(part)
            val text = checkStyle(part.resolve(STYLE_PATH).readBytes(), paths.toSet())
            for (path in LICENCE_FILES) if (path !in paths) throw JobException("$path is missing. It is a licence")
            val manifest = manifest(paths.associateWith { sha256(part.resolve(it).readBytes()) }, area)
            part.resolve(PackageManifest.PATH).writeBytes(manifest.encode())
            val resort = readWithCore(part, temporary, parts.resortHelp)
            val places = readContents { readMapTexts(baseMap, text.fromBaseMap) }
            Fonts.read(text.fonts, paths) { part.resolve(it).readBytes() }.checkCanDraw(shownNames(resort, peaks.peaks, places))

            finished.toFile().deleteRecursively()
            Files.move(part, finished, ATOMIC_MOVE)
            printSizes(id, finished, manifest.version)
        } finally {
            temporary.toFile().deleteRecursively()
        }
    }

    private fun sharedFiles(): List<String> =
        listOf(STYLE_PATH) + listOf("fonts", "sprites").flatMap { folder ->
            filesIn(shared.resolve(folder)).map { "$folder/$it" }
        }

    /** The paths of the files in [folder], in order. Hidden files such as `.DS_Store` don't belong in a package. */
    private fun filesIn(folder: Path): List<String> =
        folder.walk().map { it.relativeTo(folder) }.filter { path -> path.none { it.name.startsWith(".") } }
            .map { it.invariantSeparatorsPathString }.sorted().toList()

    /** The version depends on everything else in the manifest, so the same contents always give the same one. */
    private fun manifest(files: Map<String, String>, area: MapArea): PackageManifest {
        val unversioned = PackageManifest(version = "", files = files, baseMapArea = area)
        return unversioned.copy(version = sha256(unversioned.encode()).take(16))
    }

    /** Stores the package as a phone would, which checks every checksum, then reads the resort and finds its route. */
    private fun readWithCore(part: Path, temporary: Path, help: String): ResortFile {
        val source = object : PackageSource {
            override fun read(path: String) = part.resolve(path).readBytes()
        }
        val store = PackageStore(source, kotlinx.io.files.Path(temporary.toString()), "stored")
        try {
            store.prepare()
        } catch (error: IllegalStateException) {
            throw JobException("The core can't store the package: ${error.message}", error)
        }
        val resort = try {
            ResortFile.decode(store.read(RESORT_FILE))
        } catch (error: ResortFormatException) {
            throw JobException("$RESORT_FILE can't be used: ${error.message}. $help", error)
        }
        if (RouteFinder(resort).find(resort.route).isNullOrEmpty()) {
            throw JobException("$RESORT_FILE can't be used: the core finds no example route. $help")
        }
        return resort
    }

    private fun printSizes(id: String, folder: Path, version: String) {
        val sizes = filesIn(folder).associateWith { folder.resolve(it).fileSize() }
        val lines = (sizes.toList() + ("total" to sizes.values.sum())).map { (path, size) -> "%,12d  %s".format(Locale.ROOT, size, path) }
        print((listOf("$id: packaged as version $version in $folder. Sizes in bytes:") + lines).joinToString("\n"))
    }
}
