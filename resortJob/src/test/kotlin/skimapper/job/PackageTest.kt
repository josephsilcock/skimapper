package skimapper.job

import skimapper.core.MapArea
import skimapper.core.PackageSource
import skimapper.core.PackageStore
import skimapper.core.ResortFile
import skimapper.core.RouteFinder
import skimapper.core.StepKind
import java.io.RandomAccessFile
import java.nio.file.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createDirectories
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
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PackageTest {
    private val workspace = Workspace()
    private val output get() = workspace.output.joinToString("\n")

    init {
        workspace.resortInTrialArea()
        workspace.baseMap()
    }

    private fun make() = assertEquals(0, workspace.run("package", "test"), output)

    /** Replaces the shared files with a copy that a test can change. */
    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    private fun changeShared(change: (Path) -> Unit) {
        val copy = createTempDirectory("shared")
        workspace.shared.copyToRecursively(copy, followLinks = false, overwrite = true)
        change(copy)
        workspace.shared = copy
    }

    private fun changeStyle(old: String, new: String) = changeShared {
        val style = it.resolve("style.json")
        assertContains(style.readText(), old)
        style.writeText(style.readText().replace(old, new))
    }

    /** Makes a good package, then checks that [change] stops the next one and leaves the good one alone. */
    private fun assertStops(vararg messages: String, change: () -> Unit) {
        make()
        val before = contents(workspace.packaged())
        change()

        assertEquals(1, workspace.run("package", "test"), output)
        assertContains(output, "test failed.")
        assertContains(output, "Not packaged: test")
        for (message in messages) assertContains(output, message)
        assertEquals(before, contents(workspace.packaged()))
        assertEquals(listOf("test"), workspace.data.resolve(".packages").listDirectoryEntries().map { it.name })
    }

    @Test
    fun theCoreStoresThePackageAndFindsItsRoute() {
        make()
        val source = object : PackageSource {
            override fun read(path: String) = workspace.packaged().resolve(path).readBytes()
        }
        val phone = createTempDirectory("phone")
        val store = PackageStore(source, kotlinx.io.files.Path(phone.toString()), "test")

        assertTrue(store.prepare())
        assertFalse(store.prepare(), "It should be stored already")
        val resort = ResortFile.decode(store.read(RESORT_FILE))
        val steps = assertNotNull(RouteFinder(resort).find(resort.route))
        assertEquals(listOf(StepKind.LIFT, StepKind.RUN), steps.map { it.kind })
        assertEquals(MapArea(west = 7.19, south = 46.064, east = 7.282, north = 46.122), workspace.manifest().baseMapArea)
    }

    @Test
    fun everyFileIsAnExactCopy() {
        changeShared { it.resolve("fonts/.DS_Store").writeText("Not part of the package") }
        make()

        val shared = listOf(
            "style.json", "fonts/NotoSansRegular/0-255.pbf", "fonts/OFL.txt", "sprites/LICENSE-maki.txt",
            "sprites/sprite.json", "sprites/sprite.png", "sprites/sprite@2x.json", "sprites/sprite@2x.png",
        )
        val folder = workspace.packaged()
        assertEquals((shared + listOf("resort.json", "basemap.pmtiles", "manifest.json")).toSet(), contents(folder).keys)
        for (path in shared) assertContentEquals(workspace.shared.resolve(path).readBytes(), folder.resolve(path).readBytes(), path)
        assertContentEquals(workspace.trialBaseMap, folder.resolve("basemap.pmtiles").readBytes())
        assertContentEquals(
            workspace.data.resolve("test/resort.json").readBytes(), folder.resolve("resort.json").readBytes(),
        )
    }

    @Test
    fun printsTheSizesAndTheVersion() {
        make()
        assertContains(output, "   4,459,246  basemap.pmtiles")
        assertContains(output, "  total")
        assertContains(output, "packaged as version ${workspace.manifest().version}")
    }

    @Test
    fun theSameFilesGiveTheSamePackage() {
        make()
        val first = contents(workspace.packaged())
        make()
        assertEquals(first, contents(workspace.packaged()))
    }

    @Test
    fun aChangeToTheSharedStyleReachesTheNextPackage() {
        make()
        val before = workspace.manifest().version
        changeStyle("\"SkiMapper trial\"", "\"Changed\"")
        make()

        assertContentEquals(
            workspace.shared.resolve("style.json").readBytes(), workspace.packaged().resolve("style.json").readBytes(),
        )
        assertNotEquals(before, workspace.manifest().version)
    }

    @Test
    fun aDifferentAreaGivesADifferentVersion() {
        make()
        val before = workspace.manifest()
        // One ten-millionth of a degree is within what the check allows, and changes the file's checksum too.
        workspace.baseMap(bytes = workspace.trialBaseMap.with(102, workspace.trialBaseMap[102] - 1))
        make()
        assertNotEquals(before.version, workspace.manifest().version)
        assertNotEquals(before.baseMapArea, workspace.manifest().baseMapArea)
    }

    @Test
    fun stopsWithNoBaseMap() = assertStops("There is no base map at", "base-map test --pmtiles") {
        workspace.data.resolve(".base-maps/test.pmtiles").deleteExisting()
    }

    @Test
    fun stopsAtABaseMapThatIsCutShort() = assertStops("test.pmtiles can't be used: it is cut short", "Cut it again") {
        workspace.baseMap(bytes = workspace.trialBaseMap.copyOf(1_000_000))
    }

    @Test
    fun stopsIfTheAreaInTheSettingsHasChanged() = assertStops("the resort's settings have changed", "Cut it again") {
        workspace.resortInTrialArea(area = trialArea.copy(north = 46.108))
    }

    @Test
    fun stopsAtAMissingFont() = assertStops("fonts/NotoSansRegular/0-255.pbf is missing") {
        changeShared { it.resolve("fonts/NotoSansRegular/0-255.pbf").deleteExisting() }
    }

    @Test
    fun stopsAtAMissingIconFile() {
        for (name in listOf("sprite.json", "sprite.png", "sprite@2x.json", "sprite@2x.png")) {
            assertStops("sprites/$name is missing") { changeShared { it.resolve("sprites/$name").deleteExisting() } }
            workspace.shared = Workspace().shared
        }
    }

    @Test
    fun stopsAtAMissingLicence() {
        for (path in listOf("fonts/OFL.txt", "sprites/LICENSE-maki.txt")) {
            assertStops("$path is missing") { changeShared { it.resolve(path).deleteExisting() } }
            workspace.shared = Workspace().shared
        }
    }

    @Test
    fun stopsAtAMissingStyle() = assertStops("style.json") {
        changeShared { it.resolve("style.json").deleteExisting() }
    }

    @Test
    fun stopsAtAStyleWithAWebAddress() =
        assertStops("The style has an address outside the package: https://example.invalid/basemap.pmtiles") {
            changeStyle("pmtiles://file://{package}/basemap.pmtiles", "https://example.invalid/basemap.pmtiles")
        }

    @Test
    fun allowsAFileOfExactly25MebibytesAndNoMore() {
        fun changeSize(size: Long) = changeShared { shared ->
            RandomAccessFile(shared.resolve("fonts/large.bin").toFile(), "rw").use { it.setLength(size) }
        }
        changeSize(26_214_400)
        assertStops("fonts/large.bin is 26214401 bytes. The limit is 26214400") { changeSize(26_214_401) }
    }

    @Test
    fun stopsAtAMissingOrDamagedResortFile() {
        val file = workspace.data.resolve("test/resort.json")
        val good = file.readBytes()
        assertStops("restore it from Git") { file.writeBytes(good.copyOf(good.size / 2)) }
        file.writeBytes(good)
        assertStops("There is no", "resort.json", "restore it from Git") { file.deleteExisting() }
    }

    @Test
    fun stopsIfTheCoreFindsNoRoute() = assertStops("the core finds no example route") {
        val file = workspace.data.resolve("test/resort.json")
        file.writeBytes(ResortFile.decode(file.readBytes()).copy(runs = emptyList()).encode())
    }

    @Test
    fun warnsAboutCharactersTheFontDoesNotHave() {
        workspace.resortInTrialArea(runName = "Cœur\u001b[2J 100%", liftName = "Sœurs")
        make()
        assertContains(output, "warning: the font doesn't have every character in these names: 2\n  run-1, Cœur [2J 100%, ")
        assertContains(output, "\n  lift-1, Sœurs, ")
        assertContains(output, "œ (U+0153)")
        assertFalse('\u001b' in output)

        workspace.resortInTrialArea(runName = "Médran ÿ")
        make()
        assertFalse("warning" in output)
    }

    @Test
    fun oneBadResortDoesNotStopTheOthers() {
        workspace.resortInTrialArea("bad")
        assertEquals(1, workspace.run("package"))
        assertContains(output, "bad failed. There is no base map")
        assertContains(output, "Not packaged: bad")
        assertTrue(workspace.packaged("test").exists())
        assertFalse(workspace.packaged("bad").exists())
    }

    @Test
    fun canUseBaseMapsKeptSomewhereElse() {
        val folder = workspace.data.resolve("shared").createDirectories()
        folder.resolve("test.pmtiles").writeBytes(workspace.trialBaseMap)
        workspace.data.resolve(".base-maps/test.pmtiles").deleteExisting()
        assertEquals(0, workspace.run("package", "test", "--base-maps", folder.toString()), output)

        folder.resolve("test.pmtiles").deleteExisting()
        assertEquals(1, workspace.run("package", "test", "--base-maps", folder.toString()))
        assertContains(output, "--date YYYYMMDD --base-maps $folder")
    }

    @Test
    fun listsTheResortsItKnows() {
        assertEquals(1, workspace.run("package", "../test"))
        assertContains(output, "The ones with settings are: test")
    }
}
