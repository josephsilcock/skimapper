package skimapper.job

import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** Builds a made-up resort whose runs have several names joined together. */
class NamesTest {
    private val workspace = Workspace()
    private val bottom = At(0, 0, 1000)
    private val top = At(0, 1000, 1300)
    private val middle = At(400, 500, 1150)
    private val lift = sourceLift("Lift", bottom, top, name = "Trail, Lift", sources = listOf("way/9", "relation/1"))

    private fun run(id: String, name: String?, vararg sources: String) =
        sourceRun(id, top, middle, bottom, name = name, sources = sources.toList())

    /** Builds [runs], and returns the name that each has in the resort file, by its OpenSkiData ID. */
    private fun names(vararg runs: JsonObject): Map<String, String?> {
        workspace.sources(runs.toList(), listOf(lift))
        workspace.settings("test", bottom, middle)
        assertEquals(0, workspace.run("build", "test"), workspace.output.joinToString("\n"))
        val names = workspace.resort().runs.associate { it.id to it.name }
        return workspace.ids().entries.filter { it.kind == "run" }.associate { it.source to names.getValue(it.id) }
    }

    @Test
    fun aTrailsNameIsRemovedWhenTwoRunsShowWhatItIs() {
        val names = names(
            run("a", "Trail, First", "way/1", "relation/1"),
            run("b", "Second, Trail", "way/2", "relation/1"),
            run("c", "Trail", "way/3", "relation/1"),
        )

        assertEquals(mapOf("a" to "First", "b" to "Second", "c" to "Trail"), names)
        assertEquals("Trail, Lift", workspace.resort().lifts.single().name)
    }

    @Test
    fun theNamesOfTwoRelationsAreBothRemoved() {
        val names = names(
            run("a", "Trail, Route, First", "way/1", "relation/1", "relation/2"),
            run("b", "Trail, Second", "way/2", "relation/1"),
            run("c", "Route, Third", "way/3", "relation/2"),
        )

        assertEquals(mapOf("a" to "First", "b" to "Second", "c" to "Third"), names)
    }

    @Test
    fun aRelationWithNoNameDoesNotStopAnothersBeingRemoved() {
        val names = names(
            run("a", "Trail, First", "way/1", "relation/1", "relation/2"),
            run("b", "Trail, Second", "way/2", "relation/1"),
            run("c", null, "way/3", "relation/2"),
        )

        assertEquals(mapOf("a" to "First", "b" to "Second", "c" to null), names)
    }

    @Test
    fun aNameStaysWhenOnlyOneRunListsTheRelation() {
        assertEquals(mapOf("a" to "Trail, First"), names(run("a", "Trail, First", "way/1", "relation/1")))
        assertContains(workspace.report(), "\nJoined names left as they are: 1\n")
    }

    @Test
    fun aNameStaysWhenOneOfTwoRelationsIsNotKnown() {
        val names = names(
            run("a", "Trail, Route, First", "way/1", "relation/1", "relation/2"),
            run("b", "Trail, Second", "way/2", "relation/1"),
        )

        assertEquals(mapOf("a" to "Trail, Route, First", "b" to "Second"), names)
    }

    @Test
    fun aNameStaysWhenTwoNamedWaysShareAStretch() {
        val names = names(run("a", "First, Second", "way/1", "way/2"), run("b", "First", "way/1"))

        assertEquals(mapOf("a" to "First, Second", "b" to "First"), names)
    }

    @Test
    fun aNameStaysWhenNothingWouldBeLeft() {
        val names = names(
            run("a", "Trail, Route", "way/1", "relation/1", "relation/2"),
            run("b", "Trail, Second", "way/2", "relation/1"),
            run("c", "Route, Third", "way/3", "relation/2"),
        )

        assertEquals(mapOf("a" to "Trail, Route", "b" to "Second", "c" to "Third"), names)
    }

    @Test
    fun aSingleWaysNameCanHaveACommaInIt() {
        assertEquals(mapOf("a" to "HANAZONOパーク, Hanazono Park"), names(run("a", "HANAZONOパーク, Hanazono Park", "way/1")))
        assertContains(workspace.report(), "\nNames changed: 0\n")
        assertContains(workspace.report(), "\nJoined names left as they are: 0\n")
    }

    @Test
    fun skiTouringLabelsAreRemoved() {
        val names = names(
            run("a", "skitour: A - B, randonnée à ski: A - B, First", "way/1", "relation/1"),
            run("b", "Second, SKITOUR : A - B, RANDONNÉE À SKI\u00a0: A - B, Third", "way/2", "way/3"),
            run("c", "skitour: A - B, randonnée à ski: A - B", "way/4", "relation/1"),
            run("d", "Skitour Gernkogel", "way/5"),
        )

        assertEquals(mapOf("a" to "First", "b" to "Second, Third", "c" to null, "d" to "Skitour Gernkogel"), names)
    }

    @Test
    fun theReportListsWhatChangedAndWhatIsStillJoined() {
        names(
            run("a", "Trail, First", "way/1", "relation/1"),
            run("b", "Trail, Second\n, Third", "way/2", "way/3", "relation/1"),
            run("c", "skitour: A - B", "way/4", "relation/2"),
        )

        fun id(source: String) = workspace.ids().entries.single { it.kind == "run" && it.source == source }.id
        val start = "starts at ${top.point.latitude}, ${top.point.longitude}"
        val changed = listOf(
            "  ${id("a")}, Trail, First -> First, $start",
            "  ${id("b")}, Trail, Second , Third -> Second , Third, $start",
            "  ${id("c")}, skitour: A - B -> no name, $start",
        ).sorted().joinToString("\n")
        assertContains(
            workspace.report(),
            "\nNames changed: 3\n$changed\n\nJoined names left as they are: 1\n  ${id("b")}, Second , Third, $start\n",
        )
    }
}
