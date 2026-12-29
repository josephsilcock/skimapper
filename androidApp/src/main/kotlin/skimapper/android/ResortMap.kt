package skimapper.android

import android.annotation.SuppressLint
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMap.OnCameraMoveStartedListener
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import skimapper.core.BaseMap
import skimapper.core.Edges
import skimapper.core.LocationState
import skimapper.core.MapArea
import skimapper.core.MapCamera
import skimapper.core.MapFocus
import skimapper.core.MapOverlay
import skimapper.core.MapMove
import skimapper.core.MapPart
import skimapper.core.MapSource
import skimapper.core.MapState
import skimapper.core.ResortScreen
import skimapper.core.ScreenArea
import skimapper.core.ScreenLayout
import skimapper.core.ScreenMiddle
import skimapper.core.SheetHeight
import skimapper.core.Wording
import kotlin.time.Duration.Companion.seconds

/**
 * Draws the resort, [overlay] and the user's position, and moves to [focus] each time it changes. It aims at the part
 * that [layout] leaves uncovered with the sheet at [sheet], and stays where it is when only the sheet changes. In debug
 * builds only, [onDrawn] says which of the style's layers are drawn there, whether any of the route is covered, and what is
 * in the middle of the screen. [onCamera] says where the map is each time it stops moving.
 *
 * Put it on the screen from the first frame, with [layout] null until the screen has been measured. If it is added later,
 * Android gives it nothing to draw on until something else on the screen changes.
 */
@Composable
fun ResortMap(
    resort: ResortScreen.Ready,
    focus: MapFocus,
    overlay: MapOverlay,
    location: LocationState,
    onLocation: ((LocationState) -> LocationState) -> Unit,
    layout: ScreenLayout?,
    sheet: SheetHeight,
    onState: (MapState) -> Unit,
    onDrawn: (drawnLayers: Set<String>, isRouteCovered: Boolean, ScreenMiddle) -> Unit,
    onCamera: (MapCamera) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentOnLocation by rememberUpdatedState(onLocation)
    val currentLayout by rememberUpdatedState(layout)
    val currentSheet by rememberUpdatedState(sheet)
    val currentOnState by rememberUpdatedState(onState)
    val currentOnDrawn by rememberUpdatedState(onDrawn)
    val currentOnCamera by rememberUpdatedState(onCamera)
    val mapView = remember(resort) {
        MapLibre.getInstance(context)
        MapView(context).apply {
            id = R.id.map
            contentDescription = Wording.mapLabel(resort.resortName)
            addOnDidFailLoadingMapListener { currentOnState(MapState.FAILED) }
            addOnDidBecomeIdleListener { currentOnState(MapState.READY) }
            getMapAsync { map ->
                if (BuildConfig.DEBUG) {
                    map.addOnCameraIdleListener { map.camera()?.let { currentOnCamera(it) } }
                }
                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        currentOnLocation(LocationState::mapMovedByUser)
                    }
                }
                map.show(resort)
            }
        }
    }
    val density = LocalDensity.current.density
    // The sheet's height when the map last moved, which says what the map is padded for.
    var paddedFor by remember(mapView) { mutableStateOf<SheetHeight?>(null) }
    // It stays true, because the layout can be null again for a moment when the phone is turned.
    var isMeasured by remember(mapView) { mutableStateOf(false) }
    if (layout != null) isMeasured = true
    LaunchedEffect(mapView, focus, isMeasured) {
        if (!isMeasured) return@LaunchedEffect
        mapView.getMapAsync { map ->
            // The map can only fit an area once it knows its own size.
            mapView.doOnLayout {
                val now = currentLayout ?: return@doOnLayout
                paddedFor = currentSheet
                map.moveTo(focus, now, currentSheet, density)
            }
        }
    }
    LaunchedEffect(mapView, layout?.shape) {
        mapView.getMapAsync { map ->
            // Such as when the phone is turned. The place in the middle stays there.
            val covered = paddedFor?.let { currentLayout?.covered(it) }
            if (covered != null) map.moveCamera(map.cameraPosition.target, map.cameraPosition.zoom, covered, density)
        }
    }
    LaunchedEffect(mapView, overlay) {
        mapView.getMapAsync { map ->
            // Waits for the style if it is still loading.
            map.getStyle { style ->
                for ((source, geoJson) in overlay.geoJson) style.getSourceAs<GeoJsonSource>(source)?.setGeoJson(geoJson)
            }
        }
    }
    LaunchedEffect(mapView, location.geoJson) {
        mapView.getMapAsync { map ->
            // Waits for the style if it is still loading.
            map.getStyle { it.getSourceAs<GeoJsonSource>(MapSource.LOCATION)?.setGeoJson(location.geoJson) }
        }
    }
    LaunchedEffect(mapView, location.move, isMeasured) {
        val move = location.move ?: return@LaunchedEffect
        if (!isMeasured) return@LaunchedEffect
        mapView.getMapAsync { map ->
            // Waits its turn after the focus above, which is always the older of the two.
            mapView.doOnLayout {
                val now = currentLayout ?: return@doOnLayout
                paddedFor = currentSheet
                map.moveTo(move, now.covered(currentSheet), density)
                currentOnLocation(LocationState::moved)
            }
        }
    }
    MapLifecycle(mapView)
    if (BuildConfig.DEBUG) {
        // Checked all the time, because a map with a missing file may never become idle.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(mapView, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(1.seconds)
                    mapView.getMapAsync {
                        val now = currentLayout ?: return@getMapAsync
                        val uncovered = now.uncoveredArea(currentSheet)
                        val elsewhere = now.areasToKeepRouteOut(currentSheet, LOCATION_BUTTON_CORNER)
                        val isRouteCovered = elsewhere.any { area -> it.isAnyDrawn(area, density, MapPart.routeLayers) }
                        currentOnDrawn(
                            MapPart.allLayers.filter { layer -> it.isAnyDrawn(uncovered, density, listOf(layer)) }.toSet(),
                            isRouteCovered,
                            it.screenMiddle(mapView, currentSheet),
                        )
                    }
                }
            }
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun MapLibreMap.show(resort: ResortScreen.Ready) {
    // The credit is always on the screen, so the map doesn't need its own.
    uiSettings.isAttributionEnabled = false
    uiSettings.isLogoEnabled = false

    setMinZoomPreference(BaseMap.MIN_ZOOM)
    setLatLngBoundsForCameraTarget(resort.baseMapArea.toBounds())

    setStyle(Style.Builder().fromJson(resort.mapStyle)) { style ->
        style.getSourceAs<GeoJsonSource>(MapSource.RESORT)?.setGeoJson(resort.resortGeoJson)
    }
}

private fun MapLibreMap.moveTo(focus: MapFocus, layout: ScreenLayout, sheet: SheetHeight, density: Float) {
    val covered = layout.covered(sheet)
    val side = focus.sideMargin
    val end = layout.endMargin(sheet)
    val padding = covered.run { doubleArrayOf(left + side, top + end, right + side, bottom + end) }
    val fitted = getCameraForLatLngBounds(focus.area.toBounds(), padding.map { (it * density).toInt() }.toIntArray())
    // The margins are the same on opposite sides, so without them the same place is in the middle.
    if (fitted != null) moveCamera(fitted.target, minOf(fitted.zoom, BaseMap.CLOSEST_FOCUS_ZOOM), covered, density)
}

private fun MapLibreMap.moveTo(move: MapMove, covered: Edges, density: Float) {
    val zoom = maxOf(cameraPosition.zoom, move.minimumZoom ?: 0.0)
    moveCamera(LatLng(move.latitude, move.longitude), zoom, covered, density)
}

/** Puts [target] in the middle of what isn't [covered]. */
private fun MapLibreMap.moveCamera(target: LatLng?, zoom: Double, covered: Edges, density: Float) {
    val padding = covered.run { doubleArrayOf(left * density, top * density, right * density, bottom * density) }
    moveCamera(
        CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(target).zoom(zoom).padding(padding).build()),
    )
}

/** Asks MapLibre what it rendered in [area], instead of assuming that a layer in the style has been drawn. */
private fun MapLibreMap.isAnyDrawn(area: ScreenArea, density: Float, layers: List<String>): Boolean {
    val (left, top, right, bottom) = listOf(area.left, area.top, area.right, area.bottom).map { it.toFloat() * density }
    return queryRenderedFeatures(RectF(left, top, right, bottom), *layers.toTypedArray()).isNotEmpty()
}

private fun MapLibreMap.camera(): MapCamera? =
    cameraPosition.target?.let { MapCamera(cameraPosition.zoom, it.latitude, it.longitude) }

private fun MapLibreMap.screenMiddle(view: MapView, sheet: SheetHeight): ScreenMiddle {
    val place = projection.fromScreenLocation(PointF(view.width / 2f, view.height / 2f))
    return ScreenMiddle(place.latitude, place.longitude, sheet)
}

private fun MapArea.toBounds() = LatLngBounds.from(north, east, south, west)

/** MapView needs to be told about each stage of the screen's life. */
@SuppressLint("Lifecycle")
@Composable
private fun MapLifecycle(mapView: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> mapView.onCreate(null)
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        // Adding it replays the stages that have already passed.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
}
