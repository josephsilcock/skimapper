package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SignsTest {
    private val green = RunColour.GREEN
    private val blue = RunColour.BLUE
    private val red = RunColour.RED
    private val black = RunColour.BLACK

    private val european = listOf(
        green to "Green (novice)",
        blue to "Blue (easy)",
        red to "Red (intermediate)",
        black to "Black (advanced)",
        black to "Black (expert)",
    )

    private fun signsIn(country: String?) = Difficulty.entries.map { signFor(it, country).run { colour to words } }

    @Test
    fun europeAndCountriesThatAreNotListedShareTheSameSigns() {
        for (country in listOf("CH", "FR", "ZZ", "", null)) assertEquals(european, signsIn(country), "$country")
    }

    @Test
    fun northAmericaAustraliaAndNewZealandShareTheirSigns() {
        val expected = listOf(
            green to "Green (novice)",
            green to "Green (easy)",
            blue to "Blue (intermediate)",
            black to "Black diamond (advanced)",
            black to "Double black diamond (expert)",
        )
        for (country in listOf("US", "CA", "AU", "NZ")) assertEquals(expected, signsIn(country), country)
    }

    @Test
    fun japanHasItsOwnSigns() {
        val expected = listOf(
            green to "Green (novice)",
            green to "Green (easy)",
            red to "Red (intermediate)",
            black to "Black (advanced)",
            black to "Black (expert)",
        )
        assertEquals(expected, signsIn("JP"))
    }
}
