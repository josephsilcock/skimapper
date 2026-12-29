package skimapper.job

import kotlinx.serialization.json.Json
import skimapper.core.PackageManifest
import skimapper.core.PeakFile
import skimapper.core.ResortFile
import skimapper.core.ResortFormatException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Checks that the core agrees with the examples that the server's tests check against the JSON Schemas. */
class FormatExamplesTest {
    private val examples = Path(checkNotNull(System.getenv("FORMAT_EXAMPLES")) { "FORMAT_EXAMPLES isn't set" })

    private fun examples(folder: String): List<Path> =
        examples.resolve(folder).listDirectoryEntries("*.json").also { assertTrue(it.isNotEmpty(), folder) }

    private fun assertSameValues(file: Path, written: ByteArray) =
        assertEquals(Json.parseToJsonElement(file.readText()), Json.parseToJsonElement(written.decodeToString()), "$file")

    @Test
    fun readsAndWritesEveryValidResortFile() {
        for (file in examples("resort/valid")) assertSameValues(file, ResortFile.decode(file.readBytes()).encode())
    }

    @Test
    fun readsAndWritesEveryValidManifest() {
        for (file in examples("manifest/valid")) assertSameValues(file, PackageManifest.decode(file.readBytes()).encode())
    }

    @Test
    fun readsAndWritesEveryValidListOfPeaks() {
        for (file in examples("peaks/valid")) assertSameValues(file, PeakFile.decode(file.readBytes()).encode())
    }

    @Test
    fun refusesEveryInvalidListOfPeaks() {
        for (file in examples("peaks/invalid")) {
            assertFailsWith<IllegalArgumentException>("$file") { PeakFile.decode(file.readBytes()) }
        }
    }

    @Test
    fun refusesEveryInvalidResortFile() {
        for (file in examples("resort/invalid")) {
            assertFailsWith<ResortFormatException>("$file") { ResortFile.decode(file.readBytes()) }
        }
    }

    @Test
    fun refusesEveryInvalidManifest() {
        for (file in examples("manifest/invalid")) {
            assertFailsWith<IllegalArgumentException>("$file") { PackageManifest.decode(file.readBytes()) }
        }
    }
}
