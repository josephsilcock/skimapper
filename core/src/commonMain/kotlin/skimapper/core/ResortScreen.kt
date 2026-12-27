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
        /** Where there is a base map. Both apps keep the map's centre within this, because there is nothing beyond it. */
        val baseMapArea: MapArea,
        /** The map style as JSON, with file locations filled in. */
        val mapStyle: String,
        val loadedFrom: String,
        limits: LimitStore,
    ) : ResortScreen {
        val resortName: String = resort.name
        val credit: String = resort.credit

        val lifts: List<ListRow> = resort.lifts.map { liftRow(it.id, it.name) }
        val runs: List<ListRow> = resort.runs.map { runRow(it.id, it.name, listOf(it.difficulty), resort.country) }

        /** GeoJSON for the style's source called [MapSource.RESORT]. */
        val resortGeoJson: String = resortGeoJson(resort)

        /** The area to open the map on: every run and lift. */
        val mapArea: MapArea = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })

        /** Search and the route as they are when the resort opens, with the limit from last time. */
        val search: SearchState = SearchState(resort, mapArea, limits)

        /** The user's position as it is when the resort opens, which is unknown. */
        val location: LocationState = LocationState(resort, baseMapArea)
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
    return if (name == null) {
        ListRow(id, Wording.UNNAMED_RUN, words.joinToString(", "))
    } else {
        ListRow(id, name, (listOf(Wording.RUN) + words).joinToString(", "))
    }
}

internal fun liftRow(id: String, name: String?): ListRow =
    if (name == null) ListRow(id, Wording.UNNAMED_LIFT, detail = null) else ListRow(id, name, Wording.LIFT)

/** The name and kind of the run or lift that has this [id] in the resort file. */
internal fun ResortFile.rowOf(id: String): ListRow =
    lifts.find { it.id == id }?.let { liftRow(it.id, it.name) }
        ?: runs.first { it.id == id }.let { runRow(it.id, it.name, listOf(it.difficulty), country) }
