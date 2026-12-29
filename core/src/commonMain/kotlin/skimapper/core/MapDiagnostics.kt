package skimapper.core

import kotlin.math.roundToLong

/** The sources in the map style that the apps fill with the core's GeoJSON. */
object MapSource {
    const val RESORT = "resort"
    const val ROUTE = "route"
    const val ROUTE_ENDS = "route-ends"
    const val HIGHLIGHT = "highlight"
    const val LOCATION = "location"
}

/** The parts of the map to look for, and the style's layers that draw each of them. */
enum class MapPart(
    internal val label: String,
    internal val id: String,
    internal val layers: List<String>,
    private val needsEveryLayer: Boolean = false,
) {
    BASE_MAP(
        "Base map",
        "drawn-base-map",
        listOf("basemap-earth", "basemap-forest", "basemap-water", "basemap-streams", "basemap-buildings", "basemap-roads"),
    ),
    RUNS("Runs", "drawn-runs", listOf("runs")),
    LIFTS("Lifts", "drawn-lifts", listOf("lifts-overview", "lifts")),
    LABELS("Labels", "drawn-labels", listOf("run-labels", "lift-labels"), needsEveryLayer = true),
    ICONS("Icons", "drawn-icons", listOf("lift-overview", "lift-icons")),
    PEAKS("Peaks", "drawn-peaks", listOf("peaks-overview", "peaks")),
    ROUTE("Route", "drawn-route", listOf("route")),
    ROUTE_ENDS("Route ends", "drawn-route-ends", listOf("route-ends", "route-end-labels"), needsEveryLayer = true),
    HIGHLIGHT("Highlight", "drawn-highlight", listOf("highlight-edge", "highlight"), needsEveryLayer = true),
    LOCATION("Location", "drawn-location", listOf("location-accuracy", "location-dot")),
    ;

    internal fun isDrawn(drawnLayers: Set<String>): Boolean =
        if (needsEveryLayer) drawnLayers.containsAll(layers) else layers.any { it in drawnLayers }

    companion object {
        /** Every layer that the apps have to ask the map about. */
        val allLayers: List<String> = entries.flatMap { it.layers }

        /** The layers to look for where the map is covered. */
        val routeLayers: List<String> = ROUTE.layers + ROUTE_ENDS.layers
    }
}

/** The place in the middle of the uncovered map, and how close it is, once it has stopped moving. */
data class MapCamera(val zoom: Double, val latitude: Double, val longitude: Double)

/** The place in the middle of the whole screen, whatever covers it or pads the map, when the sheet was at [sheet]. */
data class ScreenMiddle(val latitude: Double, val longitude: Double, val sheet: SheetHeight)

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

    /** Set to a country's code, such as "US", to see the resort with that country's signs. */
    const val COUNTRY = "country"

    /** Set to "trial" to open [IncludedResort.TRIAL]. */
    const val RESORT = "resort"
}

/**
 * What debug builds say about the map, for the tests to read. [drawnLayers] are those of [MapPart.allLayers] that the map
 * says it is showing where it is uncovered. [isRouteCovered] is whether any of [MapPart.routeLayers] is drawn in
 * [ScreenLayout.areasToKeepRouteOut]. [camera] is null until the map has first been placed, and [screenMiddle] until it has
 * first been asked.
 */
fun diagnosticRows(
    loadedFrom: String,
    state: MapState,
    drawnLayers: Set<String>,
    isRouteCovered: Boolean,
    camera: MapCamera?,
    screenMiddle: ScreenMiddle?,
    networkRequests: Int,
): List<ListRow> =
    listOf(
        ListRow("diagnostic-resort", "Resort: $loadedFrom", detail = null),
        ListRow("diagnostic-map", "Map: ${state.label}", detail = null),
    ) + MapPart.entries.map { part ->
        ListRow(part.id, "${part.label}: ${if (part.isDrawn(drawnLayers)) "drawn" else "not drawn"}", detail = null)
    } + listOf(
        ListRow(
            "diagnostic-route-covered",
            "Route covered: ${if (isRouteCovered) "yes" else "no"}",
            detail = null,
        ),
        ListRow("diagnostic-network", "Network requests: $networkRequests", detail = null),
        ListRow("diagnostic-zoom", "Zoom: ${camera?.run { rounded(zoom, 100) } ?: "unknown"}", detail = null),
        ListRow(
            "diagnostic-centre",
            "Centre: ${camera?.run { place(latitude, longitude) } ?: "unknown"}",
            detail = null,
        ),
        ListRow(
            "diagnostic-screen-middle",
            "Screen middle: ${screenMiddle?.run { "${place(latitude, longitude)}, ${sheet.words}" } ?: "unknown"}",
            detail = null,
        ),
    )

/** The same rows for the end of the key, where people read them. Their identifiers differ, so that tests find one of each. */
fun diagnosticRowsForList(rows: List<ListRow>): List<ListRow> = rows.map { it.copy(id = "list-${it.id}") }

private fun place(latitude: Double, longitude: Double) = "${rounded(latitude, 10_000)}, ${rounded(longitude, 10_000)}"

private fun rounded(value: Double, parts: Int): Double = (value * parts).roundToLong() / parts.toDouble()
