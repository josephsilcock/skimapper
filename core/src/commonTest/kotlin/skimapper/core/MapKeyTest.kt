package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MapKeyTest {
    private fun runs(vararg difficulties: Difficulty) =
        difficulties.mapIndexed { index, difficulty -> run("run-$index", at(0, 1), at(0, 0), difficulty = difficulty) }

    private fun keyOf(runs: List<Run>, lifts: List<Lift> = emptyList(), hasRoute: Boolean = false, country: String? = null) =
        mapKey(resort(at(0, 0), at(0, 1), runs, lifts).copy(country = country), hasRoute)

    private val lift = lift("lift", at(0, 0), at(0, 1))

    @Test
    fun listsEveryDifficultyEasiestFirstThenLiftsAndTheRoute() {
        val key = keyOf(runs(*Difficulty.entries.reversed().toTypedArray()), listOf(lift), hasRoute = true)
        assertEquals(
            listOf(
                "key-novice" to "Green (novice)",
                "key-easy" to "Blue (easy)",
                "key-intermediate" to "Red (intermediate)",
                "key-advanced" to "Black (advanced)",
                "key-expert" to "Black (expert)",
                "key-lift" to "Lift",
                "key-route" to "Route",
            ),
            key.map { it.id to it.words },
        )
        assertEquals(listOf(KeyLine.LIFT, KeyLine.ROUTE), key.takeLast(2).map { it.line })
    }

    @Test
    fun leavesOutWhatIsNotOnTheMap() {
        val key = keyOf(runs(Difficulty.ADVANCED, Difficulty.EASY, Difficulty.ADVANCED))
        assertEquals(listOf("key-easy", "key-advanced"), key.map { it.id })
        assertEquals(listOf("key-lift"), keyOf(runs = emptyList(), lifts = listOf(lift)).map { it.id })
    }

    @Test
    fun usesTheCountrysColoursAndWords() {
        val key = keyOf(runs(Difficulty.EASY, Difficulty.INTERMEDIATE), country = "US")
        assertEquals(
            listOf(
                KeyEntry("key-easy", "Green (easy)", KeyLine.run(RunColour.GREEN)),
                KeyEntry("key-intermediate", "Blue (intermediate)", KeyLine.run(RunColour.BLUE)),
            ),
            key,
        )
    }
}
