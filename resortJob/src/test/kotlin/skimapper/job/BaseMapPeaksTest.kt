package skimapper.job

import skimapper.core.MapArea
import skimapper.core.Peak
import skimapper.core.PeakFile
import skimapper.core.Point
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BaseMapPeaksTest {
    private val workspace = Workspace()

    /** Holds the first tile of every zoom from 13, which are in the top left corner of the world. */
    private val corner = MapArea(west = -180.0, south = 85.0, east = -179.9, north = 85.06)

    private fun read(vararg tiles: Pair<Int, ByteArray>, area: MapArea = corner) = readPeaks(workspace.baseMapOf(*tiles), area).peaks

    private fun names(vararg peaks: PeakFeature) = read(15 to peakTile(*peaks)).map { it.name }

    @Test
    fun theTrialsListIsWhatItsBaseMapGives() {
        val list = readPeaks(workspace.trialBaseMap, MapArea(west = 7.19, south = 46.064, east = 7.282, north = 46.122))
        assertContentEquals(workspace.shared.resolve("peaks.json").readBytes(), list.encode())
        assertEquals(
            listOf(
                "Mont Gelé", "Pointe de Champ Ferret", "Chassoure", "Attelas", "Tête des Vaux", "Mont Rogneux", "Pierre Avoi",
                "Tête des Etablons", "Tournelle",
            ),
            list.peaks.map { it.name },
        )
        assertEquals(Peak("Mont Gelé", 3023, Point(7.27917, 46.09692)), list.peaks.first())
    }

    @Test
    fun aPeakInSeveralTilesIsListedOnceWhereItsClosestZoomPutsIt() {
        val peaks = read(
            // The tile after this one is below it, and has the same peak just past its edge.
            13 to peakTile(PeakFeature("Mont Fort", 100, 100, 3329)),
            14 to peakTile(PeakFeature("Mont Fort", 200, 200, 3329)),
            15 to peakTile(PeakFeature("Mont Fort", 410, 4000, 3329)),
            15 to peakTile(PeakFeature("Mont Fort", 410, -96, 3329)),
        )
        // 410 of the 4096 parts of a tile that is 1/32768 of the world wide.
        assertEquals(listOf(-179.9989), peaks.map { it.point.longitude })
        assertEquals(listOf(85.05020), peaks.map { it.point.latitude })
    }

    @Test
    fun usesTheSizeOfTheLayersGrid() {
        val peak = PeakFeature("Mont Fort", 256, 256, 3329)
        assertEquals(read(15 to peakTile(PeakFeature("Mont Fort", 2048, 2048, 3329))), read(15 to peakTile(peak, extent = 512)))
    }

    @Test
    fun readsOnlyPeaksWithNamesInZooms13To15() {
        assertEquals(
            listOf("Shown"),
            names(PeakFeature("Shown", 1, 1), PeakFeature(null, 2, 2, 3000), PeakFeature(" ", 3, 3, 3000), PeakFeature("Hut", 4, 4, kind = "alpine_hut")),
        )
        assertEquals(emptyList(), read(12 to peakTile(PeakFeature("Far", 1, 1)), 15 to peakTile(PeakFeature("Elsewhere", 1, 1), layer = "places")))
        assertEquals(listOf("Close"), read(13 to peakTile(PeakFeature("Close", 1, 1))).map { it.name })
    }

    @Test
    fun readsEveryKindOfWholeNumberAsAHeight() {
        val peaks = read(
            15 to peakTile(
                PeakFeature("A", 1, 1, 3329, heightField = 4), PeakFeature("B", 1, 1, 3328, heightField = 5),
                PeakFeature("C", 1, 1, 3327), PeakFeature("D", 1, 1, -5), PeakFeature("E", 1, 1),
            ),
        )
        assertEquals(listOf(3329, 3328, 3327, -5, null), peaks.map { it.height })
    }

    @Test
    fun leavesOutPeaksOutsideTheBaseMapsArea() {
        val tile = 15 to peakTile(PeakFeature("West", 0, 1), PeakFeature("East", 4000, 1))
        assertEquals(listOf("West"), read(tile, area = corner.copy(east = -179.995)).map { it.name })
        assertEquals(listOf("East"), read(tile, area = corner.copy(west = -179.995)).map { it.name })
        assertEquals(emptyList(), read(tile, area = corner.copy(north = 85.01)))
        assertEquals(emptyList(), read(tile, area = corner.copy(south = 85.055)))
    }

    @Test
    fun theHighestAreFirstAndThoseWithNoHeightLast() {
        val peaks = arrayOf(
            PeakFeature("No height", 1, 1), PeakFeature("Low", 1, 1, 2000), PeakFeature("B", 1, 1, 3000), PeakFeature("A", 1, 1, 3000),
            PeakFeature("High", 1, 1, 4000), PeakFeature("A", 1, 1, 2500),
        )
        assertEquals(listOf("High", "A", "B", "A", "Low", "No height"), names(*peaks))
        assertEquals(names(*peaks), names(*peaks.reversedArray()))
    }

    @Test
    fun aBaseMapWithNoPeaksGivesAnEmptyList() {
        val list = readPeaks(workspace.baseMapOf(7 to tile("Verbier")), corner)
        assertEquals("""{"formatVersion":1,"peaks":[]}""", list.encode().decodeToString())
        assertEquals(list, PeakFile.decode(list.encode()))
    }

    @Test
    fun refusesAPeakWithNoPlace() {
        val noSize = 15 to peakTile(PeakFeature("Mont Fort", 1, 1), extent = 0)
        assertContains(assertFailsWith<DamagedException> { read(noSize) }.message.orEmpty(), "a tile has no size")

        val tags = bytesField(2, bytesField(2, byteArrayOf(0, 0, 1, 1)))
        val keys = textField(3, "kind") + textField(3, "name")
        val values = bytesField(4, textField(1, "peak")) + bytesField(4, textField(1, "Mont Fort"))
        val tile = bytesField(3, textField(1, "pois") + tags + keys + values)
        assertContains(assertFailsWith<DamagedException> { read(15 to tile) }.message.orEmpty(), "a shape with no points")
    }
}
