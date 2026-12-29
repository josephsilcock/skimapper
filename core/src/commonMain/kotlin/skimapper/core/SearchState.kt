package skimapper.core

/**
 * What the user is searching for, and what they have chosen: a run or lift to look at, the ends and limit of a route, the
 * height of the sheet, and whether it shows the map's key. Each function returns the state after something the user does.
 * The ones that can start to find a route need the user's location as it is now.
 *
 * It can hold the user's position, so it must never be saved, logged or sent anywhere.
 */
class SearchState private constructor(
    private val source: Source,
    /** What a result will be used for, or null while search is closed. */
    private val purpose: Purpose?,
    /** Exactly as typed. */
    val text: String,
    val results: List<SearchResult>,
    private val selection: SearchResult?,
    val route: RoutePlan,
    val focus: MapFocus,
    val overlay: MapOverlay,
    /** The last result chosen, or null. */
    val choice: Choice?,
    /** The last thing cleared, or null if there is none or the user has since opened search. */
    val clearing: Clearing?,
    /** The last place that the list had to scroll to because of a route or a message, or null. */
    val listMove: ListMove?,
    /** The last time the key opened or closed, or null if there is none or something else has since moved a screen reader. */
    val keyMove: KeyMove?,
    private val isKeyOpen: Boolean,
    height: SheetHeight,
    /** Why [RoutePlan.request] is being found, or the last one was. */
    private val reason: Reason,
) {
    private enum class Reason {
        /** The user chose an end. */
        END,

        /** The user's location became good enough. */
        POSITION,

        /** The user chose a limit or updated the route, when there was no route. */
        CHANGE,

        /** The same, in place of a route that was showing. */
        REPLACEMENT,
    }

    private enum class Purpose(val prompt: String) {
        SELECT(Wording.SEARCH),
        START(Wording.CHOOSE_START),
        END(Wording.CHOOSE_END),
    }

    private class Source(val resort: ResortFile, val openingArea: MapArea, val limits: LimitStore) {
        val search = ResortSearch(resort)
        val finder = RouteFinder(resort)

        fun results(purpose: Purpose?, text: String): List<SearchResult> = when (purpose) {
            Purpose.START -> if (text.isEmpty()) listOf(SearchResult.MY_LOCATION) else search.findEnds(text)
            Purpose.END -> search.findEnds(text)
            Purpose.SELECT, null -> search.find(text)
        }
    }

    internal constructor(resort: ResortFile, openingArea: MapArea, limits: LimitStore) : this(
        Source(resort, openingArea, limits),
        purpose = null,
        text = "",
        results = emptyList(),
        selection = null,
        route = RoutePlan(resort, limits.read()),
        focus = MapFocus(openingArea),
        overlay = MapOverlay(highlighted = emptyList(), route = emptyList()),
        choice = null,
        clearing = null,
        listMove = null,
        keyMove = null,
        isKeyOpen = false,
        height = SheetHeight.MIDDLE,
        reason = Reason.END,
    )

    /** Whether search covers the screen. */
    val isOpen: Boolean get() = purpose != null

    /** What the text field says while it is empty. */
    val prompt: String get() = (purpose ?: Purpose.SELECT).prompt

    /** Every run and lift, for before a name is typed. Empty while there are results, or when choosing an end of a route. */
    val everything: List<ListSection> =
        if (purpose == Purpose.SELECT && SearchableText(text).isEmpty) source.search.everything else emptyList()

    /** The line above the results: how many there are, or why there are none. */
    val status: String
        get() = when {
            SearchableText(text).isEmpty -> Wording.SEARCH_PROMPT
            results.isEmpty() -> Wording.noMatch(text.trim())
            else -> Wording.resultCount(results.size)
        }

    /** The run or lift to look at, or null. */
    val selected: ListRow? = selection?.row?.copy(id = ElementId.SELECTED)

    /** The sheet is never low without a route, because that would hide planning and messages. */
    val sheet: Sheet = run {
        val hasLow = route.foundSteps.isNotEmpty() || route.request != null && reason == Reason.REPLACEMENT
        Sheet(
            if (hasLow) height else maxOf(height, SheetHeight.MIDDLE),
            if (isKeyOpen) Wording.KEY else route.heading,
            hasLow,
            isKeyOpen,
        )
    }

    /**
     * The identifier of the part of the screen where a screen reader goes after the last choice, clearing or [keyMove], or
     * null.
     */
    val destination: String?
        get() = keyMove?.elementId ?: clearing?.elementId ?: choice?.elementId?.let {
            when {
                it == ElementId.SHEET_HEADING && route.message != null -> ElementId.ROUTE_STATUS
                it == ElementId.ROUTE_STATUS && route.hasBothEnds && route.message == null -> ElementId.SHEET_HEADING
                else -> it
            }
        }

    val key: List<KeyEntry> = mapKey(source.resort, hasRoute = route.foundSteps.isNotEmpty())

    /** What a screen reader calls the button for the key. */
    val keyButtonLabel: String get() = if (isKeyOpen) Wording.CLOSE_KEY else Wording.OPEN_KEY

    fun opened(): SearchState = with(purpose = Purpose.SELECT, clearing = null)

    fun openedForStart(): SearchState = with(purpose = Purpose.START, clearing = null)

    fun openedForEnd(): SearchState = with(purpose = Purpose.END, clearing = null)

    fun typed(text: String): SearchState = with(text = text, results = source.results(purpose, text))

    fun cancelled(): SearchState = with(purpose = null)

    /** If the new [choice] is the user's location, the app then does the same as for the button that shows it. */
    fun chosen(result: SearchResult, location: LocationState): SearchState = when (purpose) {
        Purpose.START -> {
            val current = if (result.isMyLocation) location.chosenAsStart() else location
            planned(route.withStart(result, source.finder, current), ElementId.ROUTE_START, result.isMyLocation)
        }
        Purpose.END -> planned(route.withEnd(result, source.finder, location), ElementId.ROUTE_END)
        Purpose.SELECT, null -> with(
            purpose = null,
            selection = result,
            focus = MapFocus(MapArea.around(lines(result).flatten())),
            choice = Choice(ElementId.SELECTED),
            keyMove = null,
            isKeyOpen = false,
            height = SheetHeight.MIDDLE,
        )
    }

    fun withSheet(height: SheetHeight): SearchState = with(height = height)

    /** The user has tapped the button for the key, which opens and closes it. */
    fun keyTapped(): SearchState = if (isKeyOpen) keyClosed() else withKey(isOpen = true, ElementId.SHEET_HEADING)

    /** The user has closed the key, which brings back what was there before. */
    fun keyClosed(): SearchState = withKey(isOpen = false, ElementId.KEY_BUTTON)

    private fun withKey(isOpen: Boolean, destination: String) = with(isKeyOpen = isOpen, keyMove = KeyMove(destination))

    /** The user has tapped the button that shows their location, which is at the top of the list. */
    fun locationShown(): SearchState = with(isKeyOpen = false, height = SheetHeight.MIDDLE)

    /** Stops looking at the selected run or lift. */
    fun cleared(): SearchState = with(
        selection = null,
        focus = focusWithoutSelection(route),
        clearing = Clearing(Wording.SELECTION_CLEARED, ElementId.SEARCH),
        keyMove = null,
        height = maxOf(sheet.height, SheetHeight.MIDDLE),
    )

    /** Does nothing if the user has changed an end or the limit since the route was asked for. */
    fun answered(answer: RouteAnswer): SearchState {
        if (answer.request !== route.request) return this
        val answered = route.answered(answer)
        val isNew = reason == Reason.END || reason == Reason.POSITION
        val isFound = answered.message == null
        val movesToMessage = !isFound && reason == Reason.END && !isKeyOpen
        return with(
            route = answered,
            focus = if (selection == null) focusWithoutSelection(answered) else focus,
            height = if (isFound && isNew) SheetHeight.MIDDLE else sheet.height,
            listMove = when {
                !isFound -> ListMove(ListMove.Target.MESSAGE, movesToMessage)
                isNew -> ListMove(ListMove.Target.ROUTE, movesScreenReader = false)
                else -> listMove
            },
            isKeyOpen = false,
            keyMove = when {
                // A screen reader is in search, and stays there.
                isKeyOpen && isOpen -> null
                // It could be in the key, which is no longer there.
                isKeyOpen -> KeyMove(if (isFound) ElementId.SHEET_HEADING else ElementId.ROUTE_STATUS)
                movesToMessage -> null
                else -> keyMove
            },
        )
    }

    /** Changes the hardest runs that routes may use, and remembers it for the next time the app opens. */
    fun limited(choice: LimitChoice, location: LocationState): SearchState {
        if (choice.limit == route.limit) return this
        source.limits.save(choice.limit)
        return replanned(route.withLimit(choice.limit, source.finder, location))
    }

    /** Finds the route again from where the user is now. Does nothing if it is already being found. */
    fun routeUpdated(location: LocationState): SearchState =
        if (!route.canUpdate || route.request != null) {
            this
        } else {
            replanned(route.withLimit(route.limit, source.finder, location))
        }

    /**
     * To be called after each change to the user's location. Returns this same object unless the location is the start,
     * and that changes what to show or means that a route can now be found.
     */
    fun locationChanged(location: LocationState): SearchState {
        val changed = route.locationChanged(source.finder, location)
        if (changed === route) return this
        return with(route = changed, reason = if (changed.request === route.request) reason else Reason.POSITION)
    }

    /** Empties both ends. */
    fun routeCleared(): SearchState = with(
        route = route.withoutEnds(),
        focus = if (selection == null && route.hasBothEnds) MapFocus(source.openingArea) else focus,
        clearing = Clearing(Wording.ROUTE_CLEARED, ElementId.ROUTE_START),
        keyMove = null,
    )

    /** Finds the route again without moving the list or the screen reader. */
    private fun replanned(route: RoutePlan): SearchState {
        // While a route is being found the map stays where it is, so that it moves only once.
        val losesRoute = route.request == null && (this.route.request != null || this.route.foundSteps.isNotEmpty())
        return with(
            route = route,
            focus = if (losesRoute && selection == null) MapFocus(source.openingArea) else focus,
            listMove = if (route.message == null) listMove else ListMove(ListMove.Target.MESSAGE, movesScreenReader = false),
            reason = when {
                this.route.request != null -> reason
                this.route.foundSteps.isNotEmpty() -> Reason.REPLACEMENT
                else -> Reason.CHANGE
            },
        )
    }

    private fun planned(route: RoutePlan, chosenEnd: String, isMyLocation: Boolean = false): SearchState {
        // While a route is being found the map stays where it is, so that it moves only once.
        val movesNow = if (route.hasBothEnds) route.request == null else selection != null
        return with(
            purpose = null,
            selection = null,
            route = route,
            focus = if (movesNow) MapFocus(source.openingArea) else focus,
            choice = Choice(
                when {
                    route.request != null -> ElementId.SHEET_HEADING
                    route.message != null -> ElementId.ROUTE_STATUS
                    else -> chosenEnd
                },
                isMyLocation,
            ),
            keyMove = null,
            isKeyOpen = false,
            height = if (route.hasBothEnds) sheet.height else SheetHeight.MIDDLE,
            reason = Reason.END,
        )
    }

    private fun focusWithoutSelection(route: RoutePlan): MapFocus =
        if (route.foundSteps.isEmpty()) {
            MapFocus(source.openingArea)
        } else {
            val area = MapArea.around(routeLine(route.foundSteps) + listOfNotNull(route.foundFrom))
            MapFocus(area, MapFocus.ROUTE_SIDE_MARGIN)
        }

    private fun lines(result: SearchResult): List<List<Point>> =
        source.resort.run { lifts.map { it.id to it.line } + runs.map { it.id to it.line } }
            .filter { (id, _) -> id in result.pieceIds }
            .map { (_, line) -> line }

    /** Opening and closing search both forget what was typed. */
    private fun with(
        purpose: Purpose? = this.purpose,
        text: String = if (purpose == this.purpose) this.text else "",
        results: List<SearchResult> = if (purpose == this.purpose) this.results else source.results(purpose, text),
        selection: SearchResult? = this.selection,
        route: RoutePlan = this.route,
        focus: MapFocus = this.focus,
        choice: Choice? = this.choice,
        clearing: Clearing? = this.clearing,
        listMove: ListMove? = this.listMove,
        keyMove: KeyMove? = this.keyMove,
        isKeyOpen: Boolean = this.isKeyOpen,
        height: SheetHeight = this.sheet.height,
        reason: Reason = this.reason,
    ): SearchState {
        val overlay = if (selection === this.selection && route.foundSteps === this.route.foundSteps) {
            overlay
        } else {
            MapOverlay(selection?.let(::lines).orEmpty(), route.foundSteps)
        }
        return SearchState(
            source, purpose, text, results, selection, route, focus, overlay, choice, clearing, listMove, keyMove,
            isKeyOpen, height, reason,
        )
    }
}

/**
 * A result that the user chose. Each is a new object, for which the list goes to the top. While a route is being found it
 * stays where it is instead, until [SearchState.listMove] says where to go.
 */
class Choice internal constructor(
    /**
     * The identifier of the part of the screen that showed what came of it at the time. It is [ElementId.SHEET_HEADING] if
     * a route had to be found, and [ElementId.ROUTE_STATUS] if there was a message instead. Either can give way to the
     * other later, such as when a position arrives, so [SearchState.destination] says which of them it is now.
     */
    val elementId: String,
    /** Whether the user chose their own location. */
    val isMyLocation: Boolean = false,
)

/** Something that the user cleared. Each is a new object, for which a screen reader is told once. */
class Clearing internal constructor(
    /** For a screen reader to say. */
    val announcement: String,
    /** The identifier of the control where a screen reader should go. */
    val elementId: String,
)

/**
 * Where the map should look. A new one means that the map should move there, even if it is the same place as before. The
 * map stays where the user moved it while this is the same object.
 */
class MapFocus internal constructor(
    /** To fit in view, without zooming in further than [BaseMap.CLOSEST_FOCUS_ZOOM]. */
    val area: MapArea,
    /**
     * The space to leave at the left and right of the area, in points on iPhone and dp on Android.
     * [ScreenLayout.endMargin] is for the top and bottom.
     */
    val sideMargin: Int = SIDE_MARGIN,
) {
    internal companion object {
        const val SIDE_MARGIN = 32

        /** Keeps a route and the words at its ends clear of the location button, which covers a corner of the map. */
        const val ROUTE_SIDE_MARGIN = 84
    }
}

/** What to draw on the map because of what the user chose. It is the same object until that changes. */
class MapOverlay internal constructor(highlighted: List<List<Point>>, route: List<RouteStep>) {
    /** GeoJSON for some of the style's sources, by the names in [MapSource]. */
    val geoJson: Map<String, String> = mapOf(
        MapSource.HIGHLIGHT to highlightGeoJson(highlighted),
        MapSource.ROUTE to routeGeoJson(route),
        MapSource.ROUTE_ENDS to routeEndsGeoJson(route),
    )
}
