package skimapper.job

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BaseMapTextTest {
    private val workspace = Workspace()
    private val names = setOf(MapText("places", "name"))

    private fun read(baseMap: ByteArray) = readMapTexts(baseMap, names)

    private fun assertDamaged(message: String, baseMap: ByteArray) {
        val file = Files.createTempFile("basemap", ".pmtiles").also { Files.write(it, baseMap) }
        checkBaseMap(file, trialArea)
        assertContains(assertFailsWith<DamagedException>(message) { read(baseMap) }.message.orEmpty(), message)
    }

    @Test
    fun startsFourZoomsFurtherOutThanTheApps() = assertEquals(7, LOWEST_ZOOM)

    @Test
    fun findsEachNameOnceWithItsLowestZoom() {
        val baseMap = workspace.baseMapOf(
            6 to tile("Far", "Verbier"), 7 to tile("Verbier"), 7 to tile("Sion", "Bagnes"), 8 to tile("Sion"), 10 to tile("Médran"),
        )
        assertEquals(mapOf("Verbier" to 7, "Sion" to 7, "Bagnes" to 7, "Médran" to 10), read(baseMap))
        assertEquals(emptyMap(), readMapTexts(baseMap, setOf(MapText("water", "name"))))
        assertEquals(setOf("дорога"), readMapTexts(baseMap, setOf(MapText("roads", "name"))).keys)
    }

    @Test
    fun readsNothingIfNoLayerShowsText() = assertEquals(emptyMap(), readMapTexts(ByteArray(0), emptySet()))

    @Test
    fun findsATileThatRepeatsFromFurtherOut() {
        val repeated = gzip(tile("Verbier"))
        fun baseMap(count: Long): ByteArray {
            val root = directory(listOf(DirectoryEntry(firstTile(6), count, repeated)))
            return workspace.archive(gzip(root), ByteArray(0), repeated)
        }
        assertEquals(mapOf("Verbier" to 7), read(baseMap(4097)))
        assertEquals(emptyMap(), read(baseMap(4096)))
    }

    @Test
    fun followsDirectoriesInsideOthers() {
        val contents = gzip(tile("Verbier"))
        val leaf = gzip(directory(listOf(DirectoryEntry(firstTile(9), 1, contents))))
        val pointer = DirectoryEntry(firstTile(9), 0, leaf)
        assertEquals(mapOf("Verbier" to 9), read(workspace.archive(gzip(directory(listOf(pointer))), leaf, contents)))

        val looping = directory(listOf(DirectoryEntry(firstTile(9), 0, ByteArray(7))))
        val uncompressed = workspace.archive(looping, looping, contents).with(97, 1)
        assertEquals(7, looping.size)
        assertDamaged("two of its directories are the same", uncompressed)
    }

    @Test
    fun refusesDamagedContents() {
        val good = workspace.baseMapOf(7 to tile("Verbier"))
        fun withRoot(root: ByteArray) = workspace.archive(gzip(root), ByteArray(0), gzip(tile("Verbier")))
        fun withTile(contents: ByteArray) = workspace.baseMapOf(7 to contents)
        fun entry(firstTile: Long = firstTile(7), count: Long = 1, size: Int = 1) =
            withRoot(directory(listOf(DirectoryEntry(firstTile, count, ByteArray(size)))))

        for ((message, baseMap) in listOf(
            "can't be decompressed" to good.with(127, 0),
            "can't be decompressed" to good.with(good.size - 20, 1, 2, 3, 4, 5, 6, 7, 8),
            "unknown type of compression" to good.with(97, 3),
            "unknown type of compression" to good.with(98, 0),
            "directory of the wrong size" to withRoot(numberBytes(0)),
            "directory of the wrong size" to withRoot(numberBytes(Long.MAX_VALUE)),
            "directory of the wrong size" to withRoot(numberBytes(-1)),
            "ends too soon" to withRoot(directory(listOf(DirectoryEntry(200, 1, ByteArray(200)))).dropLast(1).toByteArray()),
            "beyond zoom 15" to entry(firstTile = 1L shl 40),
            "beyond zoom 15" to entry(firstTile = -1),
            "beyond zoom 15" to entry(count = Long.MAX_VALUE),
            "part of it is missing" to entry(size = 5000),
            "part of it is missing" to entry(size = 0),
            "part of it is missing" to withRoot(listOf(1L, 5461, 1, 1, 0).map(::numberBytes).reduce(ByteArray::plus)),
            "part of it is missing" to withRoot(listOf(1L, 5461, 1, 1, Long.MIN_VALUE).map(::numberBytes).reduce(ByteArray::plus)),
            "part of it is missing" to withRoot(listOf(1L, 5461, 1, Long.MAX_VALUE, 2).map(::numberBytes).reduce(ByteArray::plus)),
            "expands to more than" to withTile(ByteArray(EXPANDED_LIMIT + 1)),
            "ends too soon" to withTile(tile("Verbier").dropLast(1).toByteArray()),
            "number that is too long" to withTile(ByteArray(11) { -1 }),
            "unknown type of field" to withTile(byteArrayOf(0x1b)),
            "number where bytes should be" to withTile(numberField(3, 1)),
            "refers to something that isn't there" to withTile(placesWithTags(0, 1)),
            "refers to something that isn't there" to withTile(placesWithTags(1, 0)),
            "refers to something that isn't there" to withTile(placesWithTags(0)),
            "isn't text" to withTile(bytesField(3, bytesField(1, byteArrayOf(-1)))),
        )) {
            assertDamaged(message, baseMap)
        }
    }

    /** A layer with one key, one value and one feature. */
    private fun placesWithTags(vararg tags: Int) = bytesField(
        3,
        textField(1, "places") + bytesField(2, bytesField(2, tags.map(Int::toByte).toByteArray())) +
            textField(3, "name") + bytesField(4, textField(1, "Verbier")),
    )
}
