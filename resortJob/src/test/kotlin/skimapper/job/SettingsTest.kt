package skimapper.job

import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertTrue

class SettingsTest {
    @Test
    fun everySettingsFileInTheRepositoryCanBeRead() {
        val data = Path(checkNotNull(System.getenv("RESORT_DATA")) { "RESORT_DATA isn't set" })
        val resorts = resortIds(data)
        assertTrue(resorts.isNotEmpty())
        for (id in resorts) readSettings(data, id)
    }
}
