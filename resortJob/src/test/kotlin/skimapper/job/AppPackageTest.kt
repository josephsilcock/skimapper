package skimapper.job

import skimapper.core.PackageManifest
import skimapper.core.ResortFile
import skimapper.core.sha256
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/** Checks the package that the apps' builds make from a published one. */
@OptIn(ExperimentalPathApi::class)
class AppPackageTest {
    private val workspace = Workspace()
    private val published = workspace.packaged()
    private val output = createTempDirectory("app-package")
    private val finished = output.resolve("test")
    private val messages get() = workspace.output.joinToString("\n")

    init {
        workspace.resortInTrialArea()
        workspace.baseMap()
        assertEquals(0, workspace.run("package", "test"), messages)
    }

    private fun run() = workspace.run("app-package", published.toString(), finished.toString())

    private fun make() = assertEquals(0, run(), messages)

    private fun manifest(folder: Path) = PackageManifest.decode(folder.resolve(PackageManifest.PATH).readBytes())

    /** Changes a file of the published package, and its checksum. */
    private fun publish(path: String, bytes: ByteArray) {
        published.resolve(path).writeBytes(bytes)
        val old = manifest(published)
        val changed = old.copy(files = old.files + (path to sha256(bytes)))
        published.resolve(PackageManifest.PATH).writeBytes(changed.encode())
    }

    /** Makes a good package, then checks that [change] stops the next one and leaves the good one alone. */
    private fun assertStops(vararg expected: String, change: () -> Unit) {
        make()
        val before = contents(finished)
        change()
        assertEquals(1, run(), messages)
        for (message in expected) assertContains(messages, message)
        assertEquals(before, contents(finished))
        assertEquals(listOf("test"), output.listDirectoryEntries().map { it.name })
    }

    @Test
    fun isTheSameAsThePublishedOneIfTheSharedFilesAre() {
        make()
        assertEquals(contents(published), contents(finished))
    }

    @Test
    fun usesTheStyleInTheRepositoryAndGivesItANewVersion() {
        val copy = createTempDirectory("shared")
        workspace.shared.copyToRecursively(copy, followLinks = false, overwrite = true)
        val style = copy.resolve("style.json")
        style.writeText(style.readText().replace("\"SkiMapper trial\"", "\"Changed\""))
        workspace.shared = copy
        make()

        assertEquals(style.readText(), finished.resolve("style.json").readText())
        assertNotEquals(manifest(published).version, manifest(finished).version)
        assertEquals(manifest(published).baseMapArea, manifest(finished).baseMapArea)
    }

    @Test
    fun aPackageFromBeforeThereWasAListOfPeaksGetsOne() {
        val old = manifest(published)
        published.resolve("peaks.json").deleteExisting()
        published.resolve(PackageManifest.PATH).writeBytes(old.copy(files = old.files - "peaks.json").encode())
        make()
        assertEquals(old, manifest(finished))
        assertEquals(workspace.shared.resolve("peaks.json").readText(), finished.resolve("peaks.json").readText())
    }

    /** Otherwise merging a new area would stop every app build until the next publish. */
    @Test
    fun doesNotCompareTheResortWithItsSettings() {
        workspace.resortInTrialArea(area = trialArea.copy(north = 46.2))
        make()
        workspace.data.resolve("test/settings.json").deleteExisting()
        make()
    }

    @Test
    fun saysHowToGetAPackageIfThereIsNone() {
        published.toFile().deleteRecursively()
        assertEquals(1, run())
        assertContains(messages, "There is no downloaded package in $published. Run \"npm ci\" and then \"npm run get-package\" in server/")
        assertFalse(finished.exists())
    }

    @Test
    fun stopsAtADownloadThatIsNotComplete() {
        for (path in listOf("resort.json", "basemap.pmtiles")) {
            val good = published.resolve(path).readBytes()
            assertStops("$path is missing or damaged", "npm run get-package") { published.resolve(path).deleteExisting() }
            published.resolve(path).writeBytes(good)
            assertStops("$path is missing or damaged") { published.resolve(path).writeBytes(good.copyOf(good.size - 1)) }
            published.resolve(path).writeBytes(good)
        }
        assertStops("manifest.json can't be read", "npm run get-package") { published.resolve("manifest.json").writeText("{") }
    }

    @Test
    fun stopsIfTheManifestHasNoAreaOrAnotherOne() {
        val good = manifest(published)
        fun change(manifest: PackageManifest) = published.resolve(PackageManifest.PATH).writeBytes(manifest.encode())
        assertStops("has no baseMapArea") { change(good.copy(baseMapArea = null)) }
        change(good)
        assertStops("basemap.pmtiles can't be used: it covers a different area") {
            change(good.copy(baseMapArea = good.baseMapArea?.copy(east = 7.3)))
        }
    }

    @Test
    fun stopsIfTheCoreFindsNoRoute() = assertStops("the core finds no example route") {
        val resort = ResortFile.decode(published.resolve("resort.json").readBytes())
        publish("resort.json", resort.copy(runs = emptyList()).encode())
    }

    @Test
    fun stopsAtANameThatNeedsAMissingFontFile() = assertStops("Ж (U+0416)", "Add fonts/NotoSansRegular/1024-1279.pbf") {
        val resort = ResortFile.decode(published.resolve("resort.json").readBytes())
        publish("resort.json", resort.copy(lifts = resort.lifts.map { it.copy(name = "Ж") }).encode())
    }
}
