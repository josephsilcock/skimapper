package skimapper.job

import java.text.Normalizer

/** What a note in a run's or lift's name says if it is closed, with a line for each language. A space matches any space. */
private val CLOSED_WORDS = listOf(
    "closed|disused|inactive|decommissioned|out of service", // English
    "fermée?s?", // French
    "stillgelegt(e[mnrs]?)?|geschlossen(e[mnrs]?)?|au(ß|ẞ|ss)er betrieb", // German. Capitals can have "ẞ" or "SS", and Swiss spelling has "ss"
    "chius[oaie]|dismess[oaie]|abbandonat[oaie]|abbandono|in disuso", // Italian
    "abandon\\p{L}+", // English, French, Spanish and Romanian. "Abandon" by itself can be part of a real name
    "nieczynn[yaei]", // Polish
    "nefunkční|nefunkcni", // Czech
    "нефункциониращ[аои]?|не работ(ает|ают)", // Bulgarian and Russian
    "не працю(є|ють)", // Ukrainian
)

/** Chinese, Japanese and Korean, which don't put spaces between words. */
private const val CLOSED_WORDS_WITHOUT_SPACES = "废弃|休止|廃線|撤去|철거"

private const val LETTER = "[\\p{L}\\p{M}]"
private val CLOSED = Regex(
    "(?<!$LETTER)(${CLOSED_WORDS.joinToString("|").replace(" ", "[\\s\\p{Z}]+")})(?!$LETTER)|$CLOSED_WORDS_WITHOUT_SPACES",
    RegexOption.IGNORE_CASE,
)

/**
 * Whether a [name] from OpenSkiData has a note in brackets that says it is closed. The rule is in
 * docs/features/090-runs-named-as-closed.md.
 */
internal fun isNamedAsClosed(name: String?): Boolean {
    var depth = 0
    val notes = Normalizer.normalize(name.orEmpty(), Normalizer.Form.NFC).map { character ->
        when (character) {
            '(', '[', '（' -> depth++
            ')', ']', '）' -> if (depth > 0) depth--
            else -> if (depth > 0) return@map character
        }
        '|' // Keeps each note apart from the next.
    }
    return CLOSED.containsMatchIn(notes.joinToString(""))
}
