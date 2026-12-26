package skimapper.job

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the job tells the publish workflow about each resort, and when it still fails. */
class OutcomeTest {
    private val workspace = Workspace()
    private val file = workspace.data.resolve("outcomes.json")
    private val bottom = At(0, 0, 1000)
    private val top = At(0, 1000, 1300)
    private val middle = At(400, 500, 1150)
    private val lift = sourceLift("Lift", bottom, top)
    private val run = sourceRun("Run", top, middle, bottom, difficulty = "intermediate")

    private fun outcomes() = Json.decodeFromString<Map<String, Outcome>>(file.readText())
    private fun build(vararg options: String) = workspace.run("build", "--results", "$file", *options)

    /** Two resorts from the same source, of which `bad` has no route to its end. */
    private fun goodAndBad() {
        workspace.sources(listOf(run), listOf(lift))
        workspace.settings("good", bottom, middle)
        workspace.settings("bad", middle, At(900, 900))
    }

    @Test
    fun oneResortThatFailsIsOnlyAnErrorIfItIsNotHeldBack() {
        goodAndBad()
        assertEquals(1, build())
        assertContains(workspace.output.last(), "Not built: bad")
        assertEquals(0, build("--hold-back"), workspace.output.joinToString("\n"))

        val (bad, good) = outcomes().let { it.getValue("bad") to it.getValue("good") }
        assertNull(good.failure)
        assertEquals(workspace.report("good"), good.report)
        assertFalse(assertNotNull(bad.failure).isFault)
        // The publish workflow reads this.
        assertContains(file.readText(), "\"bad\":{\"failure\":{\"message\":\"The settings use the point")
        assertFalse(workspace.data.resolve("bad").resolve(RESORT_FILE).exists())
    }

    @Test
    fun aBuildIsComparedWithTheLastOneEvenIfItsChecksFail() {
        workspace.sources(listOf(run), listOf(lift))
        workspace.settings("test", bottom, middle)
        assertEquals(0, build())
        assertEquals(emptyList(), outcomes().getValue("test").findings)
        val before = workspace.data.resolve("test/$RESORT_FILE").readText()

        val easier = sourceRun("Run", top, middle, bottom, difficulty = "easy")
        workspace.sources(listOf(easier), listOf(lift))
        assertEquals(0, build())
        assertEquals(listOf("Runs became easier"), outcomes().getValue("test").findings.map { it.problem })

        workspace.data.resolve("test/$RESORT_FILE").writeText(before)
        val alone = List(3) { sourceRun("Alone $it", At(900, 900 - it * 100, 1300), At(1300, 900 - it * 100, 1200)) }
        workspace.sources(listOf(easier) + alone, listOf(lift))
        assertEquals(0, build("--hold-back"))
        val outcome = outcomes().getValue("test")
        assertContains(assertNotNull(outcome.failure).message, "The resort doesn't join up")
        assertContains(outcome.findings.map { it.problem }, "Runs became easier")
        assertContains(assertNotNull(outcome.report), "Alone 0")
        assertEquals(before, workspace.data.resolve("test/$RESORT_FILE").readText())
    }

    @Test
    fun anUnknownStatusStopsEveryResortEvenIfItIsHeldBack() {
        val far = listOf(At(10_000, 0, 1000), At(10_400, 500, 1150), At(10_000, 1000, 1300))
        fun farRun(status: String) = sourceRun("Far run", far[2], far[1], far[0], status = status)
        fun farLift(status: String) = sourceLift("Far lift", far[0], far[2], status = status)
        workspace.settings("near", bottom, middle)
        workspace.settings("far", far[0], far[1], west = 9500)
        workspace.sources(listOf(run, farRun("operating")), listOf(lift, farLift("operating")))
        assertEquals(0, build("--hold-back"), workspace.output.joinToString("\n"))
        fun files() = listOf("near", "far").flatMap { id ->
            listOf(IDS_FILE, RESORT_FILE, REPORT_FILE).map { workspace.data.resolve(id).resolve(it).readText() }
        }
        val before = files()

        // This would change the files of the resort whose statuses are all known.
        val renamed = sourceRun("Run", top, middle, bottom, name = "Renamed", difficulty = "intermediate")
        for ((runs, lifts, name) in listOf(
            Triple(listOf(renamed, farRun("broken")), listOf(lift, farLift("operating")), RUNS_FILE),
            Triple(listOf(renamed, farRun("operating")), listOf(lift, farLift("broken")), LIFTS_FILE),
        )) {
            workspace.sources(runs, lifts)
            file.deleteIfExists()
            assertEquals(1, build("--hold-back"))
            assertEquals("$name isn't as expected, at feature 2: status is broken, which isn't known", workspace.output.last())
            assertFalse(file.exists())
            assertEquals(before, files())
        }
    }

    @Test
    fun closuresCountAsRemovals() {
        val twin = sourceLift("Twin", bottom, top)
        fun others(closed: Int) = List(4) {
            val status = if (it < closed) "abandoned" else "operating"
            sourceRun("Other $it", top, At(-100 * (it + 1), 500, 1150), bottom, status = status)
        }
        fun problems(closed: Int, lift: JsonObject = twin): List<String> {
            workspace.sources(listOf(run) + others(closed), listOf(this.lift, lift))
            assertEquals(0, build("--hold-back"), workspace.output.joinToString("\n"))
            val outcome = outcomes().getValue("test")
            assertNull(outcome.failure)
            return outcome.findings.map { it.problem }
        }
        workspace.settings("test", bottom, middle)
        problems(closed = 0)
        val everything = workspace.resort()

        assertEquals(emptyList(), problems(closed = 1))
        assertFalse(workspace.resort().runs.any { it.name == "Other 0" })
        assertEquals(emptyList(), problems(closed = 0))
        assertEquals(everything, workspace.resort())

        assertEquals(listOf("3 runs were removed. The limit is 2"), problems(closed = 3))
        problems(closed = 0)
        assertEquals(listOf("Lifts were removed"), problems(closed = 0, sourceLift("Twin", bottom, top, status = "disused")))
    }

    @Test
    fun aFaultIsAlwaysAnError() {
        goodAndBad()
        assertEquals(0, build("--hold-back"))
        val ids = workspace.data.resolve("good/$IDS_FILE")
        val list = ids.readText()
        for (damage in listOf({ ids.writeText("{") }, { ids.writeText(list.lines().filter { "\"id\":\"run-" !in it }.joinToString("\n").replace("},\n]", "}\n]")) })) {
            damage()
            assertEquals(1, build("--hold-back"))
            assertContains(workspace.output.last(), "Not built: good")
            assertTrue(outcomes().getValue("good").failure!!.isFault)
        }
        ids.writeText(list)
        workspace.source.resolve(RUNS_FILE).writeText("""{"type":"FeatureCollection","features":[""" + "\n")
        file.deleteIfExists()
        assertEquals(1, build("--hold-back"))
        assertFalse(file.exists())
    }

    @Test
    fun aFileThatCannotBeUsedIsAFault() {
        goodAndBad()
        assertEquals(0, build("--hold-back"))
        val resort = workspace.data.resolve("good/$RESORT_FILE")
        val text = resort.readText()
        resort.writeText("{")
        assertEquals(1, build("--hold-back"))
        assertFault("is damaged, so its IDs can't be checked")

        resort.writeText(text)
        // The build can't write a file where there is a folder.
        workspace.data.resolve("good/$RESORT_FILE.part").createDirectories()
        assertEquals(1, build("--hold-back"))
        assertFault("Its files can't be written")
    }

    @Test
    fun aPackageThatCannotBeWrittenIsAFault() {
        workspace.resortInTrialArea("good")
        workspace.baseMap("good")
        // The packages go in a folder with this name.
        workspace.data.resolve(".packages").writeText("")
        assertEquals(1, workspace.run("package", "--results", "$file", "--hold-back"))
        assertFault("A file can't be read or written")
    }

    private fun assertFault(message: String) {
        val failure = assertNotNull(outcomes().getValue("good").failure)
        assertContains(failure.message, message)
        assertTrue(failure.isFault)
    }

    @Test
    fun aPackageThatCannotBeMadeIsHeldBackToo() {
        workspace.resortInTrialArea("good")
        workspace.resortInTrialArea("bad", runName = "Гора")
        for (id in listOf("good", "bad")) workspace.baseMap(id)
        fun make(vararg options: String) = workspace.run("package", "--results", "$file", *options)
        assertEquals(1, make())
        assertEquals(0, make("--hold-back"), workspace.output.joinToString("\n"))
        assertNull(outcomes().getValue("good").failure)
        assertContains(assertNotNull(outcomes().getValue("bad").failure).message, "The map can't draw every character")
        assertFalse(workspace.packaged("bad").exists())
    }

    @Test
    fun aResortThatHasNotBeenPublishedYetDoesNotStopTheOthers() {
        workspace.resortInTrialArea("good")
        workspace.baseMap("good")
        workspace.settings("only-settings", bottom, middle)
        workspace.resortInTrialArea("no-base-map")
        assertEquals(0, workspace.run("package", "--results", "$file", "--hold-back"), workspace.output.joinToString("\n"))
        assertNull(outcomes().getValue("good").failure)
        assertTrue(workspace.packaged("good").exists())
        for ((id, message) in mapOf("only-settings" to RESORT_FILE, "no-base-map" to "There is no base map")) {
            val failure = assertNotNull(outcomes().getValue(id).failure)
            assertContains(failure.message, message)
            assertFalse(failure.isFault)
        }
    }

    @Test
    fun holdingBackNeedsSomewhereToSaySo() {
        goodAndBad()
        assertEquals(1, workspace.run("build", "--hold-back"))
        assertContains(workspace.output.single(), "Usage:")
    }
}
