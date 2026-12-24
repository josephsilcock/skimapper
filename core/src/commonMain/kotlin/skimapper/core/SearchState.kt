package skimapper.core

/**
 * What the user is searching for and what they have selected. Each function returns the state after something the user
 * does.
 */
class SearchState private constructor(
    private val source: Source,
    /** Whether search covers the screen. */
    val isOpen: Boolean,
    /** Exactly as typed. */
    val text: String,
    val results: List<SearchResult>,
    /** The chosen result, or null. */
    val selected: ListRow?,
    val focus: MapFocus,
) {
    private class Source(val resort: ResortFile, val openingFocus: MapFocus) {
        val search = ResortSearch(resort)
    }

    internal constructor(resort: ResortFile, openingArea: MapArea) :
        this(Source(resort, MapFocus(openingArea, highlightGeoJson(emptyList()))))

    private constructor(source: Source) : this(source, false, "", emptyList(), null, source.openingFocus)

    /** The line above the results: how many there are, or why there are none. */
    val status: String
        get() = when {
            SearchableText(text).isEmpty -> Wording.SEARCH_PROMPT
            results.isEmpty() -> Wording.noMatch(text.trim())
            else -> Wording.resultCount(results.size)
        }

    fun opened(): SearchState = with(isOpen = true)

    fun typed(text: String): SearchState = with(isOpen, text, source.search.find(text))

    fun cancelled(): SearchState = with(isOpen = false)

    fun chosen(result: SearchResult): SearchState {
        val lines = source.resort.run { lifts.map { it.id to it.line } + runs.map { it.id to it.line } }
            .filter { (id, _) -> id in result.pieceIds }
            .map { (_, line) -> line }
        return with(
            isOpen = false,
            selected = result.row.copy(id = ElementId.SELECTED),
            focus = MapFocus(MapArea.around(lines.flatten()), highlightGeoJson(lines)),
        )
    }

    fun cleared(): SearchState =
        with(isOpen, selected = null, focus = source.openingFocus.run { MapFocus(area, highlightGeoJson) })

    /** Opening and closing search both forget what was typed. */
    private fun with(
        isOpen: Boolean,
        text: String = "",
        results: List<SearchResult> = emptyList(),
        selected: ListRow? = this.selected,
        focus: MapFocus = this.focus,
    ) = SearchState(source, isOpen, text, results, selected, focus)
}

/**
 * What the map should show. A new one means that the map should move there, even if it is the same place as before. The
 * map stays where the user moved it while this is the same object.
 */
class MapFocus internal constructor(
    /** To fit in view, without zooming in further than [BaseMap.CLOSEST_FOCUS_ZOOM]. */
    val area: MapArea,
    /** GeoJSON for the style's source called [MapSource.HIGHLIGHT]. */
    val highlightGeoJson: String,
)
