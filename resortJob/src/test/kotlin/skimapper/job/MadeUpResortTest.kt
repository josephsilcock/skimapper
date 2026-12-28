package skimapper.job

import skimapper.core.Difficulty
import skimapper.core.ResortFile
import skimapper.core.RouteFinder
import skimapper.core.StepKind
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val ID = "made-up"

/**
 * Builds the resort in `src/test/made-up-resort`, which the server's tests read too. `earlier` and `later` each have the
 * source and what the job makes from it. `undone` has the list that the server starts from once `later` was published and
 * undone.
 */
class MadeUpResortTest {
    private val example = Path(checkNotNull(System.getenv("MADE_UP_RESORT")) { "MADE_UP_RESORT isn't set" })
    private val workspace = Workspace()
    private val folder = workspace.data.resolve(ID).createDirectories()
    private val results = listOf(IDS_FILE, RESORT_FILE, REPORT_FILE)

    private val earlier by lazy { resort("earlier") }
    private val later by lazy { resort("later") }
    private val freeride by lazy { assertNotNull(later.freeride) }
    private val laterIds by lazy { list("later") }

    init {
        example.resolve("settings.json").copyTo(folder.resolve("settings.json"))
    }

    private fun resort(version: String) = ResortFile.decode(example.resolve("$version/$RESORT_FILE").readBytes())
    private fun list(version: String) = assertNotNull(IdList.read(example.resolve("$version/$IDS_FILE")))

    private fun source(version: String) {
        workspace.source.createDirectories()
        for (name in listOf(RUNS_FILE, LIFTS_FILE, "downloads.json")) {
            example.resolve(version).resolve(name).copyTo(workspace.source.resolve(name), overwrite = true)
        }
    }

    private fun build(version: String) {
        source(version)
        assertEquals(0, workspace.run("build", ID), workspace.output.joinToString("\n"))
    }

    private fun startFrom(version: String) = startFrom(list(version))

    private fun startFrom(list: IdList) {
        for (name in results) folder.resolve(name).toFile().delete()
        folder.resolve(IDS_FILE).writeText(list.encode())
    }

    /** The list that the server starts from once [published] was published after `earlier` and undone. */
    private fun undo(published: IdList): IdList {
        val before = list("earlier")
        val ids = before.entries.map { it.id }
        val added = published.entries.filter { it.id !in ids }.map {
            it.copy(state = if (it.state == IdState.REPLACED) it.state else IdState.GONE, before = null)
        }
        return before.copy(entries = (before.entries + added).sortedBy { it.id })
    }

    private fun settle(vararg pairs: Pair<IdEntry, IdEntry>, same: Boolean) {
        val entries = pairs.joinToString { (old, new) ->
            """{ "old": "${old.id}", "new": "${new.id}", "same": $same, "reason": "Compared on a map" }"""
        }
        val entry = """"sameAs": [$entries],"""
        folder.resolve("settings.json").writeText(example.resolve("settings.json").readText().replaceFirst("{", "{ $entry"))
    }

    @Test
    fun givesExactlyTheCommittedFiles() {
        val actual = Path("build/made-up-resort")
        for (version in listOf("earlier", "later")) {
            build(version)
            for (name in results) folder.resolve(name).copyTo(actual.resolve(version).createDirectories().resolve(name), overwrite = true)
        }
        for (version in listOf("earlier", "later")) {
            for (name in results) {
                assertEquals(
                    example.resolve(version).resolve(name).readText(), actual.resolve(version).resolve(name).readText(),
                    "$version/$name has changed. If that is right, copy it from resortJob/build/made-up-resort",
                )
            }
        }
    }

    @Test
    fun givesTheCommittedOutcomeToThePublishWorkflow() {
        build("earlier")
        // As if every run had been harder in the version that is live.
        val harder = earlier.copy(runs = earlier.runs.map { it.copy(difficulty = Difficulty.EXPERT) })
        folder.resolve(RESORT_FILE).writeBytes(harder.encode())
        source("later")
        val actual = Path("build/made-up-resort/later").createDirectories().resolve("outcomes.json")
        assertEquals(0, workspace.run("build", ID, "--results", "$actual"), workspace.output.joinToString("\n"))
        assertEquals(
            example.resolve("later/outcomes.json").readText(), actual.readText(),
            "later/outcomes.json has changed. If that is right, copy it from resortJob/build/made-up-resort",
        )
    }

    @Test
    fun hasEveryKindOfRunAndLiftThatIsHardToRecognise() {
        fun near(a: List<skimapper.core.Point>, b: List<skimapper.core.Point>) = covered(a, b) > 900
        val entries = laterIds.entries.filter { it.state == IdState.IN_USE }
        for (kind in listOf("run", "lift")) {
            val lines = entries.filter { it.kind == kind }.map { it.line }
            assertTrue(lines.any { a -> lines.any { b -> a !== b && near(a, b) } }, "No ${kind}s are side by side")
        }
        assertTrue(entries.groupBy { it.ways }.any { it.value.size > 1 }, "No runs share a way")
        assertTrue(later.runs.any { it.name == null })
        assertTrue(laterIds.gone.isNotEmpty())
        assertEquals(1, laterIds.uncertain.size)
    }

    @Test
    fun hasEveryKindOfFreerideRun() {
        fun freeride(name: String) = freeride.runs.single { it.name == name }
        assertContains(earlier.runs.map { it.id }, freeride("Old Path").id)
        assertContains(freeride("Itinéraire du Renard").id, "run-")
        val end = freeride("Couloir").line.last()
        val link = freeride.walkingLinks.first { end in it.line }.line.single { it != end }
        assertTrue(later.runs.any { link in it.line.drop(1).dropLast(1) }, "It doesn't join a run part way along")
    }

    @Test
    fun freerideRunsChangeNothingElseInTheFile() {
        startFrom("earlier")
        source("later")
        val runs = workspace.source.resolve(RUNS_FILE)
        val (freerideLines, others) = runs.readLines().partition { "\"freeride\"" in it || "Itinéraire" in it }
        assertEquals(freeride.runs.size, freerideLines.size)
        val text = others.joinToString("\n") + "\n"
        runs.writeText(text.replace(",\n]}", "\n]}"))
        assertEquals(0, workspace.run("build", ID), workspace.output.joinToString("\n"))

        val bytes = folder.resolve(RESORT_FILE).readText()
        assertFalse("freeride" in bytes)
        val whole = example.resolve("later/$RESORT_FILE").readText()
        assertEquals(bytes, whole.substringBefore(",\"freeride\":") + "}")
    }

    @Test
    fun theExampleRouteUsesALiftAndARun() {
        val steps = assertNotNull(RouteFinder(later).find(later.route)).map { it.kind }
        assertContains(steps, StepKind.LIFT)
        assertContains(steps, StepKind.RUN)
    }

    @Test
    fun theListHoldsTheIdsInTheResortFileWithOneEntryPerLine() {
        val inUse = laterIds.entries.filter { it.state == IdState.IN_USE }.map { it.id }
        assertEquals((later.runs.map { it.id } + later.lifts.map { it.id } + freeride.runs.map { it.id }).toSet(), inUse.toSet())
        val lines = example.resolve("later/$IDS_FILE").readLines()
        assertEquals(laterIds.entries.size, lines.count { it.startsWith("{\"id\":") })
    }

    @Test
    fun everyRunAndLiftIsRecognisedWhenOpenSkiDatasIdsChange() {
        for (difference in listOf("a", "b", "c")) {
            val updated = withNewSourceIds(difference) { it }
            assertEquals(laterIds.entries.map { it.id }, updated.entries.map { it.id })
            for (entry in laterIds.entries.filter { it.state == IdState.IN_USE }) {
                assertEquals(newSource(entry, difference), updated.entries.single { it.id == entry.id }.source, entry.id)
            }
        }
    }

    @Test
    fun noRunOrLiftGetsAnothersIdWhenItsWaysChangeToo() {
        val updated = withNewSourceIds("a") { ways -> ways.map { it + 1_000_000_000_000 } }
        val bySource = updated.entries.filter { it.state == IdState.IN_USE }.associateBy { it.source }
        var kept = 0
        for (entry in laterIds.entries.filter { it.state == IdState.IN_USE }) {
            val given = bySource.getValue(newSource(entry, "a")).id
            if (given == entry.id) kept++ else assertTrue(laterIds.entries.none { it.id == given }, entry.id)
        }
        assertTrue(kept > 0)
    }

    private fun newSource(entry: IdEntry, difference: String) = ourId("source", difference + entry.source)

    /** Returns the list after a build in which every OpenSkiData ID has changed. */
    private fun withNewSourceIds(difference: String, ways: (List<Long>) -> List<Long>): IdList {
        val found = laterIds.entries.filter { it.state == IdState.IN_USE }.map {
            FoundLine(it.kind, newSource(it, difference), it.name, ways(it.ways), it.line)
        }
        return updateIds(laterIds, found, SourceVersion("later", "later"), emptyList())
    }

    @Test
    fun theUncertainPairCanBeSettledWithoutKeepingTheBuildThatFoundIt() {
        val pair = laterIds.uncertain.single()
        for (same in listOf(true, false)) {
            startFrom("earlier")
            settle(pair, same = same)
            build("later")
            assertContains(workspace.report(ID), "Uncertain, so given a new ID: 0\n")
            val ids = workspace.resort(ID).runs.map { it.id }
            assertEquals(same, pair.first.id in ids)
            assertEquals(!same, pair.second.id in ids)
        }
    }

    @Test
    fun aWrongMatchCanBeCorrectedOnceItsPublishIsUndone() {
        assertEquals(list("undone"), undo(laterIds))
        val pair = laterIds.uncertain.single()
        startFrom("earlier")
        settle(pair, same = false)
        build("later")

        startFrom(undo(workspace.ids(ID)))
        settle(pair, same = true)
        build("later")
        assertGotItsOldIdBack(pair)
        assertEquals(IdState.REPLACED, workspace.ids(ID).entries.single { it.id == pair.second.id }.state)
    }

    @Test
    fun aRightMatchCanBeSettledAgainOnceItsPublishIsUndone() {
        val pair = laterIds.uncertain.single()
        startFrom("earlier")
        settle(pair, same = true)
        build("later")
        val undone = undo(workspace.ids(ID))

        startFrom(undone)
        build("later")
        val nextPair = workspace.ids(ID).uncertain.single()
        assertEquals(pair.first.id, nextPair.first.id)
        assertNotEquals(pair.second.id, nextPair.second.id)

        startFrom(undone)
        settle(pair, nextPair, same = true)
        build("later")
        assertGotItsOldIdBack(pair)
    }

    private fun assertGotItsOldIdBack(pair: Pair<IdEntry, IdEntry>) {
        val ids = workspace.ids(ID)
        assertEquals(pair.first.id, ids.idOf("run", pair.second.source))
        assertEquals(emptyList(), ids.uncertain)
        assertContains(workspace.report(ID), "Uncertain, so given a new ID: 0\n")
    }

    @Test
    fun runsFromAPublishThatWasUndoneGetTheirIdsBackAndNothingElseDoes() {
        val added = later.runs.map { it.id } + freeride.runs.map { it.id } - earlier.runs.map { it.id }.toSet()
        assertTrue(added.isNotEmpty())
        startFrom("undone")
        build("later")
        assertEquals(later.runs, workspace.resort(ID).runs)
        assertEquals(later.lifts, workspace.resort(ID).lifts)
        assertEquals(freeride, workspace.resort(ID).freeride)

        // The same OpenSkiData IDs, but the added runs are now other runs, somewhere else.
        startFrom("undone")
        val sources = added.map { id -> laterIds.entries.single { it.id == id }.source }
        val found = laterIds.entries.filter { it.state == IdState.IN_USE }.map {
            FoundLine(it.kind, it.source, it.name, it.ways, it.line)
        }
        val others = sources.mapIndexed { index, _ ->
            FoundLine("run", "other $index", "Other $index", listOf(900L + index), listOf(At(2000, 0).point, At(2000 + index, 900).point))
        }
        val updated = updateIds(list("undone"), found.filter { it.source !in sources } + others, SourceVersion("x", "x"), emptyList())
        for (id in added) assertEquals(IdState.GONE, updated.entries.single { it.id == id }.state)
        for (other in others) assertTrue(updated.idOf("run", other.source) !in added)
    }
}
