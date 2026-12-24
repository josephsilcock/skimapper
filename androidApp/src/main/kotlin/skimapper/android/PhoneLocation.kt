package skimapper.android

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import skimapper.core.LocationAccess
import skimapper.core.LocationState
import skimapper.core.Position
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps [location] up to date while the app is on screen, by passing changes to [onLocation]. Returns what to do when
 * the user asks to see their location.
 */
@Composable
fun followLocation(location: LocationState, onLocation: ((LocationState) -> LocationState) -> Unit): () -> Unit {
    val context = LocalContext.current
    val phone = remember(context) { PhoneLocation(context.applicationContext) }
    val access by rememberUpdatedState(location.access)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(phone, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            onLocation { it.started(phone.now()) }
            launch {
                while (true) {
                    onLocation { it.checked(phone.access(), phone.now()) }
                    delay(1.seconds)
                }
            }
            snapshotFlow { access }.collectLatest { allowed ->
                if (allowed.isAllowed) {
                    phone.positions(allowed).collect { position -> onLocation { it.located(position, phone.now()) } }
                }
            }
        }
    }

    val onAnswer = { onLocation { it.tapped(phone.access(), phone.now()) } }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { onAnswer() }
    return {
        // If the user has refused for good, Android answers at once without asking them.
        if (phone.access() == LocationAccess.NONE) {
            ask.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
        } else {
            onAnswer()
        }
    }
}

/** Uses only what is part of Android, because not every phone has Google Play services. */
private class PhoneLocation(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    fun access(): LocationAccess = when {
        !LocationManagerCompat.isLocationEnabled(manager) -> LocationAccess.OFF
        isGranted(ACCESS_FINE_LOCATION) -> LocationAccess.PRECISE
        isGranted(ACCESS_COARSE_LOCATION) -> LocationAccess.APPROXIMATE
        else -> LocationAccess.NONE
    }

    /** Changing the phone's clock doesn't affect this. */
    fun now(): Long = SystemClock.elapsedRealtime()

    /** Only to be collected while [access] is allowed. */
    @SuppressLint("MissingPermission")
    fun positions(access: LocationAccess): Flow<Position> = callbackFlow {
        val listener = LocationListenerCompat { location ->
            if (location.hasAccuracy()) {
                trySend(
                    Position(
                        location.latitude,
                        location.longitude,
                        location.accuracy.toDouble(),
                        time = location.elapsedRealtimeNanos / 1_000_000,
                        isFallback = location.provider == LocationManager.NETWORK_PROVIDER,
                    ),
                )
            }
        }
        val request = LocationRequestCompat.Builder(1.seconds.inWholeMilliseconds)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()
        for (source in sources(access)) {
            LocationManagerCompat.requestLocationUpdates(manager, source, request, listener, Looper.getMainLooper())
        }
        awaitClose { LocationManagerCompat.removeUpdates(manager, listener) }
    }

    /** Android 12 onwards can combine the sources itself. */
    private fun sources(access: LocationAccess): List<String> {
        val available = manager.allProviders
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in available ->
                listOf(LocationManager.FUSED_PROVIDER)
            access == LocationAccess.PRECISE -> listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            else -> listOf(LocationManager.NETWORK_PROVIDER)
        }.filter { it in available }
    }

    private fun isGranted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
