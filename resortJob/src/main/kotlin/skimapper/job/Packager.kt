package skimapper.job

import skimapper.core.MapArea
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

    /** Makes the package of one resort, or of all of them if [id] is null. */
    fun make(id: String?) {
        val failed = mutableListOf<String>()
        for (resort in chosenResorts(data, id)) {
            tryResort(resort, failed, print) {
                try {
                    makeOne(resort)
                } catch (error: IOException) {
                    throw JobException("A file can't be read or written: ${error::class.simpleName}, ${error.message}", error)
                }
            }
        }
        if (failed.isNotEmpty()) throw JobException("Not packaged: ${failed.joinToString()}")
    }

    private fun makeOne(id: String) {
        val settings = readSettings(data, id)
        val resortFile = data.resolve(id).resolve(RESORT_FILE)
        if (!resortFile.exists()) throw JobException("There is no $resortFile. Build it, or restore it from Git")
        val baseMap = baseMaps.file(id)
        if (!baseMap.exists()) throw JobException("There is no base map at $baseMap. Cut one with:\n${baseMaps.command(id)}")

        packages.createDirectories()
        val temporary = createTempDirectory(packages, ".$id-")
        try {
            print("$id: packaging")
            val part = temporary.resolve("part")
            fun add(file: Path, path: String) {
                file.copyTo(part.resolve(path).createParentDirectories())
            }
            add(resortFile, RESORT_FILE)
            add(baseMap, BASE_MAP_FILE)
            for (path in sharedFiles()) add(shared.resolve(path), path)

            print("$id: checking")
            val paths = filesIn(part)
            for (path in paths) {
                val size = part.resolve(path).fileSize()
                if (size > FILE_LIMIT) throw JobException("$path is $size bytes. The limit is $FILE_LIMIT")
            }
            val area = try {
                checkBaseMap(part.resolve(BASE_MAP_FILE), settings.area)
            } catch (error: JobException) {
                throw JobException("$baseMap can't be used: ${error.message}. Cut it again with:\n${baseMaps.command(id)}", error)
            }
            val fonts = checkStyle(part.resolve(STYLE_PATH).readBytes(), paths.toSet())
            for (path in LICENCE_FILES) if (path !in paths) throw JobException("$path is missing. It is a licence")
            val manifest = manifest(paths.associateWith { sha256(part.resolve(it).readBytes()) }, area)
            part.resolve(PackageManifest.PATH).writeBytes(manifest.encode())
            val resort = readWithCore(part, temporary)
            warnAboutCharacters(id, resort, fonts, paths)

            val finished = packages.resolve(id)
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
    private fun readWithCore(part: Path, temporary: Path): ResortFile {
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
            throw JobException("$RESORT_FILE can't be used: ${error.message}. Build it again, or restore it from Git", error)
        }
        if (RouteFinder(resort).find(resort.route).isNullOrEmpty()) {
            throw JobException("$RESORT_FILE can't be used: the core finds no example route. Build it again")
        }
        return resort
    }

    private fun warnAboutCharacters(id: String, resort: ResortFile, fonts: Set<String>, paths: List<String>) {
        fun isInFonts(character: Int): Boolean {
            val first = character / 256 * 256
            return !Character.isISOControl(character) && fonts.all { "fonts/$it/$first-${first + 255}.pbf" in paths }
        }

        val names = resort.runs.map { it.name.orEmpty() to describe(it) } + resort.lifts.map { it.name.orEmpty() to describe(it) }
        val affected = names.mapNotNull { (name, description) ->
            val missing = name.codePoints().toArray().distinct().filterNot(::isInFonts)
            if (missing.isEmpty()) null
            else "$description. Missing: ${missing.joinToString { Character.toString(it).printable() + " (U+%04X)".format(it) }}"
        }
        if (affected.isNotEmpty()) {
            print(
                (listOf("$id: warning: the font doesn't have every character in these names: ${affected.size}") + affected)
                    .joinToString("\n  "),
            )
        }
    }

    private fun printSizes(id: String, folder: Path, version: String) {
        val sizes = filesIn(folder).associateWith { folder.resolve(it).fileSize() }
        val lines = (sizes.toList() + ("total" to sizes.values.sum())).map { (path, size) -> "%,12d  %s".format(Locale.ROOT, size, path) }
        print((listOf("$id: packaged as version $version in $folder. Sizes in bytes:") + lines).joinToString("\n"))
    }
}
