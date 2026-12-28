package skimapper.job

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import skimapper.core.FreerideRun
import java.text.Normalizer
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Builds a made-up resort with freeride runs, which must stay apart from its ordinary ones. */
class FreerideTest {
    private val workspace = Workspace()
    private val bottom = At(0, 0, 1000)
    private val top = At(0, 1000, 1300)
    private val middle = At(400, 500, 1150)
    private val west = At(-400, 500, 1150)
    private val lift = sourceLift("Lift", bottom, top)
    private val run = sourceRun("Run", top, middle, bottom)
    private val output get() = workspace.output.joinToString("\n")

    private fun build(
        vararg runs: JsonObject, lifts: List<JsonObject> = listOf(lift), limits: LowerLimits? = null, day: Int = 24,
    ): Int {
        workspace.sources(listOf(run) + runs, lifts, day)
        workspace.settings("test", bottom, middle, limits = limits)
        return workspace.run("build", "test")
    }

    private fun built(vararg runs: JsonObject, lifts: List<JsonObject> = listOf(lift), day: Int = 24) =
        assertEquals(0, build(*runs, lifts = lifts, day = day), output).let { workspace.resort() }

    private fun freeride(id: String, vararg places: At, name: String? = id) =
        sourceRun(id, *places, name = name, difficulty = "freeride")

    /** An ordinary difficulty, so only the name can show that it is a freeride run. */
    private fun named(name: String?, difficulty: String? = "easy", grooming: String? = null) =
        sourceRun("named $name", top, west, bottom, name = name, difficulty = difficulty, grooming = grooming)

    private fun freerideRuns(): List<FreerideRun> = workspace.resort().freeride?.runs.orEmpty()
    private fun freerideRun(name: String) = freerideRuns().single { it.name == name }
    private fun file() = workspace.data.resolve("test").resolve(RESORT_FILE).readText()

    @Test
    fun keepsFreerideRunsApartWithNothingThatLooksOrdinary() {
        built(
            freeride("Not known", top, west, bottom),
            sourceRun("Patrolled", top, west, bottom, difficulty = "freeride", patrolled = JsonPrimitive(true)),
            sourceRun("Classic", top, west, bottom, difficulty = "freeride", grooming = "classic"),
        )
        assertEquals(listOf("Run"), workspace.resort().runs.map { it.name })
        assertEquals(setOf("Not known", "Patrolled", "Classic"), freerideRuns().map { it.name }.toSet())
        val field = file().substringAfter("\"freeride\":")
        for (word in listOf("difficulty", "grooming", "patrolled")) assertFalse(word in field, field)
        assertContains(workspace.report(), "  Runs: 1\n")
        assertContains(workspace.report(), "  Freeride runs: 3\n")
        assertContains(workspace.report(), "Counted as freeride because of their name: 0\n")
    }

    @Test
    fun leavesOutWhatNobodyShouldBeSentDown() {
        val square = shape("Polygon", JsonArray(listOf(JsonArray(listOf(top, At(100, 900), At(0, 900), top).map { it.json }))))
        val no = JsonPrimitive(false)
        val runs = listOf("Off-piste" to "freeride", "Itinéraire" to "easy").flatMap { (name, difficulty) ->
            fun run(
                id: String, end: At = bottom, note: String = "", status: String = "operating", uses: String = "downhill",
                geometry: JsonObject = line(top, west, end), patrolled: JsonPrimitive = JsonNull,
            ) = sourceRun("$name $id", name = name + note, difficulty = difficulty, status = status, uses = listOf(uses),
                geometry = geometry, patrolled = patrolled)
            listOf(
                run("patrolled", patrolled = no), run("status", status = "abandoned"), run("closed", note = " (fermé)"),
                run("area", geometry = square), run("use", uses = "skitour"), run("edge", end = At(-900, 500, 1000)),
            )
        } + listOf(named("Extreme", "extreme"), named("Itinéraire extrême", "extreme"), named("Itinéraire", difficulty = null))
        built(*runs.toTypedArray())

        assertNull(workspace.resort().freeride)
        assertFalse("freeride" in file())
        assertEquals(listOf("Run"), workspace.resort().runs.map { it.name })
        for (count in listOf(
            "runs with difficulty extreme: 2", "freeride runs that aren't patrolled: 2", "runs that aren't operating: 2",
            "runs whose name says they are closed: 2", "runs drawn as an area: 2", "runs that aren't for downhill skiing: 2",
            "runs that cross its edge: 2", "runs with no difficulty: 1",
        )) assertContains(workspace.report(), "  $count\n")
    }

    @Test
    fun stopsIfItIsNotClearWhetherAFreerideRunIsPatrolled() {
        for (difficulty in listOf("freeride", "easy")) {
            fun run(patrolled: JsonPrimitive) =
                sourceRun("r", top, west, bottom, name = "Itinéraire", difficulty = difficulty, patrolled = patrolled)
            assertEquals(1, build(run(JsonPrimitive("no"))))
            assertContains(output, "runs.geojson isn't as expected, at feature 2: patrolled is \"no\", which isn't known")
            assertEquals(1, build(run(JsonNull).without("patrolled")))
            assertContains(output, "runs.geojson isn't as expected, at feature 2: it has no patrolled")
        }
        built(named("Ordinary").without("patrolled"))
    }

    @Test
    fun aNameWithTheWordItineraireMakesARunFreeride() {
        val names = listOf(
            "Jean Blanc (itineraire)", "ITINÉRAIRE X", "ITINERAIRE", "L'Itinéraire", "L’itinéraire", "Itinéraires du Lac",
            "Itinéraire2", Normalizer.normalize("Itinéraire du Col", Normalizer.Form.NFD), "Combe, Itinéraire Nord", "Itinéraire, Combe",
        )
        built(*names.map { named(it) }.toTypedArray())
        assertEquals(listOf("Run"), workspace.resort().runs.map { it.name })
        assertEquals(names.toSet(), freerideRuns().map { it.name }.toSet())
        val report = workspace.report()
        assertContains(report, "Counted as freeride because of their name: ${names.size}\n")
        assertContains(report, "ITINÉRAIRE X, starts at ${top.point.latitude}, ${top.point.longitude}. The source says easy\n")
    }

    @Test
    fun looksAtTheNameBeforeItIsTidied() {
        fun trail(id: String, name: String) =
            sourceRun(id, top, west, bottom, name = name, sources = listOf("way/$id", "relation/7"))
        built(trail("1", "Itinéraire, First"), trail("2", "Itinéraire, Second"))
        assertEquals(setOf("First", "Second"), freerideRuns().map { it.name }.toSet())
    }

    @Test
    fun aFreerideRunNeverChangesTheNameOfAnOrdinaryOne() {
        fun trail(id: String, name: String, difficulty: String) =
            sourceRun(id, top, west, bottom, name = name, difficulty = difficulty, sources = listOf("way/$id", "relation/7"))
        val ordinary = trail("1", "Trail, First", "easy")
        val before = built(ordinary)
        assertContains(before.runs.map { it.name }, "Trail, First")
        val resort = built(ordinary, trail("2", "Trail, Second", "freeride"))
        assertEquals(before, resort.copy(freeride = null))
        assertEquals("Second", freerideRuns().single().name)
    }

    @Test
    fun otherNamesAndGroomingLeaveARunOrdinary() {
        val names = listOf("Itinerario Luna", "Itinerari", "Itinérairement", "Semi-itinérairex", "Freeride", null)
        val backcountry = listOf("Mont-Fort", "Clambin").map { named(it, grooming = "backcountry") }
        val resort = built(*(names.map { named(it) } + backcountry).toTypedArray())
        assertEquals((names + "Run" + "Mont-Fort" + "Clambin").toSet(), resort.runs.map { it.name }.toSet())
        assertNull(resort.freeride)
    }

    @Test
    fun joinsOnlyAtPointsThatOrdinaryRunsAlreadyHave() {
        val before = built()
        built(
            freeride("Shared", top, west, At(398, 500, 1150)),
            freeride("Linked", top, west, At(430, 500, 1152)),
            // Beside an ordinary run, but over 300 metres from each of its points.
            freeride("Between", top, west, At(202, 750, 1225)),
        )
        val resort = workspace.resort()
        assertEquals(before, resort.copy(freeride = null))
        assertContains(freerideRun("Shared").line, middle.point)
        assertEquals(setOf(middle.point, At(430, 500).point), resort.freeride!!.walkingLinks.single().line.toSet())
        assertEquals(3, freerideRun("Between").line.size)
        assertContains(workspace.report(), "Walking links for freeride runs: 1\n")
        assertContains(workspace.report(), "Freeride runs with no way back to a lift: 1\n  ${freerideRun("Between").id}, Between")
    }

    @Test
    fun aSteepOrLongGapIsLeftOpen() {
        built(freeride("Steep", top, west, At(430, 500, 1166)), freeride("Far", top, west, At(465, 500, 1150)))
        assertEquals(emptyList(), workspace.resort().freeride!!.walkingLinks)
    }

    @Test
    fun freerideRunsJoinEachOtherPartWayAlong() {
        built(freeride("Long", top, At(-400, 0, 1000)), freeride("Short", top, At(-100, 900, 1270), At(-203, 500, 1150)))
        assertContains(freerideRun("Long").line, At(-203, 500).point)
    }

    @Test
    fun doesNotRepeatALinkThatTheOrdinaryPartHas() {
        val start = At(30, 1000, 1300)
        val beside = sourceRun("Beside", start, At(300, 500, 1150), bottom)
        val before = built(beside)
        assertContains(before.walkingLinks.map { it.line.toSet() }, setOf(top.point, start.point))
        val resort = built(beside, freeride("Off", start, west, bottom))
        assertEquals(before, resort.copy(freeride = null))
        assertFalse(setOf(top.point, start.point) in resort.freeride!!.walkingLinks.map { it.line.toSet() })
    }

    @Test
    fun aRunKeepsItsIdWhenItBecomesFreerideAndWhenItStopsBeing() {
        fun west(id: String, name: String, difficulty: String) =
            sourceRun(id, top, west, bottom, name = name, difficulty = difficulty, sources = listOf("way/5"))
        built(west("a", "West", "intermediate"), day = 20)
        val id = workspace.resort().runs.single { it.name == "West" }.id
        val changes = listOf(
            west("a", "West", "freeride"), west("a", "West", "intermediate"), west("a", "West (itinéraire)", "intermediate"),
            west("a", "West", "intermediate"), west("b", "Itinéraire", "easy"), west("c", "West", "easy"),
        )
        for ((index, change) in changes.withIndex()) {
            val resort = built(change, day = 21 + index)
            val (ordinary, freeride) = resort.runs.map { it.id } to freerideRuns().map { it.id }
            assertEquals(index % 2 == 0, id in freeride, "$index")
            assertEquals(index % 2 == 1, id in ordinary, "$index")
            assertEquals(2, workspace.ids().entries.count { it.kind == "run" })
        }
    }

    @Test
    fun aFreerideRunNeverTakesTheIdOfAnOrdinaryOne() {
        fun west(id: String, difficulty: String) =
            sourceRun(id, top, west, bottom, name = "West", difficulty = difficulty, sources = listOf("way/5"))
        built(west("old", "easy"), day = 23)
        val id = workspace.resort().runs.single { it.name == "West" }.id
        // OpenSkiData's IDs are new, and the freeride one comes before every other run in order, even "Run".
        val resort = built(west("A", "freeride"), west("b", "easy"), day = 24)
        assertEquals(id, resort.runs.single { it.name == "West" }.id)
        assertNotEquals(id, freerideRuns().single().id)
    }

    @Test
    fun aListWithoutTheIdOfAFreerideRunStopsTheJob() {
        built(freeride("Off", top, west, bottom))
        val id = freerideRuns().single().id
        val list = workspace.data.resolve("test").resolve(IDS_FILE)
        list.writeText(list.readText().replace(id, "run-000000000000"))
        assertEquals(1, build(freeride("Off", top, west, bottom)))
        assertContains(output, "IDs that aren't in ids.json: $id")
    }

    @Test
    fun theReportSaysWhatFreerideRunsConnect() {
        // The second lift can be left on an ordinary run, but only a freeride run leads to it.
        val farBottom = At(1000, 0, 1000)
        val farTop = At(1000, 1000, 1300)
        val runs = arrayOf(
            sourceRun("Far", farTop, At(1300, 500, 1150), farBottom), sourceRun("Back", farTop, bottom),
            freeride("Across", top, farBottom), freeride("Unreachable", At(700, 900, 1250), At(1400, 100, 1010)),
        )
        val lifts = listOf(lift, sourceLift("Far lift", farBottom, farTop))
        assertEquals(1, build(*runs, lifts = lifts))
        assertContains(output, "The resort doesn't join up: only 1 of 2 lifts are in its main part, under 90%")

        assertEquals(0, build(*runs, lifts = lifts, limits = LowerLimits(50, 30, "Only a freeride run leads there")), output)
        val report = workspace.report()
        assertContains(report, "  Lifts: 1 of 2\n  Lifts, with freeride runs included: 2 of 2\n")
        assertContains(report, "Freeride runs: 2\n")
        val id = freerideRun("Unreachable").id
        for (title in listOf("that can't be reached from the main part, even on other freeride runs", "with no way back to a lift")) {
            assertContains(report, "Freeride runs $title: 1\n  $id, Unreachable")
        }
    }

    @Test
    fun aLongOrOddNameIsNotSlow() {
        val start = System.nanoTime()
        for (part in listOf("itineraire", "itinérair", "e\u0301", "a", " ")) isNamedAsFreeride("x" + part.repeat(100_000))
        assertTrue(System.nanoTime() - start < 10_000_000_000)
    }
}
