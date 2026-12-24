package skimapper.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The ends and limit that the user has chosen for a route, and the route itself once it has been found. */
class RoutePlan private constructor(
    private val resort: ResortFile,
    internal val limit: RouteLimit,
    private val start: SearchResult?,
    private val end: SearchResult?,
    private val outcome: Outcome?,
) {
    private sealed interface Outcome {
        class Finding(val request: RouteRequest) : Outcome
        data object SamePlace : Outcome

        /** [helpful] is the lowest higher limit that has a route, or null if none does. */
        class NoRoute(val helpful: RouteLimit?) : Outcome
        class Found(val steps: List<RouteStep>) : Outcome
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
    val status: String?
        get() = when (outcome) {
            null -> null
            is Outcome.Finding -> Wording.FINDING_ROUTE
            Outcome.SamePlace -> Wording.SAME_PLACE
            is Outcome.NoRoute -> outcome.helpful?.let {
                Wording.noRouteWithin(limit.words(resort.country), it.words(resort.country))
            } ?: Wording.NO_ROUTE
            is Outcome.Found -> Wording.stepCount(outcome.steps.size)
        }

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

    internal val foundSteps: List<RouteStep> get() = (outcome as? Outcome.Found)?.steps.orEmpty()

    internal val hasBothEnds: Boolean get() = outcome != null

    internal fun withStart(start: SearchResult, finder: RouteFinder) = planned(limit, start, end, finder)

    internal fun withEnd(end: SearchResult, finder: RouteFinder) = planned(limit, start, end, finder)

    internal fun withLimit(limit: RouteLimit, finder: RouteFinder) = planned(limit, start, end, finder)

    internal fun withoutEnds() = RoutePlan(resort, limit)

    private fun planned(limit: RouteLimit, start: SearchResult?, end: SearchResult?, finder: RouteFinder): RoutePlan {
        val from = start?.point
        val to = end?.point
        val outcome = when {
            from == null || to == null -> null
            from == to -> Outcome.SamePlace
            else -> Outcome.Finding(RouteRequest(finder, RouteEnds(from, to), limit))
        }
        return RoutePlan(resort, limit, start, end, outcome)
    }

    internal fun answered(answer: RouteAnswer): RoutePlan {
        val outcome = answer.steps?.let { Outcome.Found(it) } ?: Outcome.NoRoute(answer.helpful)
        return RoutePlan(resort, limit, start, end, outcome)
    }

    private fun endButton(id: String, heading: String, prompt: String, end: SearchResult?) =
        RouteButton(id, heading, end?.row?.title ?: prompt, end?.row?.detail)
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
) {
    /** Runs in the background. */
    suspend fun find(): RouteAnswer = withContext(Dispatchers.Default) {
        val steps = finder.find(ends, limit)
        val helpful = if (steps == null) limit.higher.find { finder.find(ends, it) != null } else null
        RouteAnswer(this@RouteRequest, steps, helpful)
    }
}

/** [steps] is null if there is no route. Then [helpful] is the lowest higher limit that has one, or null if none does. */
class RouteAnswer internal constructor(
    internal val request: RouteRequest,
    internal val steps: List<RouteStep>?,
    internal val helpful: RouteLimit?,
)
