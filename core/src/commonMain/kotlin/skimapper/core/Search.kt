package skimapper.core

import kotlin.math.roundToLong

/**
 * A named run or lift, or one end of it. [pieceIds] are the IDs in the resort file of the runs or lifts it stands for, in
 * file order. [point] is where the end is, or null for the whole run or lift.
 */
class SearchResult internal constructor(val row: ListRow, val pieceIds: List<String>, internal val point: Point? = null) {
    internal val isMyLocation: Boolean get() = this === MY_LOCATION

    internal companion object {
        /** Where the user is, whether or not that is known. */
        val MY_LOCATION =
            SearchResult(ListRow(ElementId.RESULT_MY_LOCATION, Wording.MY_LOCATION, detail = null), pieceIds = emptyList())
    }
}

/** A run or lift in the full list. Its [row] is about one piece, and [result] is what choosing it selects. */
class ListedItem internal constructor(val row: ListRow, val result: SearchResult)

/** A part of the full list. It always has rows. */
class ListSection internal constructor(val heading: String, val items: List<ListedItem>)

/** Finds a resort's runs and lifts by name. The data often splits one run into pieces, which become one result. */
internal class ResortSearch(private val resort: ResortFile) {
    private class Piece(val id: String, val name: String, val line: List<Point>, val difficulty: Difficulty?)

    private class Entry(val name: SearchableText, val result: SearchResult, val ends: List<SearchResult>)

    private enum class End(val idSuffix: String, val title: (String) -> String) {
        TOP("-top", Wording::topOf),
        BOTTOM("-bottom", Wording::bottomOf),
    }

    /** In the order to show equally good matches in. */
    private val entries: List<Entry>

    /** Every run and lift, in file order. */
    val everything: List<ListSection>

    init {
        val lifts = resort.lifts.mapNotNull { lift -> lift.name?.let { Piece(lift.id, it, lift.line, null) } }
        val runs = resort.runs.mapNotNull { run -> run.name?.let { Piece(run.id, it, run.line, run.difficulty) } }
        val liftEntries = joined(lifts).map { pieces ->
            entry(liftRow(resultId(pieces), pieces.first().name), pieces, from = End.BOTTOM, to = End.TOP)
        }
        val runEntries = joined(runs).map { pieces ->
            val difficulties = pieces.mapNotNull { it.difficulty }
            val row = runRow(resultId(pieces), pieces.first().name, difficulties, resort.country)
            entry(row, pieces, from = End.TOP, to = End.BOTTOM)
        }
        // Sorting keeps the lifts first where the names are equal.
        entries = (liftEntries + runEntries)
            .sortedWith(compareBy({ it.result.row.title.length }, { it.name.text }))

        val resultOf = entries.flatMap { entry -> entry.result.pieceIds.map { it to entry.result } }.toMap()
        fun listed(row: ListRow) = ListedItem(row, resultOf[row.id] ?: SearchResult(row, listOf(row.id)))
        everything = listOf(
            ListSection(Wording.LIFTS_HEADING, resort.lifts.map { listed(liftRow(it.id, it.name)) }),
            ListSection(
                Wording.RUNS_HEADING,
                resort.runs.map { listed(runRow(it.id, it.name, listOf(it.difficulty), resort.country)) },
            ),
        ).filter { it.items.isNotEmpty() }
    }

    /** The best matches first, or nothing if [text] has no letters or digits. */
    fun find(text: String): List<SearchResult> = matches(text).map { it.result }

    /** The same matches in the same order, but as the two ends of each. The end to start from comes first. */
    fun findEnds(text: String): List<SearchResult> = matches(text).flatMap { it.ends }

    private fun matches(text: String): List<Entry> {
        val typed = SearchableText(text)
        if (typed.isEmpty) return emptyList()
        return entries.mapNotNull { entry -> entry.name.match(typed)?.let { it to entry } }
            .sortedBy { (match, _) -> match }
            .map { (_, entry) -> entry }
    }

    private fun resultId(pieces: List<Piece>) = "result-${pieces.first().id}"

    /** [from] and [to] are the names of its ends in the direction of travel. */
    private fun entry(row: ListRow, pieces: List<Piece>, from: End, to: End): Entry {
        val ids = pieces.map { it.id }
        val points = travelEnds(pieces)
        return Entry(
            SearchableText(row.title),
            SearchResult(row, ids),
            listOf(from to points.start, to to points.end).map { (end, point) ->
                SearchResult(ListRow(row.id + end.idSuffix, end.title(row.title), row.detail), ids, point)
            },
        )
    }

    /**
     * Where a run or lift starts and ends, in the direction of travel. Pieces can branch, so of all the ways from the start
     * of one piece to the end of another, this is the one whose shortest route along the pieces is longest.
     */
    private fun travelEnds(pieces: List<Piece>): RouteEnds {
        pieces.singleOrNull()?.let { return RouteEnds(it.line.first(), it.line.last()) }
        // Runs all have the same speed, so the quickest route along them is the shortest.
        val finder = RouteFinder(
            resort.copy(
                runs = pieces.map { Run(it.id, it.name, Difficulty.EASY, it.line) },
                lifts = emptyList(),
                walkingLinks = emptyList(),
            ),
        )
        return pieces.flatMap { first -> pieces.map { last -> RouteEnds(first.line.first(), last.line.last()) } }
            // In whole millimetres, so that every phone sees the same ties. The first of a tie wins.
            .maxBy { ends -> finder.find(ends)?.let { (lengthInMetres(routeLine(it)) * 1000).roundToLong() } ?: -1 }
    }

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
