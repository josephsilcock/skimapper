package skimapper.core

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackageStoreTest {
    private val directory = temporaryDirectory()
    private val source = FakePackage()
    private val stored = Path(directory, "test")

    /** A new store each time, as after closing and reopening the app. */
    private fun launch(): Boolean {
        source.copied.clear()
        return PackageStore(source, directory, "test").prepare()
    }

    private fun assertStored() {
        for ((path, bytes) in source.files) assertEquals(bytes.decodeToString(), readFile(Path(stored, path)).decodeToString())
    }

    @Test
    fun checksumsAreSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256("abc".encodeToByteArray()))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha256(ByteArray(0)))
    }

    @Test
    fun copiesOnTheFirstLaunchOnly() {
        assertTrue(launch())
        assertStored()

        assertFalse(launch())
        assertEquals(emptyList(), source.copied)
        assertStored()
    }

    @Test
    fun copiesAgainIfAFileIsMissing() {
        launch()
        SystemFileSystem.delete(Path(stored, "folder/b.txt"))

        assertTrue(launch())
        assertStored()
        assertFalse(launch())
    }

    @Test
    fun copiesAgainIfAFileIsDamaged() {
        launch()
        writeFile(Path(stored, "a.txt"), "fXrst")

        assertTrue(launch())
        assertStored()
    }

    @Test
    fun copiesAgainIfTheManifestIsDamaged() {
        launch()
        writeFile(Path(stored, PackageManifest.PATH), "{")

        assertTrue(launch())
        assertStored()
    }

    @Test
    fun replacesADifferentVersion() {
        launch()
        source.version = "2"
        source.files.remove("a.txt")

        assertTrue(launch())
        assertStored()
        assertFalse(SystemFileSystem.exists(Path(stored, "a.txt")), "Files from the old version should be gone")
    }

    @Test
    fun startsAgainAfterAnInterruptedCopy() {
        source.failOn = "folder/b.txt"
        assertFails { launch() }
        assertFalse(SystemFileSystem.exists(stored), "A part-made copy must not count")

        source.failOn = null
        assertTrue(launch())
        assertEquals(source.files.keys.toList(), source.copied, "Every file should be copied again")
        assertStored()
        assertFalse(launch())
    }

    @Test
    fun keepsTheBaseMapsAreaInTheManifest() {
        source.area = MapArea(west = 7.1, south = 46.0, east = 7.4, north = 46.2)
        assertTrue(launch())

        val manifest = PackageManifest.decode(readFile(Path(stored, PackageManifest.PATH)))
        assertEquals(source.area, manifest.baseMapArea)
        assertFalse(launch())

        for (fault in PackageFault.entries - PackageFault.ONLINE_FONT) {
            val faulty = FaultyPackageSource(source, fault).read(PackageManifest.PATH)
            assertEquals(source.area, PackageManifest.decode(faulty).baseMapArea, fault.option)
        }
    }

    @Test
    fun rejectsASourceFileThatDoesNotMatchItsChecksum() {
        val damaged = object : PackageSource {
            override fun read(path: String) =
                if (path == "a.txt") "damaged".encodeToByteArray() else source.read(path)
        }
        assertFails { PackageStore(damaged, directory, "test").prepare() }
        assertFalse(SystemFileSystem.exists(stored))
    }
}
