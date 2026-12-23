package skimapper.core

/** The sources in the map style that the apps fill with the core's GeoJSON. */
object MapSource {
    const val RESORT = "resort"
    const val ROUTE = "route"
}

/** The parts of the map to look for, and the style's layers that draw each of them. */
enum class MapPart(internal val label: String, internal val id: String, val layers: List<String>) {
    BASE_MAP(
        "Base map",
        "drawn-base-map",
        listOf("basemap-earth", "basemap-forest", "basemap-water", "basemap-streams", "basemap-buildings", "basemap-roads"),
    ),
    RUNS("Runs", "drawn-runs", listOf("runs")),
    LIFTS("Lifts", "drawn-lifts", listOf("lifts")),
    LABELS("Labels", "drawn-labels", listOf("run-labels", "lift-labels")),
    ICONS("Icons", "drawn-icons", listOf("lift-icons")),
    ROUTE("Route", "drawn-route", listOf("route")),
}

enum class MapState(internal val label: String) {
    LOADING("loading"),
    READY("ready"),
    FAILED("failed"),
}

/** Launch options that only debug builds read. */
object LaunchOption {
    /** Set to "true" to make every network request fail. */
    const val BLOCK_NETWORK = "blockNetwork"

    /** Set to one of [PackageFault]'s options. */
    const val BREAK_PACKAGE = "breakPackage"
}

/** The rows of the diagnostics section. [drawn] is what the map says it is showing in the current view. */
fun diagnosticRows(loadedFrom: String, state: MapState, drawn: Set<MapPart>, networkRequests: Int): List<ListRow> =
    listOf(
        ListRow("diagnostic-resort", "Resort: $loadedFrom", detail = null),
        ListRow("diagnostic-map", "Map: ${state.label}", detail = null),
    ) + MapPart.entries.map { part ->
        ListRow(part.id, "${part.label}: ${if (part in drawn) "drawn" else "not drawn"}", detail = null)
    } + ListRow("diagnostic-network", "Network requests: $networkRequests", detail = null)
