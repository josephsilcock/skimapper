package skimapper.job

import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsTest {
    @Test
    fun everySettingsFileInTheRepositoryCanBeRead() {
        val data = Path(checkNotNull(System.getenv("RESORT_DATA")) { "RESORT_DATA isn't set" })
        val resorts = resortIds(data)
        assertTrue(resorts.isNotEmpty())
        for (id in resorts) readSettings(data, id)
    }

    private val commands = listOf(
        listOf("build"),
        listOf("base-map", "--pmtiles", "/bin/echo", "--date", "20261223"),
        listOf("package"),
    )

    private fun Workspace.addResort(id: String) {
        val bottom = At(0, 0, 1000)
        val top = At(0, 1000, 1300)
        val middle = At(400, 500, 1150)
        sources(listOf(sourceRun("Run", top, middle, bottom)), listOf(sourceLift("Lift", bottom, top)))
        settings(id, bottom, middle)
    }

    @Test
    fun everyCommandRefusesABadId() {
        for (id in listOf("Les Arcs", "Verbier", "les_arcs", "les--arcs", "-arcs", "arcs-")) {
            val workspace = Workspace()
            workspace.addResort(id)
            val file = workspace.data.resolve(id).resolve("settings.json")
            for (command in commands) {
                assertEquals(1, workspace.run(*command.toTypedArray()))
                assertContains(
                    workspace.output.joinToString("\n"),
                    "$file: the ID must be lower-case letters a to z and digits, with single hyphens between words, " +
                        "such as crans-montana",
                )
            }
        }
    }

    @Test
    fun acceptsGoodIdsEvenBesideABadOne() {
        val workspace = Workspace()
        val good = listOf("verbier", "crans-montana", "4-vallees")
        for (id in good + "les_arcs") workspace.addResort(id)
        assertEquals(1, workspace.run("build"))
        assertContains(workspace.output.last(), "Not built: les_arcs")
        for (id in good) assertTrue(workspace.data.resolve(id).resolve(RESORT_FILE).exists(), id)
        assertFalse(workspace.data.resolve("les_arcs").resolve(RESORT_FILE).exists())
    }

    @Test
    fun settingsThatCannotBeReadAreAFault() {
        val workspace = Workspace()
        workspace.addResort("test")
        val file = workspace.data.resolve("test/settings.json")
        file.deleteExisting()
        file.createDirectories()
        val holdBack = listOf("--results", workspace.data.resolve("outcomes.json").toString(), "--hold-back")
        for (command in commands + listOf(listOf("build") + holdBack, listOf("package") + holdBack)) {
            assertEquals(1, workspace.run(*command.toTypedArray()))
            assertContains(workspace.output.joinToString("\n"), "$file can't be read")
        }
    }
}
