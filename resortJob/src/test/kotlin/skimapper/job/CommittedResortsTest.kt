package skimapper.job

import skimapper.core.ResortFile
import skimapper.core.RouteFinder
import skimapper.core.StepKind
import kotlin.io.path.Path
import kotlin.io.path.fileSize
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Checks the resort files in the repository. */
class CommittedResortsTest {
    private val data = Path(checkNotNull(System.getenv("RESORT_DATA")) { "RESORT_DATA isn't set" })
    private val resorts = resortIds(data).associateWith { ResortFile.decode(data.resolve(it).resolve(RESORT_FILE).readBytes()) }

    @Test
    fun includesTheFirstThreeResorts() {
        assertTrue(resorts.keys.containsAll(listOf("arolla", "crans-montana", "verbier")))
    }

    @Test
    fun everyExampleRouteUsesALiftAndARun() {
        for ((id, resort) in resorts) {
            val steps = assertNotNull(RouteFinder(resort).find(resort.route), id)
            assertContains(steps.map { it.kind }, StepKind.LIFT, id)
            assertContains(steps.map { it.kind }, StepKind.RUN, id)
        }
    }

    @Test
    fun theVerbierRouteGoesFromMedran2ToMayentzet() {
        val verbier = resorts.getValue("verbier")
        fun bottomOf(name: String) = verbier.lifts.single { it.name == name }.line.first()
        assertEquals(bottomOf("Médran 2"), verbier.route.start)
        assertEquals(bottomOf("Mayentzet"), verbier.route.end)
    }

    @Test
    fun theCommittedFontCanDrawEveryName() {
        val shared = Path(checkNotNull(System.getenv("RESORT_PACKAGE")) { "RESORT_PACKAGE isn't set" })
        val files = listOf("0-255", "256-511").map { "fonts/NotoSansRegular/$it.pbf" }
        val fonts = Fonts.read(setOf("NotoSansRegular"), files) { shared.resolve(it).readBytes() }

        val places = readMapTexts(shared.resolve("basemap.pmtiles").readBytes(), setOf(MapText("places", "name")))
        assertContains(places.keys, "Verbier")
        fonts.checkCanDraw(resorts.values.flatMap { shownNames(it, places) })
    }

    @Test
    fun everyListHoldsTheIdsInItsResortFileWithOneEntryPerLine() {
        for ((id, resort) in resorts) {
            val file = data.resolve(id).resolve(IDS_FILE)
            val list = assertNotNull(IdList.read(file), id)
            val inUse = list.entries.filter { it.state == IdState.IN_USE }.map { it.id }
            assertEquals((resort.runs.map { it.id } + resort.lifts.map { it.id }).toSet(), inUse.toSet(), id)
            assertEquals(list.entries.size, file.readLines().count { it.startsWith("{\"id\":") }, id)
            assertTrue(file.fileSize() < 5_000_000, id)
        }
    }

    @Test
    fun everyRunAndLiftIsRecognisedWhenOpenSkiDatasIdsChange() {
        for (id in resorts.keys) {
            for (difference in listOf("a", "b", "c")) {
                val (list, updated) = withNewSourceIds(id, difference) { it }
                assertEquals(list.entries.map { it.id }, updated.entries.map { it.id }, id)
                for (entry in list.entries.filter { it.state == IdState.IN_USE }) {
                    val source = updated.entries.single { it.id == entry.id }.source
                    assertEquals(newSource(entry, difference), source, "$id: ${entry.id}")
                }
            }
        }
    }

    @Test
    fun noRunOrLiftGetsAnothersIdWhenItsWaysChangeToo() {
        for (id in resorts.keys) {
            val (list, updated) = withNewSourceIds(id, "a") { ways -> ways.map { it + 1_000_000_000_000 } }
            val bySource = updated.entries.filter { it.state == IdState.IN_USE }.associateBy { it.source }
            var kept = 0
            for (entry in list.entries.filter { it.state == IdState.IN_USE }) {
                val given = bySource.getValue(newSource(entry, "a")).id
                if (given == entry.id) kept++ else assertTrue(list.entries.none { it.id == given }, "$id: ${entry.id}")
            }
            assertTrue(kept > 0, id)
        }
    }

    private fun newSource(entry: IdEntry, difference: String) = ourId("source", difference + entry.source)

    /** Returns the committed list, and the same list after a build in which every OpenSkiData ID has changed. */
    private fun withNewSourceIds(id: String, difference: String, ways: (List<Long>) -> List<Long>): Pair<IdList, IdList> {
        val list = assertNotNull(IdList.read(data.resolve(id).resolve(IDS_FILE)))
        val found = list.entries.filter { it.state == IdState.IN_USE }.map {
            FoundLine(it.kind, newSource(it, difference), it.name, ways(it.ways), it.line)
        }
        return list to updateIds(list, found, SourceVersion("later", "later"), emptyList())
    }

    @Test
    fun everyFileMatchesItsSettingsAndIsUnder5Megabytes() {
        for ((id, resort) in resorts) {
            val settings = readSettings(data, id)
            assertEquals(settings.name, resort.name)
            assertEquals(settings.country, resort.country)
            val lines = resort.runs.map { it.line } + resort.lifts.map { it.line } + resort.walkingLinks.map { it.line }
            assertTrue(lines.flatten().all { it in settings.area }, "$id has something outside its area")
            assertTrue(data.resolve(id).resolve(RESORT_FILE).fileSize() < 5_000_000, id)
            assertTrue(data.resolve(id).resolve(REPORT_FILE).fileSize() > 0, id)
        }
    }
}
