package skimapper.job

import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")
private val FREERIDE_WORD = Regex("(?<!\\p{L})itineraires?(?!\\p{L})", RegexOption.IGNORE_CASE)

/**
 * Whether a [name] from OpenSkiData has the word "itinéraire", which French-speaking resorts use for ski routes that aren't
 * groomed. The rule is in docs/features/032-freeride-runs.md.
 */
internal fun isNamedAsFreeride(name: String?): Boolean =
    FREERIDE_WORD.containsMatchIn(Normalizer.normalize(name.orEmpty(), Normalizer.Form.NFD).replace(MARKS, ""))
