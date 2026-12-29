package skimapper.job

import skimapper.core.Freeride
import skimapper.core.FreerideRun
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
            "style.json", "fonts/NotoSansRegular/0-255.pbf", "fonts/NotoSansRegular/256-511.pbf", "fonts/OFL.txt",
            "sprites/LICENSE-maki.txt", "sprites/sprite.json", "sprites/sprite.png", "sprites/sprite@2x.json",
            "sprites/sprite@2x.png",
        )
        val folder = workspace.packaged()
        assertEquals((shared + listOf("resort.json", "basemap.pmtiles", "peaks.json", "manifest.json")).toSet(), contents(folder).keys)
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
    fun saysIfTheMapMayNotFillTheScreenAndStillMakesThePackage() {
        make()
        assertFalse("may not fill the screen" in output, output)

        // 5.63 degrees east, in ten-millionths, just inside the edge of a zoom 7 tile.
        workspace.baseMap(bytes = workspace.trialBaseMap.with(102, 0xe0, 0x11, 0x5b, 0x03))
        workspace.resortInTrialArea(area = trialArea.copy(west = 5.65))
        make()
        assertContains(output, "test: the map may not fill the screen on the west side.")
        assertEquals(5.63, workspace.manifest().baseMapArea?.west)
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
        assertStops("resort.json can't be used", "npm run get-data") { file.writeBytes(good.copyOf(good.size / 2)) }
        file.writeBytes(good)
        assertStops("There is no", "resort.json", "npm run get-data") { file.deleteExisting() }
    }

    @Test
    fun stopsIfTheCoreFindsNoRoute() = assertStops("the core finds no example route") {
        val file = workspace.data.resolve("test/resort.json")
        file.writeBytes(ResortFile.decode(file.readBytes()).copy(runs = emptyList()).encode())
    }

    @Test
    fun makesAPackageWhoseNamesCanAllBeDrawn() {
        workspace.resortInTrialArea(runName = "Cœur supérieur", liftName = "Médran ÿ")
        make()
        assertFalse("œ" in output, output)
    }

    @Test
    fun stopsAtEveryNameThatNeedsAMissingFontFile() {
        val font = "fonts/NotoSansRegular/256-511.pbf"
        assertStops(
            "Missing: 2\n  œ (U+0153)\n    Add $font\n    Names that need it: 2\n      run-1, Cœur [2J 100%, starts at 46.1, 7.24\n" +
                "      lift-1, Sœurs Ж, starts at 46.09, 7.23\n",
            "Ж (U+0416)\n    Add fonts/NotoSansRegular/1024-1279.pbf\n    Names that need it: 1\n      lift-1, ",
            "docs/development.md says where font files come from. Ask the maintainer before downloading one",
        ) {
            changeShared { it.resolve(font).deleteExisting() }
            // The trial's base map has a place that needs the same file.
            workspace.baseMap(bytes = workspace.baseMapOf(7 to tile("Verbier")))
            workspace.resortInTrialArea(runName = "Cœur\u001b[2J 100%", liftName = "Sœurs Ж")
        }
        assertFalse('\u001b' in output)
    }

    @Test
    fun stopsAtAFreerideRunsNameThatNeedsAMissingFontFile() = assertStops("Ж (U+0416)", "      run-9, Ж, starts at 46.1, 7.24\n") {
        val file = workspace.data.resolve("test").resolve(RESORT_FILE)
        val resort = ResortFile.decode(file.readBytes())
        val freeride = Freeride(listOf(FreerideRun("run-9", "Ж", resort.runs.first().line)), walkingLinks = emptyList())
        file.writeBytes(resort.copy(freeride = freeride).encode())
    }

    @Test
    fun stopsAtAPlaceNameThatNeedsAMissingFontFile() {
        val far = "Москва"
        workspace.baseMap(bytes = workspace.baseMapOf(4 to tile(far), 5 to tile("Verbier")))
        assertStops(
            "    Add fonts/NotoSansRegular/1024-1279.pbf\n    Names that need it: 1\n" +
                "      Москва, a place on the base map from zoom 5\n",
        ) {
            workspace.baseMap(bytes = workspace.baseMapOf(4 to tile(far), 5 to tile("Verbier"), 9 to tile(far), 5 to tile(far)))
        }
    }

    @Test
    fun aPackageHasThePeaksOfItsBaseMap() {
        make()
        assertContentEquals(workspace.shared.resolve("peaks.json").readBytes(), workspace.packaged().resolve("peaks.json").readBytes())
        assertContains(workspace.manifest().files.keys, "peaks.json")

        workspace.baseMap(bytes = workspace.baseMapOf(7 to tile("Verbier")))
        make()
        assertEquals("""{"formatVersion":1,"peaks":[]}""", workspace.packaged().resolve("peaks.json").readText())
    }

    @Test
    fun stopsAtAPeaksNameThatNeedsAMissingFontFile() = assertStops("Ж (U+0416)", "      Ж, a peak at 46.09, 7.23\n") {
        // The zoom 15 tile that has 46.09, 7.23 in it.
        val tile = gzip(peakTile(PeakFeature("Ж", 371, 3274, 3000)))
        workspace.baseMap(bytes = workspace.archive(gzip(directory(listOf(DirectoryEntry(1_270_032_972, 1, tile)))), ByteArray(0), tile))
    }

    @Test
    fun stopsAtABaseMapWithDamagedContents() = assertStops("test.pmtiles can't be used: it is damaged", "Cut it again") {
        val good = workspace.baseMapOf(7 to tile("Verbier"))
        workspace.baseMap(bytes = good.with(good.size - 20, 1, 2, 3, 4, 5, 6, 7, 8))
    }

    @Test
    fun stopsAtADamagedFontFile() = assertStops("fonts/NotoSansRegular/256-511.pbf can't be read", "Restore it from Git") {
        changeShared {
            val font = it.resolve("fonts/NotoSansRegular/256-511.pbf")
            font.writeBytes(font.readBytes().copyOf(100_000))
        }
    }

    @Test
    fun stopsAtTextFromTheBaseMapThatItCannotFollow() = assertStops("can't tell what the style's layer \"basemap-places\" shows") {
        val rest = """, "text-font": ["NotoSansRegular"], "text-size": 11"""
        changeStyle("""["get", "name"]$rest""", """["get", ["get", "name"]]$rest""")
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
