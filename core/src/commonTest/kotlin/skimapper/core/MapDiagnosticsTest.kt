package skimapper.core

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class MapDiagnosticsTest {
    private val allLayers = MapPart.allLayers.toSet()

    private fun rows(
        drawnLayers: Set<String> = allLayers,
        isRouteCovered: Boolean = false,
        camera: MapCamera? = null,
        screenMiddle: ScreenMiddle? = null,
    ) = diagnosticRows(
        "Already stored", MapState.READY, drawnLayers, isRouteCovered, camera, screenMiddle, networkRequests = 3,
    ).map { it.title }

    @Test
    fun saysWhatIsDrawnAndWhereTheMapIs() {
        assertEquals(
            listOf(
                "Resort: Already stored", "Map: ready", "Base map: drawn", "Runs: not drawn", "Lifts: drawn",
                "Labels: drawn", "Icons: drawn", "Peaks: drawn", "Route: drawn", "Route ends: drawn", "Highlight: drawn",
                "Location: drawn",
                "Route covered: no", "Network requests: 3",
                "Zoom: 13.26", "Centre: 46.0958, 7.2451", "Screen middle: 46.0912, 7.2451, high height",
            ),
            rows(
                allLayers - "runs",
                camera = MapCamera(zoom = 13.2571, latitude = 46.09584, longitude = 7.24508),
                screenMiddle = ScreenMiddle(latitude = 46.09123, longitude = 7.24508, SheetHeight.HIGH),
            ),
        )
    }

    @Test
    fun doesNotGuessWhereTheMapIs() {
        assertEquals(
            listOf("Zoom: unknown", "Centre: unknown", "Screen middle: unknown"),
            rows(camera = null, screenMiddle = null).takeLast(3),
        )
    }

    @Test
    fun labelsNeedTheNamesOfBothRunsAndLifts() {
        assertContains(rows(setOf("run-labels", "lift-labels")), "Labels: drawn")
        assertContains(rows(allLayers - "run-labels"), "Labels: not drawn")
        assertContains(rows(allLayers - "lift-labels"), "Labels: not drawn")
    }

    @Test
    fun iconsNeedOnlyTheLayerForTheCurrentZoom() {
        assertContains(rows(setOf("lift-overview")), "Icons: drawn")
        assertContains(rows(setOf("lift-icons")), "Icons: drawn")
        assertContains(rows(allLayers - "lift-overview" - "lift-icons"), "Icons: not drawn")
    }

    @Test
    fun peaksNeedOnlyTheLayerForTheCurrentZoom() {
        assertContains(rows(setOf("peaks-overview")), "Peaks: drawn")
        assertContains(rows(setOf("peaks")), "Peaks: drawn")
        assertContains(rows(allLayers - "peaks-overview" - "peaks"), "Peaks: not drawn")
    }

    @Test
    fun theRouteEndsNeedBothTheirMarkersAndTheirWords() {
        assertContains(rows(setOf("route-ends", "route-end-labels")), "Route ends: drawn")
        assertContains(rows(allLayers - "route-ends"), "Route ends: not drawn")
        assertContains(rows(allLayers - "route-end-labels"), "Route ends: not drawn")
    }

    @Test
    fun saysWhetherAnyOfTheRouteIsCovered() {
        assertContains(rows(isRouteCovered = true), "Route covered: yes")
        assertContains(rows(isRouteCovered = false), "Route covered: no")
        assertEquals(listOf("route", "route-ends", "route-end-labels"), MapPart.routeLayers)
    }

    @Test
    fun theBaseMapNeedsOnlyOneOfItsLayers() {
        assertContains(rows(setOf("basemap-roads")), "Base map: drawn")
        assertContains(rows(emptySet()), "Base map: not drawn")
    }

    @Test
    fun theListHasTheSameWordsUnderOtherIdentifiers() {
        val rows = diagnosticRows(
            "Already stored", MapState.READY, allLayers, false, camera = null, screenMiddle = null, networkRequests = 0,
        )
        val listed = diagnosticRowsForList(rows)
        assertEquals(rows.map { it.title }, listed.map { it.title })
        assertEquals(emptySet(), rows.map { it.id }.toSet() intersect listed.map { it.id }.toSet())
    }
}
