package skimapper.core

/** The colours that runs are drawn in. */
internal enum class RunColour(val rgb: Int) {
    GREEN(0x2e8b46),
    BLUE(0x1f6fd1),
    RED(0xd22f27),
    BLACK(0x1a1a1a),
}

/** How a country's signs show one difficulty. */
internal data class Sign(val colour: RunColour, val words: String)

/** [country] is an ISO 3166-1 code, such as "CH". Any country without signs of its own here gets the European ones. */
internal fun signFor(difficulty: Difficulty, country: String?): Sign = when (country) {
    "US", "CA", "AU", "NZ" -> northAmericanSigns
    "JP" -> japaneseSigns
    else -> europeanSigns
}.getValue(difficulty)

private val europeanSigns = mapOf(
    Difficulty.NOVICE to Sign(RunColour.GREEN, "Green (novice)"),
    Difficulty.EASY to Sign(RunColour.BLUE, "Blue (easy)"),
    Difficulty.INTERMEDIATE to Sign(RunColour.RED, "Red (intermediate)"),
    Difficulty.ADVANCED to Sign(RunColour.BLACK, "Black (advanced)"),
    Difficulty.EXPERT to Sign(RunColour.BLACK, "Black (expert)"),
)

private val northAmericanSigns = mapOf(
    Difficulty.NOVICE to Sign(RunColour.GREEN, "Green (novice)"),
    Difficulty.EASY to Sign(RunColour.GREEN, "Green (easy)"),
    Difficulty.INTERMEDIATE to Sign(RunColour.BLUE, "Blue (intermediate)"),
    Difficulty.ADVANCED to Sign(RunColour.BLACK, "Black diamond (advanced)"),
    Difficulty.EXPERT to Sign(RunColour.BLACK, "Double black diamond (expert)"),
)

private val japaneseSigns = europeanSigns + (Difficulty.EASY to Sign(RunColour.GREEN, "Green (easy)"))
