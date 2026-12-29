package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

class PeaksTest {
    /**
     * A run 10 kilometres long goes down the middle of the map, and a lift crosses it half way. One step of [at] is 2.66
     * points on the phone, so the map reaches 73 steps east and 62 north of the middle, and the room for a peak's words
     * reaches 20.7 steps east and 6 north of the peak.
     */
    private val resort = resort(
        at(0, 0), at(0, 100),
        runs = listOf(run("run", at(0, 100), at(0, 0))),
        lifts = listOf(lift("lift", at(-20, 50), at(20, 50))),
    )

    private fun peak(name: String, height: Int?, east: Int, north: Int) = Peak(name, height, at(east, north))

    private fun chosen(vararg peaks: Peak) = mainPeaks(peaks.toList(), resort).map { it.name }

    @Test
    fun choosesTheFourHighestWithAHeight() {
        val peaks = arrayOf(
            peak("Lowest", 2000, 40, 20), peak("Second", 3300, 40, 80), peak("Highest", 3400, 40, 100),
            peak("No height", null, -40, 20), peak("Fourth", 3100, -40, 80), peak("Third", 3200, -40, 100),
        )
        assertEquals(listOf("Highest", "Second", "Third", "Fourth"), chosen(*peaks))
        assertEquals(listOf("Lowest"), chosen(*peaks.filter { it.name in listOf("Lowest", "No height") }.toTypedArray()))
    }

    @Test
    fun leavesOutAPeakWhoseWordsWouldTouchARunOrLift() {
        assertEquals(listOf("Clear"), chosen(peak("Near the run", 3000, 18, 20), peak("Clear", 2900, 23, 80)))
        assertEquals(listOf("Clear"), chosen(peak("Near the lift", 3000, 38, 50), peak("Clear", 2900, 43, 50)))
        assertEquals(listOf("Clear"), chosen(peak("Above the lift", 3000, 38, 54), peak("Clear", 2900, 38, 58)))
        assertEquals(emptyList(), chosen(peak("On the run", 3000, 0, 25)))
    }

    @Test
    fun leavesOutAPeakWhoseWordsWouldOverlapThoseOfAHigherOne() {
        assertEquals(
            listOf("Higher", "Clear"),
            chosen(peak("Higher", 3000, 40, 20), peak("Overlaps", 2900, 45, 29), peak("Clear", 2800, 40, 34)),
        )
    }

    @Test
    fun leavesOutAPeakWhoseWordsWouldGoOffTheMap() {
        assertEquals(listOf("Clear"), chosen(peak("Past the side", 3000, 56, 20), peak("Clear", 2900, 50, 20)))
        assertEquals(listOf("Clear"), chosen(peak("Past the side", 3000, -56, 20), peak("Clear", 2900, -50, 20)))
        assertEquals(listOf("Clear"), chosen(peak("Past the top", 3000, 40, 109), peak("Clear", 2900, 40, 103)))
        assertEquals(listOf("Clear"), chosen(peak("Past the bottom", 3000, 40, -9), peak("Clear", 2900, 40, -3)))
    }

    @Test
    fun theMapGetsEveryPeakWithItsWordsAndKind() {
        val peaks = listOf(peak("Mont Fort", 3329, 40, 20), peak("On the run", 3000, 0, 25), peak("Mont Brun", null, -40, 20))
        val features = Json.parseToJsonElement(resortGeoJson(resort, peaks)).jsonObject.getValue("features").jsonArray.takeLast(3)
        assertEquals(
            listOf(
                """{"kind":"main-peak","label":"Mont Fort\n3329 m","height":3329}""",
                """{"kind":"peak","label":"On the run\n3000 m","height":3000}""",
                """{"kind":"peak","label":"Mont Brun"}""",
            ),
            features.map { it.jsonObject.getValue("properties").toString() },
        )
        val place = features.first().jsonObject.getValue("geometry").jsonObject
        assertEquals("Point", place.getValue("type").jsonPrimitive.content)
        assertEquals(at(40, 20), Json.decodeFromJsonElement(PointSerializer, place.getValue("coordinates")))
    }

    @Test
    fun aListThatIsMissingOrCannotBeReadOnlyLeavesOutThePeaks() = runTest {
        val good = PackageManifest.decode(realPackage.read(PackageManifest.PATH)).files.keys.associateWith { realPackage.read(it) }
        suspend fun load(files: Map<String, ByteArray>): ResortScreen.Ready {
            val source = FakePackage(files = files.toMutableMap(), area = trialBaseMapArea)
            return assertIs(ResortLoader(source, temporaryDirectory().toString(), fault = null).load())
        }
        val withPeaks = load(good)
        val without = load(good - PEAKS_PATH)
        assertNotEquals(withPeaks.resortGeoJson, without.resortGeoJson)
        assertEquals(resortGeoJson(realResort), without.resortGeoJson)
        assertEquals(withPeaks.mapArea, without.mapArea)
        for (damaged in listOf(
            "", "{", "[]", "{}", """{"formatVersion":2,"peaks":[]}""", """{"formatVersion":1}""", """{"formatVersion":{},"peaks":[]}""",
            """{"formatVersion":1,"peaks":[{"name":"Mont Fort","point":[7.3]}]}""",
            """{"formatVersion":1,"peaks":[{"name":"Mont Fort","point":[7.3,146.1]}]}""",
        )) {
            assertEquals(without.resortGeoJson, load(good + (PEAKS_PATH to damaged.encodeToByteArray())).resortGeoJson, damaged)
        }
        assertEquals(without.resortGeoJson, load(good + (PEAKS_PATH to byteArrayOf(-1, -2))).resortGeoJson)
    }

    @Test
    fun ignoresFieldsAddedLater() {
        val list = """{"formatVersion":1,"peaks":[{"name":"Mont Fort","point":[7.3,46.1],"kind":"summit"}],"source":"x"}"""
        assertEquals(listOf(Peak("Mont Fort", point = Point(7.3, 46.1))), PeakFile.decode(list.encodeToByteArray()).peaks)
    }
}
