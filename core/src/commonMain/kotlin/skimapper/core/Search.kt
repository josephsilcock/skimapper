package skimapper.core

/** A named run or lift. [pieceIds] are the IDs in the resort file of the runs or lifts it stands for, in file order. */
class SearchResult internal constructor(val row: ListRow, val pieceIds: List<String>)

/** Finds a resort's runs and lifts by name. The data often splits one run into pieces, which become one result. */
internal class ResortSearch(resort: ResortFile) {
    private class Piece(val id: String, val name: String, val line: List<Point>, val difficulty: Difficulty?)

    private class Entry(val name: SearchableText, val result: SearchResult)

    /** In the order to show equally good matches in. */
    private val entries: List<Entry>

    init {
        val lifts = resort.lifts.mapNotNull { lift -> lift.name?.let { Piece(lift.id, it, lift.line, null) } }
        val runs = resort.runs.mapNotNull { run -> run.name?.let { Piece(run.id, it, run.line, run.difficulty) } }
        val results = joined(lifts).map { pieces -> result(pieces) { id, name -> liftRow(id, name) } } +
            joined(runs).map { pieces ->
                result(pieces) { id, name -> runRow(id, name, pieces.mapNotNull { it.difficulty }, resort.country) }
            }
        // Sorting keeps the lifts first where the names are equal.
        entries = results.map { Entry(SearchableText(it.row.title), it) }
            .sortedWith(compareBy({ it.result.row.title.length }, { it.name.text }))
    }

    /** The best matches first, or nothing if [text] has no letters or digits. */
    fun find(text: String): List<SearchResult> {
        val typed = SearchableText(text)
        if (typed.isEmpty) return emptyList()
        return entries.mapNotNull { entry -> entry.name.match(typed)?.let { it to entry.result } }
            .sortedBy { (match, _) -> match }
            .map { (_, result) -> result }
    }

    private fun result(pieces: List<Piece>, row: (id: String, name: String) -> ListRow) =
        SearchResult(row("result-${pieces.first().id}", pieces.first().name), pieces.map { it.id })

    /** Groups pieces that have the same name and are each close to another piece in the group. */
    private fun joined(pieces: List<Piece>): List<List<Piece>> = pieces.groupBy { it.name }.values.flatMap { sameName ->
        val groups = mutableListOf<List<Piece>>()
        for (piece in sameName) {
            val near = groups.filter { group -> group.any { areWithin(JOIN_METRES, it.line, piece.line) } }
            groups -= near.toSet()
            groups += near.flatten() + piece
        }
        groups.map { group -> sameName.filter { it in group } }.sortedBy { sameName.indexOf(it.first()) }
    }

    private companion object {
        const val JOIN_METRES = 100.0
    }
}

/** Best first. */
internal enum class Match { WHOLE_NAME, START_OF_NAME, STARTS_OF_WORDS, ANYWHERE }

/** Text without the differences that a search ignores: capitals, accents, and what separates the words. */
internal class SearchableText(original: String) {
    /** The words, with one space between them. */
    val text: String = buildString {
        var isBetweenWords = false
        for (character in decomposed(original.lowercase())) {
            when {
                character in ACCENTS -> Unit
                character.isLetterOrDigit() || character.category in MARKS -> {
                    if (isBetweenWords && isNotEmpty()) append(' ')
                    isBetweenWords = false
                    append(PLAIN_LETTERS[character] ?: character)
                }
                else -> isBetweenWords = true
            }
        }
    }
    val isEmpty: Boolean get() = text.isEmpty()

    /** How well this name matches what was [typed], or null if it doesn't. */
    fun match(typed: SearchableText): Match? {
        val words = typed.text.split(' ')
        return when {
            !words.all { it in text } -> null
            text == typed.text -> Match.WHOLE_NAME
            text.startsWith(typed.text) -> Match.START_OF_NAME
            words.all { " $it" in " $text" } -> Match.STARTS_OF_WORDS
            else -> Match.ANYWHERE
        }
    }

    private companion object {
        /** The accents that Latin, Greek and Cyrillic letters decompose into. */
        val ACCENTS = '\u0300'..'\u036f'

        /** Vowel signs and similar marks, which are part of the word in scripts such as Japanese and Hindi. */
        val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)

        /** Letters that Unicode doesn't treat as a plain letter with an accent. */
        val PLAIN_LETTERS = mapOf(
            'ø' to "o", 'æ' to "ae", 'œ' to "oe", 'ß' to "ss", 'ł' to "l",
            'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i", 'ς' to "σ",
        )
    }
}

/** Splits accented letters into a plain letter and its accents, which is Unicode's normalisation form D. */
internal expect fun decomposed(text: String): String
