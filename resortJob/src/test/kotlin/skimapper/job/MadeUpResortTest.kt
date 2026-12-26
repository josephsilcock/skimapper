package skimapper.job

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
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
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

    private fun startFrom(version: String) {
        for (name in results) folder.resolve(name).toFile().delete()
        example.resolve("$version/$IDS_FILE").copyTo(folder.resolve(IDS_FILE))
    }

    private fun settle(pair: Pair<IdEntry, IdEntry>, same: Boolean) {
        val (old, new) = pair
        val entry = """"sameAs": [{ "old": "${old.id}", "new": "${new.id}", "same": $same, "reason": "Compared on a map" }],"""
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
    fun theExampleRouteUsesALiftAndARun() {
        val steps = assertNotNull(RouteFinder(later).find(later.route)).map { it.kind }
        assertContains(steps, StepKind.LIFT)
        assertContains(steps, StepKind.RUN)
    }

    @Test
    fun theListHoldsTheIdsInTheResortFileWithOneEntryPerLine() {
        val inUse = laterIds.entries.filter { it.state == IdState.IN_USE }.map { it.id }
        assertEquals((later.runs.map { it.id } + later.lifts.map { it.id }).toSet(), inUse.toSet())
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
            settle(pair, same)
            build("later")
            assertContains(workspace.report(ID), "Uncertain, so given a new ID: 0\n")
            val ids = workspace.resort(ID).runs.map { it.id }
            assertEquals(same, pair.first.id in ids)
            assertEquals(!same, pair.second.id in ids)
        }
    }

    @Test
    fun runsFromAPublishThatWasUndoneGetTheirIdsBackAndNothingElseDoes() {
        val added = later.runs.map { it.id } - earlier.runs.map { it.id }.toSet()
        assertTrue(added.isNotEmpty())
        startFrom("undone")
        build("later")
        assertEquals(later.runs, workspace.resort(ID).runs)
        assertEquals(later.lifts, workspace.resort(ID).lifts)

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
