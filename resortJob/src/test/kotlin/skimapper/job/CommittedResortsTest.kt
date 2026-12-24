package skimapper.job

import skimapper.core.ResortFile
import skimapper.core.RouteFinder
import skimapper.core.StepKind
import kotlin.io.path.Path
import kotlin.io.path.fileSize
import kotlin.io.path.readBytes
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
