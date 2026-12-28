package skimapper.job

import skimapper.core.MapArea
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class BaseMapTest {
    private val workspace = Workspace()
    private val output get() = workspace.output.joinToString("\n")
    private val folder = createTempDirectory("pretend-pmtiles")
    private val requests = folder.resolve("requests")

    /** What the pretend tool gives as the new base map. */
    private val answer = folder.resolve("answer")

    init {
        workspace.resortInTrialArea()
        answer.writeBytes(workspace.trialBaseMap)
    }

    /** Stands in for go-pmtiles. It writes down its arguments, then runs [action]. */
    private fun tool(action: String = "cp '$answer' \"$3\""): Path = folder.resolve("pmtiles").also {
        it.writeText("#!/bin/sh\necho \"$1 $2 $4 $#\" >> '$requests'\n$action\n")
        it.toFile().setExecutable(true)
    }

    private fun cut(tool: Path = tool(), id: String = "test", date: String = "20261223") =
        workspace.run("base-map", id, "--pmtiles", tool.toString(), "--date", date)

    private fun saved(id: String = "test") = workspace.data.resolve(".base-maps/$id.pmtiles")

    /** Checks that the command fails and leaves the old base map, and nothing else, in the folder. */
    private fun assertKeepsTheOldOne(vararg messages: String, cut: () -> Int) {
        val old = "old".encodeToByteArray()
        workspace.baseMap(bytes = old)
        assertEquals(1, cut(), output)
        for (message in messages) assertContains(output, message)
        assertContains(output, "The old base map is still there")
        assertContentEquals(old, saved().readBytes())
        assertEquals(listOf("test.pmtiles"), workspace.data.resolve(".base-maps").listDirectoryEntries().map { it.name })
    }

    @Test
    fun asksForTheBuildAndTheAreaWithItsMargin() {
        workspace.baseMap(bytes = "old".encodeToByteArray())
        assertEquals(0, cut(), output)
        assertEquals(
            listOf("extract https://build.protomaps.com/20261223.pmtiles --bbox=7.19,46.064,7.282,46.122 4"),
            requests.readLines(),
        )
        assertContentEquals(workspace.trialBaseMap, saved().readBytes())
    }

    @Test
    fun cutsEveryResortAndCarriesOnAfterAFailure() {
        workspace.resortInTrialArea("other", area = trialArea.copy(west = 7.2))
        assertEquals(1, workspace.run("base-map", "--pmtiles", tool().toString(), "--date", "20261223"))
        assertContains(output, "other failed. The new base map can't be used: it covers a different area")
        assertContains(output, "Not cut: other")
        assertEquals(2, requests.readLines().size)
        assertContentEquals(workspace.trialBaseMap, saved().readBytes())
        assertFalse(saved("other").exists())
    }

    @Test
    fun aFailedDownloadKeepsTheOldBaseMap() =
        assertKeepsTheOldOne("go-pmtiles said:\n  no such  [2Jhost\n", "keeps daily builds for about a week", "try a newer date") {
            cut(tool("cp '$answer' \"$3\"; printf 'no such \\033[2Jhost\\n' >&2; exit 1"))
        }

    @Test
    fun anUnusableFileKeepsTheOldBaseMap() {
        answer.writeBytes(workspace.trialBaseMap.copyOf(1_000_000))
        assertKeepsTheOldOne("The new base map can't be used: it is cut short") { cut() }
        assertKeepsTheOldOne("couldn't be cut") { cut(tool("exit 0")) }
    }

    @Test
    fun saysWhereToGetTheTool() {
        assertEquals(1, cut(folder.resolve("missing")))
        assertContains(output, "docs/development.md")
        assertEquals(1, cut(folder))
        assertContains(output, "docs/development.md")
        val broken = folder.resolve("broken").also { it.writeText("#!/no/such/program\n") }
        broken.toFile().setExecutable(true)
        assertEquals(1, cut(broken))
        assertContains(output, "can't be run")
        assertContains(output, "docs/development.md")
    }

    @Test
    fun needsAToolARealDateAndAKnownResort() {
        assertEquals(1, workspace.run("base-map", "test", "--date", "20261223"))
        assertContains(output, "Usage")
        assertEquals(1, workspace.run("base-map", "test", "--pmtiles", tool().toString()))
        assertContains(output, "Usage")
        for (date in listOf("2026-12-23", "20261340", "../x")) {
            assertEquals(1, cut(date = date))
            assertContains(output, "The date must be like 20261223")
        }
        assertEquals(1, cut(id = "../test"))
        assertContains(output, "The ones with settings are: test")
        assertFalse(requests.exists())
    }

    @Test
    fun cutsOnlyTheBaseMapsThatAreNeeded() {
        fun cutNeeded(vararg options: String) = workspace.run("base-map", "--if-needed", *options)
        val withTool = arrayOf("--pmtiles", tool().toString(), "--date", "20261223")
        workspace.baseMap()
        assertEquals(0, cutNeeded(), output)
        assertContains(output, "test: the base map can be used again")
        assertEquals(0, cutNeeded(*withTool), output)
        assertFalse(requests.exists())

        workspace.resortInTrialArea("missing")
        // The base map covers the area that the settings had before.
        workspace.resortInTrialArea("moved", area = trialArea.copy(west = 7.2))
        workspace.baseMap("moved")
        assertEquals(1, cutNeeded())
        assertContains(output, "missing: needs a new base map, because there isn't one")
        assertContains(output, "moved: needs a new base map, because it covers a different area")
        assertContains(output, "These resorts need a new base map: missing, moved. Give the date")
        assertFalse(requests.exists())

        workspace.resortInTrialArea("moved")
        workspace.baseMap("moved", "damaged".encodeToByteArray())
        assertEquals(0, cutNeeded(*withTool), output)
        assertEquals(2, requests.readLines().size)
        for (id in listOf("missing", "moved")) assertContentEquals(workspace.trialBaseMap, saved(id).readBytes())
    }

    @Test
    fun checksTheHeader() {
        val good = workspace.trialBaseMap
        val file = folder.resolve("changed.pmtiles")
        fun check(bytes: ByteArray) = checkBaseMap(file.also { it.writeBytes(bytes) }, trialArea)
        assertEquals(46.122, check(good).north)

        for ((bytes, message) in listOf(
            ByteArray(0) to "isn't a PMTiles file",
            good.copyOf(100) to "isn't a PMTiles file",
            good.with(0, 'X'.code) to "isn't a PMTiles file",
            good.with(7, 2) to "version 2",
            good.with(99, 2) to "aren't vector tiles",
            good.with(100, 1) to "zooms 1 to 15",
            good.with(101, 14) to "zooms 0 to 14",
            good.copyOf(good.size - 1) to "cut short",
            good + 0 to "its header says ${good.size}",
            good.withLong(56, Long.MAX_VALUE) to "cut short or damaged",
            good.withLong(56, -1) to "cut short or damaged",
            good.withLong(64, Long.MAX_VALUE) to "cut short or damaged",
            good.withLong(24, 5) to "cut short or damaged",
            good.with(110, 0) to "covers a different area",
        )) {
            assertContains(assertFailsWith<JobException>(message) { check(bytes) }.message.orEmpty(), message)
        }
    }

    @Test
    fun theMapFillsTheScreenOnEverySideOfTheFirstResorts() {
        for (area in listOf(
            MapArea(west = 7.15, south = 46.0275, east = 7.42, north = 46.215), // Verbier
            MapArea(west = 7.43, south = 46.2845, east = 7.58, north = 46.405), // Crans-Montana
            MapArea(west = 7.42, south = 45.975, east = 7.53, north = 46.055), // Arolla
        )) assertEquals(emptyList(), shortSides(area), "$area")
    }

    /** The zoom 7 tile around the trial goes from 5.625 to 8.4375 degrees east, and 45.089 to 47.0402 degrees north. */
    @Test
    fun saysWhichSideTheMapMayNotFill() {
        val area = MapArea(west = 7.19, south = 46.064, east = 7.282, north = 46.122)
        fun assertShort(side: String, points: Int, area: MapArea) = assertEquals(
            listOf(
                "the map may not fill the screen on the $side side. It reaches $points points past the base map at zoom 9, " +
                    "and a large phone can need 600",
            ),
            shortSides(area),
        )
        assertShort("west", 3, area.copy(west = 5.63))
        assertShort("east", 1, area.copy(east = 8.435))
        assertShort("north", 0, area.copy(north = 47.04))
        assertShort("south", 1, area.copy(south = 45.0905))
        // 600 points at zoom 9 are 0.82397 degrees.
        assertShort("west", 599, area.copy(west = 5.625 + 0.8238))
        assertEquals(emptyList(), shortSides(area.copy(west = 5.625 + 0.8241)))
    }
}
