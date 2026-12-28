package skimapper.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The ends and limit that the user has chosen for a route, and the route itself once it has been found.
 *
 * It can hold the user's position, so it must never be saved, logged or sent anywhere.
 */
class RoutePlan private constructor(
    private val resort: ResortFile,
    internal val limit: RouteLimit,
    private val start: SearchResult?,
    private val end: SearchResult?,
    private val outcome: Outcome?,
    /** Where the user was when [outcome] was worked out, if that is what it depends on. */
    internal val foundFrom: Point? = null,
    /** The user has since gone too far from [foundFrom]. */
    private val hasMoved: Boolean = false,
) {
    private sealed interface Outcome {
        class Finding(val request: RouteRequest) : Outcome
        data object SamePlace : Outcome

        /** No route can start where the user is yet, and [problem] says why. */
        class Waiting(val problem: String) : Outcome

        /** Too close to the user for a route. */
        class EndIsClose(val centimetres: Long) : Outcome

        /** [helpful] is the lowest higher limit that has a route, or null if none does. */
        class NoRoute(val helpful: RouteLimit?) : Outcome
        class Found(val route: FoundRoute) : Outcome
    }

    internal constructor(resort: ResortFile, limit: RouteLimit) : this(resort, limit, null, null, null)

    val startButton: RouteButton get() = endButton(ElementId.ROUTE_START, Wording.FROM, Wording.CHOOSE_START, start)
    val endButton: RouteButton get() = endButton(ElementId.ROUTE_END, Wording.TO, Wording.CHOOSE_END, end)
    val limitButton: RouteButton
        get() = RouteButton(ElementId.ROUTE_LIMIT, Wording.HARDEST_RUNS, limit.words(resort.country), detail = null)

    /** What [limitButton] offers. Pass the one chosen to [SearchState.limited]. */
    val limitChoices: List<LimitChoice>
        get() = RouteLimit.entries.map { LimitChoice(it, it.words(resort.country), isCurrent = it == limit) }

    /** Null until both ends are chosen. */
    internal val status: String?
        get() = when (outcome) {
            null -> null
            is Outcome.Finding -> Wording.FINDING_ROUTE
            Outcome.SamePlace -> Wording.SAME_PLACE
            is Outcome.Waiting -> outcome.problem
            is Outcome.EndIsClose -> Wording.endIsClose(outcome.centimetres)
            is Outcome.NoRoute -> outcome.helpful?.let {
                Wording.noRouteWithin(limit.words(resort.country), it.words(resort.country))
            } ?: Wording.NO_ROUTE
            is Outcome.Found -> Wording.stepCount(outcome.route.steps.size)
        }

    /** The words at the top of the sheet. */
    internal val heading: String get() = status.takeIf { message == null } ?: Wording.PLAN_ROUTE

    /** Why there is no route, or null if there is one, it is still being found, or an end hasn't been chosen. */
    val message: String? get() = status.takeIf { outcome !is Outcome.Finding && outcome !is Outcome.Found }

    /** What came of choosing both ends, for a screen reader to say. Null until they are chosen. */
    val announcement: String?
        get() = startRow?.let { "$status. ${it.title}. ${it.detail}." } ?: status

    /**
     * What the list shows between **Clear route** and [steps]. The row called [ElementId.UPDATE_ROUTE], here, in
     * [belowSteps] or in [atLow], is a button that calls [SearchState.routeUpdated]. The list never has two.
     */
    val aboveSteps: List<ListRow>
        get() = listOfNotNull(
            message?.let { ListRow(ElementId.ROUTE_STATUS, it, detail = null) },
            ListRow(ElementId.ROUTE_MOVED, Wording.START_MOVED, detail = null).takeIf { isOutOfDate },
            updateRow.takeIf { isOutOfDate },
            ListRow(ElementId.ROUTE_CAUTION, Wording.START_CAUTION, detail = null)
                .takeIf { place != null || outcome is Outcome.EndIsClose },
        )

    /** What the list shows straight after [steps]. */
    val belowSteps: List<ListRow>
        get() = listOfNotNull(startRow, updateRow.takeIf { canUpdate && !isOutOfDate })

    /**
     * What the sheet shows below its heading at [SheetHeight.LOW]. Text over 1.3 times the normal size is large. The
     * warning then comes first, because not everything fits on a small phone.
     */
    fun atLow(hasLargeText: Boolean): List<ListRow> {
        // It stays while the route is being found again, so that the sheet keeps its height.
        val hasCaution = place != null || outcome is Outcome.Finding && isFromMyLocation
        val words = if (hasLargeText) Wording.START_CHECK else Wording.START_CAUTION
        val caution = listOf(ListRow(ElementId.ROUTE_CAUTION, words, detail = null)).filter { hasCaution }
        val moved = listOf(ListRow(ElementId.ROUTE_MOVED, Wording.START_MOVED_SHORT, detail = null), updateRow)
            .filter { isOutOfDate }
        return if (hasLargeText) caution + moved else moved + caution
    }

    private val place: StartingPlace? get() = (outcome as? Outcome.Found)?.route?.place

    /** Whether to say that the user has moved. */
    private val isOutOfDate: Boolean get() = hasMoved && outcome !is Outcome.Finding

    private val updateRow = ListRow(ElementId.UPDATE_ROUTE, Wording.UPDATE_ROUTE, detail = null)

    /** Whether to offer to find the route again from where the user is now. */
    val canUpdate: Boolean get() = isFromMyLocation && end != null

    /** Whether [message] will change by itself once the user's location is good enough. */
    val isWaitingForLocation: Boolean get() = outcome is Outcome.Waiting

    val canClear: Boolean get() = start != null || end != null

    /** Empty unless a route has been found. */
    val steps: List<ListRow> = foundSteps.mapIndexed { index, step ->
        val number = index + 1
        val row = when (step.kind) {
            StepKind.RUN -> runRow("step-$number", step.name, listOfNotNull(step.difficulty), resort.country)
            StepKind.LIFT -> liftRow("step-$number", step.name)
            StepKind.WALK -> ListRow("step-$number", Wording.WALK, Wording.walkLength(lengthInMetres(step.line)))
        }
        row.copy(title = Wording.numbered(number, row.title))
    }

    /** The route to find now, or null. Pass its answer to [SearchState.answered]. */
    val request: RouteRequest? get() = (outcome as? Outcome.Finding)?.request

    internal val foundSteps: List<RouteStep> get() = (outcome as? Outcome.Found)?.route?.steps.orEmpty()

    internal val isFromMyLocation: Boolean get() = start?.isMyLocation == true

    internal val hasBothEnds: Boolean get() = outcome != null

    internal fun withStart(start: SearchResult, finder: RouteFinder, location: LocationState) =
        planned(limit, start, end, finder, location)

    internal fun withEnd(end: SearchResult, finder: RouteFinder, location: LocationState) =
        planned(limit, start, end, finder, location)

    internal fun withLimit(limit: RouteLimit, finder: RouteFinder, location: LocationState) =
        planned(limit, start, end, finder, location)

    internal fun withoutEnds() = RoutePlan(resort, limit)

    /** Returns this same object if nothing changes. A new position never replaces an answer, or a route being found. */
    internal fun locationChanged(finder: RouteFinder, location: LocationState): RoutePlan = when {
        outcome is Outcome.Waiting ->
            if (location.startProblem == outcome.problem) this else planned(limit, start, end, finder, location)
        foundFrom == null || hasMoved -> this
        location.startPosition.let { it != null && centimetresBetween(foundFrom, it) > NEAR_CENTIMETRES } ->
            RoutePlan(resort, limit, start, end, outcome, foundFrom, hasMoved = true)
        else -> this
    }

    private fun planned(
        limit: RouteLimit,
        start: SearchResult?,
        end: SearchResult?,
        finder: RouteFinder,
        location: LocationState,
    ): RoutePlan {
        val to = end?.point
        if (start == null || to == null) return RoutePlan(resort, limit, start, end, outcome = null)
        if (start.isMyLocation) {
            val problem = location.startProblem
            val from = location.startPosition
            if (problem != null || from == null) {
                return RoutePlan(resort, limit, start, end, Outcome.Waiting(problem ?: Wording.LOCATION_WAITING))
            }
            val distance = centimetresBetween(from, to)
            val outcome = if (distance <= NEAR_CENTIMETRES) {
                Outcome.EndIsClose(distance)
            } else {
                Outcome.Finding(RouteRequest(finder, RouteEnds(from, to), limit, isFromUser = true))
            }
            return RoutePlan(resort, limit, start, end, outcome, foundFrom = from)
        }
        val from = start.point ?: return RoutePlan(resort, limit, start, end, outcome = null)
        val outcome = if (from == to) {
            Outcome.SamePlace
        } else {
            Outcome.Finding(RouteRequest(finder, RouteEnds(from, to), limit))
        }
        return RoutePlan(resort, limit, start, end, outcome)
    }

    internal fun answered(answer: RouteAnswer): RoutePlan {
        val route = answer.route
        val outcome = when {
            route == null -> Outcome.NoRoute(answer.helpful)
            // The best place to start is the end itself.
            route.steps.isEmpty() && route.place != null -> Outcome.EndIsClose(route.place.centimetres)
            else -> Outcome.Found(route)
        }
        return RoutePlan(resort, limit, start, end, outcome, foundFrom, hasMoved)
    }

    private val startRow: ListRow?
        get() = place?.let { place ->
            val label = resort.rowOf(place.id).label
            val isLift = resort.lifts.any { it.id == place.id }
            ListRow(
                ElementId.ROUTE_STARTS_AT,
                if (isLift) Wording.startsAt(label) else Wording.startsOn(label),
                Wording.metresAwayWhenFound(place.centimetres),
            )
        }

    private fun endButton(id: String, heading: String, prompt: String, end: SearchResult?) =
        RouteButton(id, heading, end?.row?.title ?: prompt, end?.row?.detail)

    private companion object {
        /** Ends closer to the user than this need no route, and moving less than this doesn't put a route out of date. */
        const val NEAR_CENTIMETRES = 50 * 100L
    }
}

/** A button that chooses an end of the route or its limit. [id] is also its identifier for tests. */
class RouteButton internal constructor(val id: String, val heading: String, val title: String, val detail: String?) {
    /** Everything in the button, for screen readers. */
    val label: String get() = listOfNotNull(heading, title, detail).joinToString(", ")
}

/** One search for a route. */
class RouteRequest internal constructor(
    private val finder: RouteFinder,
    private val ends: RouteEnds,
    private val limit: RouteLimit,
    /** Whether the start is where the user is, and not a point of the resort. */
    private val isFromUser: Boolean = false,
) {
    /** Runs in the background. */
    suspend fun find(): RouteAnswer = withContext(Dispatchers.Default) {
        val places = if (isFromUser) finder.placesNear(ends.start) else null
        fun find(limit: RouteLimit): FoundRoute? =
            if (places == null) {
                finder.find(ends, limit)?.let { FoundRoute(it) }
            } else {
                finder.findFrom(places, ends.end, limit)
            }
        val route = find(limit)
        val helpful = if (route == null) limit.higher.find { find(it) != null } else null
        RouteAnswer(this@RouteRequest, route, helpful)
    }
}

/** [route] is null if there is none. Then [helpful] is the lowest higher limit that has one, or null if none does. */
class RouteAnswer internal constructor(
    internal val request: RouteRequest,
    internal val route: FoundRoute?,
    internal val helpful: RouteLimit?,
) {
    internal val steps: List<RouteStep>? get() = route?.steps
}
