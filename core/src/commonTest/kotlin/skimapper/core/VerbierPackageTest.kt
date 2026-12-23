package skimapper.core

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTimedValue

/** Checks the resort package itself, and the route that both apps show. */
class VerbierPackageTest {
    private val manifest = PackageManifest.decode(realPackage.read(PackageManifest.PATH))
    private val resort = realResort
    private val style = Json.parseToJsonElement(realPackage.read(STYLE_PATH).decodeToString()).jsonObject

    @Test
    fun findsTheExpectedRoute() {
        val steps = assertNotNull(resort.findRoute())
        assertEquals(
            listOf(
                StepKind.LIFT to "Médran 2",
                StepKind.WALK to null,
                StepKind.RUN to "Mix",
                StepKind.RUN to "Route des Ruinettes",
                StepKind.RUN to "Les Profs",
                StepKind.RUN to "Combe",
                StepKind.RUN to null,
                StepKind.WALK to null,
            ),
            steps.map { it.kind to it.name },
        )
        assertEquals(resort.lifts.single { it.name == "Médran 2" }.line.first(), steps.first().line.first())
        assertEquals(resort.lifts.single { it.name == "Mayentzet" }.line.first(), steps.last().line.last())
        for ((step, next) in steps.zipWithNext()) assertEquals(step.line.last(), next.line.first(), "There is a gap")
    }

    @Test
    fun findsTheRouteInUnder100Milliseconds() {
        resort.findRoute() // Leaves out the time the JVM takes to load the code.
        val (_, time) = measureTimedValue { resort.findRoute() }
        assertTrue(time < 100.milliseconds, "It took $time")
    }

    @Test
    fun hasNoRouteWithoutWalkingLinks() {
        assertNull(resort.copy(walkingLinks = emptyList()).findRoute())
    }

    @Test
    fun staysInTheAgreedAreaWithShortWalkingLinks() {
        val points = (resort.runs.map { it.line } + resort.lifts.map { it.line }).flatten()
        assertTrue(points.all { it.longitude in 7.210..7.262 && it.latitude in 46.078..46.108 })
        for (link in resort.walkingLinks) {
            assertTrue(link.line.zipWithNext(::metresBetween).sum() <= 60, "${link.id} is too long")
        }
    }

    @Test
    fun creditsEverySource() {
        for (source in listOf("OpenSkiData", "OpenSkiMap.org", "OpenStreetMap contributors", "ODbL", "Protomaps")) {
            assertTrue(source in resort.credit, source)
        }
        assertTrue("Open Database License" in resort.licence)
    }

    @Test
    fun manifestListsEveryFileWithItsChecksum() {
        assertEquals(filesIn(realPackageLocation) - PackageManifest.PATH, manifest.files.keys)
        for ((path, checksum) in manifest.files) {
            assertEquals(checksum, sha256(realPackage.read(path)), "Run update-manifest.sh, because $path has changed")
        }
    }

    @Test
    fun isUnder10Megabytes() {
        assertTrue(manifest.files.keys.sumOf { realPackage.read(it).size } < 10_000_000)
    }

    @Test
    fun styleReadsOnlyStoredFiles() {
        val addresses = strings(style).filter { "://" in it }
        assertEquals(3, addresses.size, "$addresses")
        for (address in addresses) {
            assertTrue(address.startsWith("file://{package}/") || address.startsWith("pmtiles://file://{package}/"), address)
        }
    }

    @Test
    fun styleHasTheLayersThatDiagnosticsLooksFor() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(emptyList(), MapPart.entries.flatMap { it.layers } - layers.toSet())
    }

    @Test
    fun fontCoversEveryName() {
        // The package holds only the font's first range of characters, 0 to 255.
        val names = resort.runs.mapNotNull { it.name } + resort.lifts.mapNotNull { it.name }
        assertEquals(emptyList(), names.filter { name -> name.any { it.code > 255 } })
    }

    private fun filesIn(directory: Path, prefix: String = ""): Set<String> =
        SystemFileSystem.list(directory).filter { it.name != ".DS_Store" }.flatMap {
            if (SystemFileSystem.metadataOrNull(it)?.isDirectory == true) {
                filesIn(it, "$prefix${it.name}/")
            } else {
                setOf(prefix + it.name)
            }
        }.toSet()

    private fun strings(element: JsonElement): List<String> = when (element) {
        is JsonObject -> element.values.flatMap(::strings)
        is JsonArray -> element.flatMap(::strings)
        is JsonPrimitive -> listOf(element.content)
    }
}
