package skimapper.job

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.text.Normalizer
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Builds a made-up resort where the names of some runs and lifts say that they are closed. */
class ClosedNamesTest {
    private val workspace = Workspace()
    private val bottom = At(0, 0, 1000)
    private val top = At(0, 1000, 1300)
    private val middle = At(400, 500, 1150)
    private val lift = sourceLift("Lift", bottom, top)
    private val run = sourceRun("Run", top, middle, bottom)

    private fun run(id: String, name: String?, status: String = "operating") =
        sourceRun(id, top, At(-400, 500, 1150), bottom, name = name, status = status)

    private fun lift(id: String, name: String?, status: String = "operating") =
        sourceLift(id, bottom, top, name = name, status = status)

    /** Builds [runs] and [lifts] as well as one of each that is open, and returns what happened. */
    private fun build(runs: List<JsonObject>, lifts: List<JsonObject> = emptyList(), day: Int = 24): Outcome {
        val results = workspace.data.resolve("outcomes.json")
        workspace.sources(listOf(run) + runs, listOf(lift) + lifts, day)
        workspace.settings("test", bottom, middle)
        val exitCode = workspace.run("build", "test", "--results", "$results", "--hold-back")
        assertEquals(0, exitCode, workspace.output.joinToString("\n"))
        val outcome = Json.decodeFromString<Map<String, Outcome>>(results.readText()).getValue("test")
        assertNull(outcome.failure)
        return outcome
    }

    /** Builds a run and a lift with each of these [names], and returns the names of the runs and lifts that are kept. */
    private fun kept(names: List<String?>): Pair<List<String?>, List<String?>> {
        build(names.mapIndexed { index, name -> run("r$index", name) }, names.mapIndexed { index, name -> lift("l$index", name) })
        val resort = workspace.resort()
        return (resort.runs.map { it.name } - "Run") to (resort.lifts.map { it.name } - "Lift")
    }

    private fun assertLeavesOut(names: List<String>) {
        assertEquals(emptyList<String?>() to emptyList(), kept(names))
        val report = workspace.report()
        assertContains(report, "  runs whose name says they are closed: ${names.size}\n")
        assertContains(report, "  lifts whose name says they are closed: ${names.size}\n")
        assertContains(report, "Left out because their name says they are closed: ${names.size * 2}\n")
    }

    @Test
    fun leavesOutEveryWordInAnyCapitalsAndBrackets() {
        val words = listOf(
            "closed", "abandoned", "Abandonded", "disused", "inactive", "decommissioned", "out of service",
            "fermé", "fermée", "fermés", "fermées", "abandonné", "abandonnée", "abandonnés", "abandonnées",
            "stillgelegt", "stillgelegte", "stillgelegter", "geschlossen", "geschlossene", "außer Betrieb", "ausser Betrieb", "AUẞER BETRIEB",
            "chiuso", "chiusa", "chiusi", "chiuse", "dismesso", "dismessa", "dismessi", "dismesse",
            "abbandonato", "abbandonata", "abbandonati", "abbandonate", "abbandono", "in disuso",
            "nieczynny", "nieczynna", "nieczynne", "nefunkční", "nefunkcni", "abandonat", "abandonata", "abandonado",
            "нефункциониращ", "нефункционираща", "нефункциониращо", "нефункциониращи", "не работает", "не работают",
            "не працює", "не працюють", "废弃", "休止", "廃線", "撤去", "철거",
        )
        assertLeavesOut(
            words.flatMap { listOf("Piste 1 ($it)", "Piste 1 [$it]", "Piste 1（$it）", "(${it.uppercase()}) Piste 1") } +
                words.map { "Piste 1 (${Normalizer.normalize(it, Normalizer.Form.NFD)})" },
        )
    }

    @Test
    fun leavesOutANoteWithOtherWordsOrInOnePartOfAJoinedName() = assertLeavesOut(
        listOf(
            "飞檐走壁盘山道（几乎废弃）", "Croce media (pista nera abbandono)", "Piste ( fermé 2021)", "Lift (out  of\u00a0service)",
            "Ridge(Inactive)", "First, Second (closed), Third", "First (closed), Second", "Piste (blue) (closed)",
            "Piste (old (closed))", "Piste (closed (2027))", "Piste ((2027) closed)", "Piste (closed", "(closed)", "Piste :) (closed)",
        ),
    )

    @Test
    fun leavesOutWhatIsClosedForAWhile() =
        assertLeavesOut(listOf("East Ridge (CLOSED FOR 2027)", "Lift (temporary closed)", "Trail (closed in summer)", "Trail (closed after 15:00)"))

    @Test
    fun keepsRealNames() {
        val names = listOf(
            "Utter Abandon", "Abandon Hope", "Closed Captions", "Reckless (Abandon)", "Trail (Enclosed)", "Jean Blanc (itineraire)",
            "Trail (Éclosed)", "Trail (E\u0301closed)", "Trail (blue) closed", "Closed (blue) Captions", "Trail (out) (of service)",
            "La Croix (ferme)", "Kitzbuehel (alt)", "(progetto) Ciuk-La Rocca", null,
        )
        val (runs, lifts) = kept(names)
        assertEquals(names.toSet(), runs.toSet())
        assertEquals(names.size, runs.size)
        assertEquals(names.toSet(), lifts.toSet())
        assertEquals(names.size, lifts.size)
        assertContains(workspace.report(), "Left out because their name says they are closed: 0\n")
    }

    @Test
    fun looksAtTheNameBeforeItIsTidied() {
        fun trail(id: String, name: String) =
            sourceRun(id, top, At(-400, 500, 1150), bottom, name = name, sources = listOf("way/$id", "relation/7"))
        build(listOf(trail("1", "Trail (closed), First"), trail("2", "Trail (closed), Second")))
        assertEquals(listOf("Run"), workspace.resort().runs.map { it.name })
    }

    @Test
    fun aRunGetsItsOldIdBackOnceItsNoteIsRemoved() {
        fun id() = workspace.resort().runs.singleOrNull { it.name == "East Ridge" }?.id
        build(listOf(run("a", "East Ridge")), day = 22)
        val before = id()
        build(listOf(run("b", "East Ridge (CLOSED FOR 2027)")), day = 23)
        assertNull(id())
        assertEquals(IdState.GONE, workspace.ids().entries.single { it.id == before }.state)
        build(listOf(run("c", "East Ridge")), day = 24)
        assertEquals(before, id())
    }

    @Test
    fun theReportNamesOnlyWhatThisRuleLeftOut() {
        val outside = At(0, 2000, 900)
        val twoParts = shape("MultiLineString", JsonArray(listOf(bottom to top, middle to top).map { (a, b) -> JsonArray(listOf(a.json, b.json)) }))
        build(
            listOf(
                run("b", "West\n(closed)"),
                run("status", "Status (closed)", status = "abandoned"),
                sourceRun("use", top, bottom, name = "Use (closed)", uses = listOf("hike")),
                sourceRun("difficulty", top, bottom, name = "Difficulty (closed)", difficulty = null),
                sourceRun("edge", top, outside, name = "Edge (closed)"),
                sourceRun("elsewhere", At(5000, 5000), At(5000, 4000), name = "Elsewhere (closed)"),
            ),
            listOf(
                lift("private", "Status (closed)", status = "disused"),
                sourceLift("edge", outside, top, name = "Edge (closed)"),
                sourceLift("parts", name = "Parts (closed)", geometry = twoParts),
            ),
        )
        fun start(place: At) = "starts at ${place.point.latitude}, ${place.point.longitude}\n"
        val report = workspace.report()
        assertContains(report, "  runs whose name says they are closed: 2\n  lifts whose name says they are closed: 3\n")
        assertContains(
            report,
            "\nLeft out because their name says they are closed: 5\n" +
                "  Lift: Edge (closed), ${start(outside)}" +
                "  Lift: Parts (closed), ${start(bottom)}  Lift: Parts (closed), ${start(middle)}" +
                "  Run: Edge (closed), ${start(top)}  Run: West (closed), ${start(top)}\n",
        )
        assertContains(report, "  runs that aren't operating: 1\n")
        assertContains(report, "  runs that cross its edge: 0\n  lifts that cross its edge: 0\n")
    }

    @Test
    fun onlyManyRunsOrAnyLiftLooksSuspicious() {
        fun problems(closedRuns: Int, liftName: String = "Twin"): List<String> {
            val runs = List(4) { run("r$it", if (it < closedRuns) "Other $it (closed)" else "Other $it") }
            return build(runs, listOf(lift("twin", liftName))).findings.map { it.problem }
        }
        problems(closedRuns = 0)
        assertEquals(emptyList(), problems(closedRuns = 1))
        assertFalse(workspace.resort().runs.any { it.name.orEmpty().startsWith("Other 0") })
        problems(closedRuns = 0)
        assertEquals(listOf("3 runs were removed. The limit is 2"), problems(closedRuns = 3))
        problems(closedRuns = 0)
        assertEquals(listOf("Lifts were removed"), problems(closedRuns = 0, liftName = "Twin (closed)"))
    }

    @Test
    fun aLongOrOddNameIsNotSlow() {
        val start = System.nanoTime()
        for (part in listOf("(", "(closed", "abandon", "out ", "out of ", " ", "e\u0301", "a")) {
            isNamedAsClosed("(" + part.repeat(100_000))
        }
        assertTrue(System.nanoTime() - start < 10_000_000_000)
    }
}
