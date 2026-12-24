package skimapper.android

import android.annotation.SuppressLint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import skimapper.core.BaseMap
import skimapper.core.MapArea
import skimapper.core.MapCamera
import skimapper.core.MapFocus
import skimapper.core.MapOverlay
import skimapper.core.MapPart
import skimapper.core.MapSource
import skimapper.core.MapState
import skimapper.core.ResortScreen
import skimapper.core.Wording
import kotlin.time.Duration.Companion.seconds

/**
 * Draws the resort and [overlay], and moves to [focus] each time it changes. In debug builds only, [onDrawn] says which
 * of the style's layers are drawn in the current view, and [onCamera] says where the map is each time it stops moving.
 */
@Composable
fun ResortMap(
    resort: ResortScreen.Ready,
    focus: MapFocus,
    overlay: MapOverlay,
    onState: (MapState) -> Unit,
    onDrawn: (Set<String>) -> Unit,
    onCamera: (MapCamera) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
                map.show(resort)
            }
        }
    }
    LaunchedEffect(mapView, focus) {
        mapView.getMapAsync { map ->
            // The map can only fit an area once it knows its own size.
            mapView.doOnLayout {
                map.moveTo(focus.area, padding = (AREA_PADDING * it.resources.displayMetrics.density).toInt())
            }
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
    MapLifecycle(mapView)
    if (BuildConfig.DEBUG) {
        // Checked all the time, because a map with a missing file may never become idle.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(mapView, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(1.seconds)
                    mapView.getMapAsync { currentOnDrawn(it.drawnLayers(mapView)) }
                }
            }
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

private const val AREA_PADDING = 32

private fun MapLibreMap.show(resort: ResortScreen.Ready) {
    // The credit is always on the screen, so the map doesn't need its own.
    uiSettings.isAttributionEnabled = false
    uiSettings.isLogoEnabled = false

    setMinZoomPreference(BaseMap.MIN_ZOOM)
    setLatLngBoundsForCameraTarget(BaseMap.AREA.toBounds())

    setStyle(Style.Builder().fromJson(resort.mapStyle)) { style ->
        style.getSourceAs<GeoJsonSource>(MapSource.RESORT)?.setGeoJson(resort.resortGeoJson)
    }
}

private fun MapLibreMap.moveTo(area: MapArea, padding: Int) {
    val fitted = getCameraForLatLngBounds(area.toBounds(), intArrayOf(padding, padding, padding, padding)) ?: return
    val zoom = minOf(fitted.zoom, BaseMap.CLOSEST_FOCUS_ZOOM)
    moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(fitted).zoom(zoom).build()))
}

/** Asks MapLibre what it rendered, instead of assuming that a layer in the style has been drawn. */
private fun MapLibreMap.drawnLayers(mapView: MapView): Set<String> {
    val view = RectF(0f, 0f, mapView.width.toFloat(), mapView.height.toFloat())
    return MapPart.allLayers.filter { queryRenderedFeatures(view, it).isNotEmpty() }.toSet()
}

private fun MapLibreMap.camera(): MapCamera? =
    cameraPosition.target?.let { MapCamera(cameraPosition.zoom, it.latitude, it.longitude) }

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
