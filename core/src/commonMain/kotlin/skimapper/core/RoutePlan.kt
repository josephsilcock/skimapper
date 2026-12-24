package skimapper.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The ends that the user has chosen for a route, and the route between them once it has been found. */
class RoutePlan private constructor(
    private val resort: ResortFile,
    private val start: SearchResult?,
    private val end: SearchResult?,
    private val outcome: Outcome?,
) {
    private sealed interface Outcome {
        class Finding(val request: RouteRequest) : Outcome
        data object SamePlace : Outcome
        data object NoRoute : Outcome
        class Found(val steps: List<RouteStep>) : Outcome
    }

    internal constructor(resort: ResortFile) : this(resort, null, null, null)

    val startButton: EndButton get() = EndButton(ElementId.ROUTE_START, Wording.FROM, Wording.CHOOSE_START, start?.row)
    val endButton: EndButton get() = EndButton(ElementId.ROUTE_END, Wording.TO, Wording.CHOOSE_END, end?.row)

    /** Null until both ends are chosen. */
    val status: String?
        get() = when (outcome) {
            null -> null
            is Outcome.Finding -> Wording.FINDING_ROUTE
            Outcome.SamePlace -> Wording.SAME_PLACE
            Outcome.NoRoute -> Wording.NO_ROUTE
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

    internal fun withStart(start: SearchResult, finder: RouteFinder) = between(start, end, finder)

    internal fun withEnd(end: SearchResult, finder: RouteFinder) = between(start, end, finder)

    private fun between(start: SearchResult?, end: SearchResult?, finder: RouteFinder): RoutePlan {
        val from = start?.point
        val to = end?.point
        val outcome = when {
            from == null || to == null -> null
            from == to -> Outcome.SamePlace
            else -> Outcome.Finding(RouteRequest(finder, RouteEnds(from, to)))
        }
        return RoutePlan(resort, start, end, outcome)
    }

    internal fun answered(answer: RouteAnswer): RoutePlan =
        RoutePlan(resort, start, end, answer.steps?.let { Outcome.Found(it) } ?: Outcome.NoRoute)
}

/** A button that chooses one end of the route. [id] is also its identifier for tests. */
class EndButton internal constructor(val id: String, val heading: String, prompt: String, chosen: ListRow?) {
    val title: String = chosen?.title ?: prompt
    val detail: String? = chosen?.detail

    /** Everything in the button, for screen readers. */
    val label: String get() = listOfNotNull(heading, title, detail).joinToString(", ")
}

/** One search for a route. */
class RouteRequest internal constructor(private val finder: RouteFinder, private val ends: RouteEnds) {
    /** Runs in the background. */
    suspend fun find(): RouteAnswer = withContext(Dispatchers.Default) { RouteAnswer(this@RouteRequest, finder.find(ends)) }
}

/** [steps] is null if there is no route. */
class RouteAnswer internal constructor(internal val request: RouteRequest, internal val steps: List<RouteStep>?)
