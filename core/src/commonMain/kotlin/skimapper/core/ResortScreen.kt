package skimapper.core

import kotlinx.serialization.Serializable

/** What the app's one screen shows. */
sealed interface ResortScreen {
    data object Loading : ResortScreen

    /** Shown instead of the map and list. */
    data class Message(val text: String, val canRetry: Boolean) : ResortScreen

    /** The map and list. */
    class Ready internal constructor(
        resort: ResortFile,
        steps: List<RouteStep>,
        /** The map style as JSON, with file locations filled in. */
        val mapStyle: String,
        val loadedFrom: String,
    ) : ResortScreen {
        val resortName: String = resort.name
        val credit: String = resort.credit

        /** Empty if there is no route, in which case the screen shows [Wording.NO_ROUTE]. */
        val steps: List<ListRow> = steps.mapIndexed { index, step ->
            val id = "step-${index + 1}"
            when (step.kind) {
                StepKind.RUN -> runRow(id, step.name, listOfNotNull(step.difficulty), resort.country)
                StepKind.LIFT -> liftRow(id, step.name)
                StepKind.WALK -> ListRow(id, Wording.WALK, detail = null)
            }
        }
        val key: List<KeyEntry> = mapKey(resort, hasRoute = steps.isNotEmpty())
        val lifts: List<ListRow> = resort.lifts.map { liftRow(it.id, it.name) }
        val runs: List<ListRow> = resort.runs.map { runRow(it.id, it.name, listOf(it.difficulty), resort.country) }

        /** GeoJSON for the style's source called [MapSource.RESORT]. */
        val resortGeoJson: String = resortGeoJson(resort)

        /** GeoJSON for the style's source called [MapSource.ROUTE]. */
        val routeGeoJson: String = routeGeoJson(steps)

        /** The area to open the map on: every run and lift. */
        val mapArea: MapArea = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })

        /** Search as it is when the resort opens. */
        val search: SearchState = SearchState(resort, mapArea)
    }
}

/** One line of the list. [id] is also its identifier for tests. */
data class ListRow(val id: String, val title: String, val detail: String?) {
    /** Everything in the row, for screen readers. */
    val label: String get() = listOfNotNull(title, detail).joinToString(", ")
}

@Serializable
data class MapArea(val west: Double, val south: Double, val east: Double, val north: Double) {
    internal companion object {
        fun around(points: List<Point>) = MapArea(
            west = points.minOf { it.longitude },
            south = points.minOf { it.latitude },
            east = points.maxOf { it.longitude },
            north = points.maxOf { it.latitude },
        )
    }
}

internal fun runRow(id: String, name: String?, difficulties: List<Difficulty>, country: String?): ListRow {
    val words = difficulties.distinct().sorted().map { signFor(it, country).words }
    return ListRow(id, name ?: Wording.UNNAMED_RUN, (listOf(Wording.RUN) + words).joinToString(", "))
}

internal fun liftRow(id: String, name: String?) = ListRow(id, name ?: Wording.UNNAMED_LIFT, Wording.LIFT)
