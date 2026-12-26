package skimapper.job

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import skimapper.core.Difficulty
import skimapper.core.metresBetween
import kotlin.io.path.createDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Builds a made-up resort from one version of the source after another. A later [day] is a newer version. */
class IdsTest {
    private val workspace = Workspace()
    private val folder = workspace.data.resolve("test")
    private val bottom = At(0, 0, 1000)
    private val top = At(0, 1000, 1300)
    private val middle = At(400, 500, 1150)
    private val lift = sourceLift("Lift", bottom, top)
    private val run = sourceRun("Run", top, middle, bottom)

    /** A second run, on the other side of the lift. */
    private val westTop = At(-20, 1000, 1300)
    private val westMiddle = At(-400, 500, 1150)
    private val westBottom = At(-20, 0, 1000)

    private fun west(id: String, name: String? = "West", way: Int = 1) =
        sourceRun(id, westTop, westMiddle, westBottom, name = name, sources = listOf("way/$way"))

    private fun tryBuild(day: Int, runs: List<JsonObject>, lifts: List<JsonObject>, sameAs: List<SameAs>): Int {
        workspace.sources(runs, lifts, day)
        workspace.settings("test", bottom, middle, limits = LowerLimits(0, 0, "Only IDs matter here"), sameAs = sameAs)
        return workspace.run("build", "test")
    }

    private fun build(
        day: Int,
        runs: List<JsonObject>,
        lifts: List<JsonObject> = listOf(lift),
        sameAs: List<SameAs> = emptyList(),
    ) = assertEquals(0, tryBuild(day, runs, lifts, sameAs), workspace.output.joinToString("\n"))

    /** Checks that the build fails with [message] and changes no file. */
    private fun assertFails(
        message: String,
        day: Int = 25,
        runs: List<JsonObject> = listOf(run),
        lifts: List<JsonObject> = listOf(lift),
        sameAs: List<SameAs> = emptyList(),
    ) {
        val before = files()
        assertEquals(1, tryBuild(day, runs, lifts, sameAs))
        assertContains(workspace.output.joinToString("\n"), message)
        assertEquals(before, files())
    }

    private fun files() = listOf(IDS_FILE, RESORT_FILE, REPORT_FILE).associateWith { name ->
        folder.resolve(name).let { if (it.exists()) it.readText() else null }
    }

    private fun runId(name: String?) = workspace.resort().runs.single { it.name == name }.id
    private fun liftId(name: String) = workspace.resort().lifts.single { it.name == name }.id
    private fun state(id: String) = workspace.ids().entries.single { it.id == id }.state

    /** The lines of a section of the report. */
    private fun section(title: String): List<String> {
        val lines = workspace.report().lines()
        val start = lines.indexOfFirst { it.startsWith("$title: ") }
        assertTrue(start >= 0, "The report has no section called $title")
        return lines.drop(start + 1).takeWhile { it.startsWith("  ") }.map { it.trim() }
            .also { assertEquals("$title: ${it.size}", lines[start]) }
    }

    @Test
    fun aRunAndALiftKeepTheirIdsWhenTheyAreEdited() {
        build(23, listOf(run, west("w1")), listOf(sourceLift("Lift", bottom, top, sources = listOf("way/9"))))
        val before = listOf(runId("West"), liftId("Lift"))

        val edited = sourceRun(
            "w2", westTop, At(-404, 503, 1150), At(-300, 370, 1100), westBottom,
            name = "New name", difficulty = "advanced", sources = listOf("way/1", "relation/7"),
        )
        val movedLift = sourceLift("l2", At(3, 2, 1000), At(2, 1003, 1300), name = "New lift", sources = listOf("way/9"))
        build(24, listOf(run, edited), listOf(movedLift))

        assertEquals(before, listOf(runId("New name"), liftId("New lift")))
        assertEquals(Difficulty.ADVANCED, workspace.resort().runs.single { it.name == "New name" }.difficulty)
        assertContains(workspace.report(), "Kept: 3")
        for (title in listOf("New", "Gone", "Uncertain, so given a new ID")) assertEquals(emptyList(), section(title))
    }

    @Test
    fun aRunKeepsItsIdWhenAnotherRunOnItsTrailChangesTheNameItShows() {
        // Redrawn each time, so only the name in the source and the line can match it.
        fun trail(day: Int) =
            sourceRun("w$day", westTop, westMiddle, westBottom, name = "Trail, West", sources = listOf("way/$day", "relation/7"))
        val other = sourceRun("Other", top, middle, bottom, name = "Trail, Other", sources = listOf("way/1", "relation/7"))

        build(23, listOf(run, trail(23)))
        val id = runId("Trail, West")
        build(24, listOf(run, trail(24), other))
        assertEquals(id, runId("West"))
        assertEquals("Trail, West", workspace.ids().entries.single { it.id == id }.name)
        build(25, listOf(run, trail(25)))
        assertEquals(id, runId("Trail, West"))
    }

    @Test
    fun aRunAndALiftRedrawnWithTheSameNameKeepTheirIds() {
        build(23, listOf(run, west("w1")))
        val before = listOf(runId("West"), liftId("Lift"))
        val redrawn = sourceLift("l2", bottom, top, name = "Lift", sources = listOf("way/99"))
        // Drawn the other way round, too.
        val turned = sourceRun("w2", westBottom, westMiddle, westTop, name = "West", sources = listOf("way/2"))
        build(24, listOf(run, turned), listOf(redrawn))
        assertEquals(before, listOf(runId("West"), liftId("Lift")))
    }

    @Test
    fun aRunWithNoWayIsRecognisedByItsName() {
        fun relation(id: String) =
            sourceRun(id, westTop, westMiddle, westBottom, name = "West", sources = listOf("relation/5"))
        build(23, listOf(run, relation("w1")))
        val before = runId("West")
        assertEquals(emptyList(), workspace.ids().entries.single { it.id == before }.ways)
        build(24, listOf(run, relation("w2")))
        assertEquals(before, runId("West"))
    }

    @Test
    fun sharingOnlyARelationIsNotEvidence() {
        build(23, listOf(run, sourceRun("a", westTop, westMiddle, name = "A", sources = listOf("relation/5"))))
        build(24, listOf(run, sourceRun("b", westMiddle, westBottom, name = "B", sources = listOf("relation/5"))))
        assertEquals(1, section("New").size)
        assertEquals(1, section("Gone").size)
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
    }

    @Test
    fun thePartCoveringMostOfASplitRunKeepsItsId() {
        build(23, listOf(run, west("w1")))
        val before = runId("West")
        val split = At(-248, 300, 1090) // About 70% of the way down.
        build(
            24,
            listOf(
                run,
                sourceRun("w2", split, westBottom, name = "Lower", sources = listOf("way/1")),
                sourceRun("w3", westTop, westMiddle, split, name = "Upper", sources = listOf("way/1", "way/2")),
            ),
        )
        assertEquals(before, runId("Upper"))
        assertEquals(1, section("New").size)
        assertContains(section("New").single(), "${runId("Lower")}, Lower, starts at ${split.point.latitude}")
        assertEquals(emptyList(), section("Gone"))
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
    }

    @Test
    fun theLongerOfTwoMergedRunsKeepsItsId() {
        val split = At(-248, 300, 1090)
        // Both ways round, so that the order of the IDs can't decide it.
        for ((upperId, lowerId) in listOf("a" to "b", "b" to "a")) {
            folder.toFile().deleteRecursively()
            val upper = sourceRun(upperId, westTop, westMiddle, split, name = "Upper", sources = listOf("way/1"))
            val lower = sourceRun(lowerId, split, westBottom, name = "Lower", sources = listOf("way/2"))
            build(23, listOf(run, upper, lower))
            val (longer, shorter) = runId("Upper") to runId("Lower")

            val merged = sourceRun(
                "m", westTop, westMiddle, split, westBottom, name = "Lower", sources = listOf("way/1", "way/2"),
            )
            build(24, listOf(run, merged))
            assertEquals(longer, runId("Lower"))
            assertEquals(IdState.GONE, state(shorter))
            assertEquals(
                listOf("$shorter, Lower, starts at ${split.point.latitude}, ${split.point.longitude}"), section("Gone"),
            )
            assertEquals(emptyList(), section("New"))
        }
    }

    @Test
    fun aRunMadeLongerKeepsItsId() {
        build(23, listOf(run, sourceRun("w1", westMiddle, westBottom, name = "West", sources = listOf("way/1"))))
        val before = runId("West")
        build(24, listOf(run, west("w2")))
        assertEquals(before, runId("West"))
    }

    @Test
    fun aRunKeepsItsIdAsItsWaysChangeOneAtATime() {
        fun edited(id: String, vararg ways: String) =
            sourceRun(id, westTop, westMiddle, westBottom, sources = ways.toList())
        build(23, listOf(run, edited("w1", "way/1")))
        val before = runId("w1")
        build(24, listOf(run, edited("w2", "way/1", "way/2")))
        assertEquals(before, runId("w2"))
        build(25, listOf(run, edited("w3", "way/2")))
        assertEquals(before, runId("w3"))
    }

    @Test
    fun aRunKeepsItsIdAsItsLineChangesBitByBit() {
        fun edited(id: String, vararg places: At) = sourceRun(id, *places, sources = listOf("way/1"))
        build(23, listOf(run, edited("w1", westMiddle, westBottom)))
        val before = runId("w1")
        build(24, listOf(run, edited("w2", westTop, westMiddle, westBottom)))
        assertEquals(before, runId("w2"))
        // Covers about 60% of the second line, but only about 20% of the first.
        build(25, listOf(run, edited("w3", westTop, westMiddle, At(-320, 400, 1120))))
        assertEquals(before, runId("w3"))
    }

    @Test
    fun aRunRedrawnWithTheSameNameButAnotherLengthIsUncertain() {
        val shorter = listOf(westTop, westMiddle, At(-320, 400, 1120)) // Covers about 60% of the old line.
        val longer = listOf(westTop, westMiddle, westBottom, At(-20, -450, 900)) // The old line covers about 75% of it.
        for (places in listOf(shorter, longer)) {
            folder.toFile().deleteRecursively()
            build(23, listOf(run, west("w1")))
            val old = runId("West")
            build(24, listOf(run, sourceRun("w2", *places.toTypedArray(), name = "West", sources = listOf("way/2"))))
            val new = runId("West")
            assertNotEquals(old, new)
            val pair = section("Uncertain, so given a new ID").single()
            assertContains(pair, new)
            assertContains(pair, "It may be $old")
        }
    }

    @Test
    fun aRunWithANewWayAndUnderHalfTheLineIsNewAndNotUncertain() {
        build(23, listOf(run, west("w1")))
        val old = runId("West")
        // Covers about 40% of the old line.
        build(24, listOf(run, sourceRun("w2", westTop, At(-324, 600, 1180), name = "West", sources = listOf("way/2"))))
        assertContains(section("New").single(), runId("West"))
        assertContains(section("Gone").single(), old)
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
    }

    @Test
    fun aRunCutToUnderHalfIsUncertain() {
        build(23, listOf(run, west("w1")))
        val before = runId("West")
        build(24, listOf(run, sourceRun("w2", At(-248, 300, 1090), westBottom, name = "West", sources = listOf("way/1"))))
        assertNotEquals(before, runId("West"))
        assertContains(section("Uncertain, so given a new ID").single(), before)
    }

    @Test
    fun theSameSetOfWaysCountsForMoreThanALongerLine() {
        val split = At(-248, 300, 1090)
        val upper = sourceRun("u", westTop, westMiddle, split, name = "Upper", sources = listOf("way/1"))
        val lower = sourceRun("l", split, westBottom, name = "Lower", sources = listOf("way/1", "way/2"))
        build(23, listOf(run, upper, lower))
        val before = runId("Lower")
        val merged = sourceRun("m", westTop, westMiddle, split, westBottom, name = "M", sources = listOf("way/1", "way/2"))
        build(24, listOf(run, merged))
        assertEquals(before, runId("M"))
    }

    @Test
    fun aRunThatComesBackGetsItsOldId() {
        build(23, listOf(run, west("w1")))
        val before = runId("West")
        build(24, listOf(run))
        assertEquals(IdState.GONE, state(before))
        build(25, listOf(run))
        assertEquals(emptyList(), section("Gone"))
        build(26, listOf(run, west("w2")))

        assertEquals(before, runId("West"))
        assertContains(section("Back, with the ID it had before").single(), before)
        assertEquals(emptyList(), section("New"))
    }

    @Test
    fun aRunThatComesBackIsRecognisedByOpenSkiDatasId() {
        // It has no name or way, so nothing else can identify it.
        val onlyRelation =
            sourceRun("w1", westTop, westMiddle, westBottom, name = null, sources = listOf("relation/5"))
        build(23, listOf(run, onlyRelation))
        val before = runId(null)
        build(24, listOf(run))
        assertEquals(IdState.GONE, state(before))
        build(25, listOf(run, onlyRelation))

        assertEquals(before, runId(null))
        assertContains(section("Back, with the ID it had before").single(), before)
    }

    @Test
    fun anIdInUseIsMatchedBeforeOneThatIsGone() {
        val split = At(-248, 300, 1090)
        val upper = sourceRun("u", westTop, westMiddle, split, name = "Upper", sources = listOf("way/1"))
        val lower = sourceRun("l", split, westBottom, name = "Lower", sources = listOf("way/2"))
        build(23, listOf(run, upper, lower))
        val (gone, inUse) = runId("Upper") to runId("Lower")
        build(24, listOf(run, lower))

        // Covers all of both lines, and the one that is gone is longer.
        val merged = sourceRun(
            "m", westTop, westMiddle, split, westBottom, name = "Merged", sources = listOf("way/1", "way/2"),
        )
        build(25, listOf(run, merged))
        assertEquals(inUse, runId("Merged"))
        assertEquals(IdState.GONE, state(gone))
    }

    @Test
    fun aRunThatIsNowLeftOutIsGone() {
        build(23, listOf(run, west("w1")))
        val before = runId("West")
        val freeride = sourceRun("w2", westTop, westMiddle, westBottom, difficulty = "freeride", sources = listOf("way/1"))
        build(24, listOf(run, freeride))
        assertContains(section("Gone").single(), before)
    }

    @Test
    fun anIdThatIsTakenIsNeverGivenToADifferentRun() {
        build(23, listOf(run, west("w1")))
        val before = runId("West")
        build(24, listOf(run, west("w2")))
        build(25, listOf(run))

        // OpenSkiData's first ID comes back for a run somewhere else, while ours is gone.
        val elsewhere = sourceRun("w1", top, At(300, 800, 1200), name = "Elsewhere", sources = listOf("way/50"))
        build(26, listOf(run, elsewhere))
        assertEquals(ourId("run", "w1"), before)
        val given = runId("Elsewhere")
        assertNotEquals(before, given)
        assertEquals(IdState.GONE, state(before))

        // The result is the same each time, and the old ID still goes back to its own run.
        val files = files()
        build(26, listOf(run, elsewhere))
        assertEquals(files, files())
        build(27, listOf(run, elsewhere, west("w3")))
        assertEquals(listOf(before, given), listOf(runId("West"), runId("Elsewhere")))
    }

    @Test
    fun theOtherOfTwoLiftsSideBySideKeepsItsOwnId() {
        fun beside(id: String) = sourceLift(id, At(8, 0, 1000), At(8, 1000, 1300), name = "Twin", sources = listOf("way/8"))
        build(23, listOf(run), listOf(lift, beside("b1")))
        val (removed, other) = liftId("Lift") to liftId("Twin")
        build(24, listOf(run), listOf(beside("b2")))
        assertEquals(other, workspace.resort().lifts.single().id)
        assertContains(section("Gone").single(), removed)
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
    }

    @Test
    fun eachPartOfALiftKeepsItsId() {
        val station = At(0, 400, 1120)
        fun inParts(id: String): JsonObject {
            val parts = listOf(listOf(bottom, station), listOf(station, top))
            val lines = JsonArray(parts.map { part -> JsonArray(part.map { it.json }) })
            return sourceLift(id, name = "Lift", geometry = shape("MultiLineString", lines), sources = listOf("way/3"))
        }
        fun ids() = workspace.resort().lifts.associate { it.line to it.id }
        build(23, listOf(run), listOf(inParts("l1")))
        val before = ids()
        assertEquals(2, before.size)
        build(24, listOf(run), listOf(inParts("l2")))
        assertEquals(before, ids())
    }

    @Test
    fun aRunRedrawnWithNoNameOrAnotherNameIsUncertain() {
        for (name in listOf(null, "Other")) {
            val oldName = if (name == null) null else "West"
            folder.toFile().deleteRecursively()
            build(23, listOf(run, west("w1", oldName)))
            val old = runId(oldName)
            build(24, listOf(run, west("w2", name, way = 2)))
            val new = runId(name)

            assertNotEquals(old, new)
            val start = "starts at ${westTop.point.latitude}, ${westTop.point.longitude}"
            val expected = listOf("$new, ${name ?: "no name"}, $start. It may be $old, ${oldName ?: "no name"}, $start")
            assertEquals(expected, section("Uncertain, so given a new ID"))
            assertContains(section("New").single(), new)
            assertContains(section("Gone").single(), old)
            assertContains(workspace.output.joinToString("\n"), "1 new, 1 gone and 1 uncertain")

            // It is still listed after a later version, until someone settles it.
            build(25, listOf(run, west("w3", name, way = 2)))
            assertEquals(new, runId(name))
            assertEquals(expected, section("Uncertain, so given a new ID"))
        }
    }

    @Test
    fun aPairIsNoLongerUncertainOnceTheOldRunComesBack() {
        val (old, new) = uncertainPair()
        build(25, listOf(run, west("w1", null), west("w2", null, way = 2)))
        val ids = workspace.ids().entries.filter { it.state == IdState.IN_USE }.associate { it.ways to it.id }
        assertEquals(old, ids[listOf(1L)])
        assertEquals(new, ids[listOf(2L)])
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
    }

    @Test
    fun severalRunsThatFitTheSameNameAreUncertain() {
        fun east(id: String, way: Int) =
            sourceRun(id, At(-15, 1000, 1300), At(-395, 500, 1150), At(-15, 0, 1000), name = "West", sources = listOf("way/$way"))
        build(23, listOf(run, west("w1")))
        val old = runId("West")
        build(24, listOf(run, west("w2", way = 2), east("e2", way = 3)))
        assertTrue(workspace.resort().runs.none { it.id == old })
        assertEquals(2, section("Uncertain, so given a new ID").size)
    }

    @Test
    fun aRunThatCouldBeEitherOfTwoDoesNotTakeAGoneId() {
        fun near(id: String, east: Int, way: Int) = sourceRun(
            id, At(east - 20, 1000, 1300), At(east - 400, 500, 1150), At(east - 20, 0, 1000),
            name = "West", sources = listOf("way/$way"),
        )
        build(23, listOf(run, near("a", 0, 1), near("b", 4, 2), near("c", 8, 3)))
        build(24, listOf(run, near("a", 0, 1), near("b", 4, 2)))
        val saved = workspace.ids().entries.map { it.id }
        build(25, listOf(run, near("d", 2, 4)))
        assertFalse(runId("West") in saved)
        assertEquals(3, section("Uncertain, so given a new ID").size)
    }

    @Test
    fun runsAreNotMatchedWithLifts() {
        val straight = sourceRun("s", top, bottom, name = "Straight", sources = listOf("way/6"))
        build(23, listOf(run, straight))
        build(24, listOf(run), listOf(lift, sourceLift("s2", bottom, top, name = "Straight", sources = listOf("way/6"))))
        assertEquals(1, section("New").size)
        assertEquals(1, section("Gone").size)
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
    }

    @Test
    fun theFirstBuildDoesNotListEverythingAsNew() {
        build(23, listOf(run, west("w1")))
        assertContains(workspace.report(), "This is the first version of the source with a list of IDs")
        assertFalse("\nNew:" in workspace.report())
        assertContains(workspace.output.joinToString("\n"), "0 new, 0 gone and 0 uncertain")
        assertEquals(3, workspace.ids().entries.size)
    }

    @Test
    fun buildingAgainFromTheSameSourceChangesNothing() {
        // Only OpenSkiData's ID can identify this one.
        val onlyRelation = sourceRun("r", top, At(900, 900, 1250), name = null, sources = listOf("relation/5"))
        build(23, listOf(run, onlyRelation, west("w1", null), sourceRun("Old", top, At(300, 800, 1200))))
        build(24, listOf(run, onlyRelation, west("w2", null, way = 2)))
        val files = files()
        assertEquals(2, section("Gone").size)
        repeat(2) {
            build(24, listOf(west("w2", null, way = 2), onlyRelation, run))
            assertEquals(files, files())
        }
    }

    @Test
    fun usesTheDownloadTimesIfTheServerGaveNoDates() {
        fun record(downloaded: String) = DownloadedFile(downloaded, null).let {
            DownloadRecord(downloaded, mapOf(RUNS_FILE to it, LIFTS_FILE to it.copy(serverDate = "Monday")))
        }
        assertEquals(SourceVersion("one", "Monday"), record("one").version())
        assertNotEquals(record("one").version(), record("two").version())
    }

    /** Makes an uncertain pair, and returns its old and new IDs. */
    private fun uncertainPair(): Pair<String, String> {
        build(23, listOf(run, west("w1", null)))
        val old = runId(null)
        build(24, listOf(run, west("w2", null, way = 2)))
        return old to runId(null)
    }

    @Test
    fun sameAsGivesAnOldIdBack() {
        val (old, new) = uncertainPair()
        val sameAs = listOf(SameAs(old, new, same = true, "Redrawn from newer photos"))
        build(24, listOf(run, west("w2", null, way = 2)), sameAs = sameAs)
        assertEquals(old, runId(null))
        assertEquals(IdState.REPLACED, state(new))
        for (title in listOf("New", "Gone", "Uncertain, so given a new ID")) assertEquals(emptyList(), section(title))
        assertContains(workspace.report(), "Kept: 3")

        val files = files()
        build(24, listOf(run, west("w2", null, way = 2)), sameAs = sameAs)
        assertEquals(files, files())
        build(24, listOf(run, west("w2", null, way = 2)))
        assertEquals(files, files())

        // The new ID isn't used again, even for the OpenSkiData ID it was made from.
        val edited = west("w3", null, way = 2)
        build(25, listOf(run, edited), sameAs = sameAs)
        val elsewhere = sourceRun("w2", top, At(300, 800, 1200), name = "Elsewhere", sources = listOf("way/50"))
        build(26, listOf(run, edited, elsewhere), sameAs = sameAs)
        assertNotEquals(new, runId("Elsewhere"))
        assertNotEquals(old, runId("Elsewhere"))
        assertEquals(IdState.REPLACED, state(new))
        assertEquals(old, runId(null))
    }

    @Test
    fun sameAsWorksForAPairThatWasNotListedAndInALaterVersion() {
        val moved = sourceRun("m", top, At(900, 900, 1250), At(900, 100, 1050), name = "Moved", sources = listOf("way/70"))
        build(23, listOf(run, west("w1")))
        val old = runId("West")
        build(24, listOf(run, moved))
        val new = runId("Moved")
        assertEquals(emptyList(), section("Uncertain, so given a new ID"))
        build(25, listOf(run, moved), sameAs = listOf(SameAs(old, new, same = true, "It moved")))
        assertEquals(old, runId("Moved"))
        for (title in listOf("New", "Gone", "Back, with the ID it had before")) assertEquals(emptyList(), section(title))
    }

    @Test
    fun anIdGivenBackLaterIsReportedAsKept() {
        val (old, new) = uncertainPair()
        val runs = listOf(run, west("w2", null, way = 2))
        build(25, runs)
        build(25, runs, sameAs = listOf(SameAs(old, new, same = true, "Redrawn from newer photos")))
        assertEquals(old, runId(null))
        assertContains(workspace.report(), "Kept: 3")
        for (title in listOf("New", "Gone", "Back, with the ID it had before")) assertEquals(emptyList(), section(title))
    }

    @Test
    fun sameAsDismissesAPair() {
        val (old, new) = uncertainPair()
        val sameAs = listOf(SameAs(old, new, same = false, "A different run"))
        repeat(2) {
            build(24, listOf(run, west("w2", null, way = 2)), sameAs = sameAs)
            assertEquals(new, runId(null))
            assertEquals(IdState.GONE, state(old))
            assertEquals(emptyList(), section("Uncertain, so given a new ID"))
        }
    }

    @Test
    fun sameAsCanNameAnIdFromTheSameBuildWithTheSameResultAsBuildingTwice() {
        for (same in listOf(true, false)) {
            folder.toFile().deleteRecursively()
            build(23, listOf(run, west("w1", null)))
            val before = files()
            val old = runId(null)
            val runs = listOf(run, west("w2", null, way = 2))
            build(24, runs)
            val new = runId(null)
            val sameAs = listOf(SameAs(old, new, same, "Compared on a map"))
            build(24, runs, sameAs = sameAs)
            val builtTwice = files()

            for ((name, text) in before) folder.resolve(name).writeText(checkNotNull(text))
            build(24, runs, sameAs = sameAs)
            assertEquals(builtTwice, files())
            assertEquals(if (same) old else new, runId(null))
            assertEquals(emptyList(), section("Uncertain, so given a new ID"))
        }
    }

    @Test
    fun sameAsCannotNameAnIdThatIsNeitherInTheListNorInTheBuild() {
        build(23, listOf(run, west("w1", null)))
        val old = runId(null)
        build(24, listOf(run, west("w2", null, way = 2)))
        val new = runId(null)
        folder.toFile().deleteRecursively()
        build(23, listOf(run, west("w1", null)))
        // The source has changed again, so the new run has another ID.
        assertFails(
            "$new isn't in ids.json, and this build didn't give it out",
            25, listOf(run, west("w3", null, way = 2)), sameAs = listOf(SameAs(old, new, true, "x")),
        )
    }

    @Test
    fun explainsMistakesInSameAs() {
        val (old, new) = uncertainPair()
        val runs = listOf(run, west("w2", null, way = 2))
        fun fails(message: String, vararg sameAs: SameAs) = assertFails(message, 24, runs, sameAs = sameAs.toList())

        fails("run-000000000000 isn't in ids.json", SameAs("run-000000000000", new, true, "x"))
        fails("run-000000000000 isn't in ids.json", SameAs(old, "run-000000000000", false, "x"))
        fails("one is a run and the other a lift", SameAs(old, liftId("Lift"), true, "x"))
        fails("${runId("Run")} is in use by something else", SameAs(runId("Run"), new, true, "x"))
        fails("every sameAs needs a reason", SameAs(old, new, true, " "))
        fails("must be different", SameAs(old, old, true, "x"))
        // Once it is replaced, the new ID can't be given away again.
        fails("$new has already been replaced by $old", SameAs(old, new, true, "x"), SameAs(new, old, true, "x"))
    }

    @Test
    fun sameAsCannotGiveAwayAnIdThatIsStillInUseToARunThatIsGone() {
        build(23, listOf(run, west("w1")))
        val gone = runId("West")
        build(24, listOf(run))
        val inUse = runId("Run")
        assertFails(
            "sameAs for $inUse and $gone: $inUse is in use by something else",
            sameAs = listOf(SameAs(inUse, gone, same = true, "x")),
        )
    }

    @Test
    fun aMissingListIsMadeOnlyIfNoIdWouldChange() {
        build(23, listOf(run, west("w1")))
        val ids = files().getValue(IDS_FILE)
        val list = folder.resolve(IDS_FILE)
        list.deleteExisting()
        build(23, listOf(run, west("w1")))
        assertEquals(ids, list.readText())

        list.deleteExisting()
        assertFails("npm run get-data", runs = listOf(run, west("w2")))
        assertFalse(list.exists())
    }

    @Test
    fun aListThatCannotBeUsedFailsTheResort() {
        build(23, listOf(run, west("w1")))
        val list = folder.resolve(IDS_FILE)
        val good = list.readText()
        val entry = good.lines().single { it.startsWith("{\"id\":\"${runId("West")}\"") }.removeSuffix(",")
        val sameSource = entry.replace(runId("West"), "run-000000000000")
        for ((text, message) in listOf(
            "" to "is damaged",
            good.take(good.length / 2) to "is damaged",
            good.replace("\"formatVersion\":1", "\"formatVersion\":2") to "unknown format version, 2",
            good.replace("\"formatVersion\":1,\n", "") to "is damaged",
            good.replace("\"in use\"", "\"lost\"") to "is damaged",
            good.replace(entry, "$entry,\n$entry") to "is damaged",
            good.replace(entry, "$entry,\n$sameSource") to "is damaged",
            good.replace(runId("West"), "run-000000000000") to "IDs that aren't in ids.json: ${runId("West")}",
        )) {
            assertNotEquals(good, text)
            list.writeText(text)
            assertFails(message, runs = listOf(run, west("w1")))
        }
        list.writeText(good)
        folder.resolve(RESORT_FILE).writeText("{}")
        assertFails("$RESORT_FILE is damaged")
    }

    @Test
    fun aBuildStoppedBetweenItsFilesIsPutRightByTheNext() {
        build(23, listOf(run, west("w1")))
        val old = files()
        build(24, listOf(run, west("w1"), sourceRun("Extra", top, At(300, 800, 1200))))
        val finished = files()
        for (name in listOf(RESORT_FILE, REPORT_FILE)) folder.resolve(name).writeText(old.getValue(name)!!)
        build(24, listOf(run, west("w1"), sourceRun("Extra", top, At(300, 800, 1200))))
        assertEquals(finished, files())
    }

    @Test
    fun theListIsReplacedBeforeTheResortFile() {
        build(23, listOf(run))
        val resortFile = folder.resolve(RESORT_FILE)
        // A folder with something in it can't be replaced, so the build stops there.
        workspace.onPrint = {
            if (it == "test: checking") {
                resortFile.deleteExisting()
                resortFile.createDirectory().resolve("file").writeText("")
            }
        }
        assertEquals(1, tryBuild(24, listOf(run, west("w1")), listOf(lift), emptyList()))
        assertContains(workspace.output.joinToString("\n"), "Its files can't be written")
        assertTrue(workspace.ids().entries.any { it.name == "West" })
    }

    @Test
    fun namesCannotAddLinesToTheListOrTheReport() {
        build(23, listOf(run))
        build(24, listOf(run, west("w1", "../../x\n\u001b[2J")))
        assertContains(section("New").single(), "../../x  [2J")
        assertEquals(3, folder.resolve(IDS_FILE).readText().lines().count { it.startsWith("{\"id\":") })
    }

    @Test
    fun measuresHowMuchOfALineIsCovered() {
        fun points(vararg places: At) = places.map { it.point }
        fun check(expected: Number, line: List<skimapper.core.Point>, other: List<skimapper.core.Point>) {
            val actual = covered(line, other)
            assertTrue(abs(actual - expected.toDouble()) < 0.5, "Expected $expected but got $actual")
        }
        val long = points(At(0, 0), At(0, 1000))
        check(1000, long, long)
        check(1000, long, points(At(19, 1000), At(19, 0)))
        check(0, long, points(At(21, 0), At(21, 1000)))
        // 20 metres further than the end of the other line.
        check(420, long, points(At(0, 0), At(0, 400)))
        // Two parts, which overlap each other.
        check(520, long, points(At(0, 0), At(0, 300), At(0, 200), At(0, 500)))
        // A quarter of 40 metres is 10, and a quarter of 12 metres is less than the smallest limit, 5.
        check(40, points(At(0, 0), At(0, 40)), points(At(9, 0), At(9, 40)))
        check(0, points(At(0, 0), At(0, 40)), points(At(11, 0), At(11, 40)))
        check(12, points(At(0, 0), At(0, 12)), points(At(4, 0), At(4, 12)))
        check(0, points(At(0, 0), At(0, 12)), points(At(6, 0), At(6, 12)))
        assertTrue(metresBetween(long[0], long[1]) in 999.0..1001.0)
    }
}
