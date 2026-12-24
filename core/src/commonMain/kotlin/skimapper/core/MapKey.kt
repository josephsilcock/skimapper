package skimapper.core

/** One entry in the key: a sample of a line on the map, and what it means. [id] is also its identifier for tests. */
data class KeyEntry(val id: String, val words: String, val line: KeyLine)

/** How to draw a sample. Sizes are in points on iPhone and density-independent pixels on Android. */
data class KeyLine(
    /** Red, green and blue in one number. */
    val colour: Int,
    val width: Double,
    /** The lengths of a dash and the gap after it, or empty for an unbroken line. */
    val dashes: List<Double> = emptyList(),
) {
    companion object {
        /** The map's land colour. Samples are drawn on it, so that the dark ones can be seen in dark mode. */
        const val BACKGROUND = 0xf6f7f5

        // The map style has the same colours and dashes for these.
        internal val LIFT = KeyLine(colour = 0x374151, width = 2.0, dashes = listOf(6.0, 4.0))
        internal val ROUTE = KeyLine(colour = 0xdf52df, width = 10.0)

        internal fun run(colour: RunColour) = KeyLine(colour.rgb, width = 4.0)
    }
}

/** Only what is on the map: the difficulties that occur, easiest first, then lifts and the route. */
internal fun mapKey(resort: ResortFile, hasRoute: Boolean): List<KeyEntry> = buildList {
    for (difficulty in resort.runs.map { it.difficulty }.distinct().sorted()) {
        val sign = signFor(difficulty, resort.country)
        add(KeyEntry("key-${difficulty.name.lowercase()}", sign.words, KeyLine.run(sign.colour)))
    }
    if (resort.lifts.isNotEmpty()) add(KeyEntry("key-lift", Wording.LIFT, KeyLine.LIFT))
    if (hasRoute) add(KeyEntry("key-route", Wording.ROUTE, KeyLine.ROUTE))
}
