package skimapper.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.maplibre.android.MapLibre
import org.maplibre.android.ModuleProvider
import org.maplibre.android.http.HttpRequest
import org.maplibre.android.http.HttpResponder

/** Counts the network requests that the map tries to make, and can make them all fail. For debug builds only. */
object MapNetwork {
    var requests by mutableIntStateOf(0)
        private set

    private val mainThread = Handler(Looper.getMainLooper())
    private var original: ModuleProvider? = null

    fun watch(context: Context, block: Boolean) {
        MapLibre.getInstance(context)
        // Otherwise MapLibre holds requests back in airplane mode, and they wouldn't be counted.
        MapLibre.setConnected(true)

        // Without this permission, OkHttp crashes the app instead of failing the request.
        val mayConnect = context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED
        val provider = original ?: MapLibre.getModuleProvider().also { original = it }
        MapLibre.setModuleProvider(object : ModuleProvider by provider {
            override fun createHttpRequest(): HttpRequest =
                CountedRequest(provider.createHttpRequest(), block || !mayConnect)
        })
    }

    private class CountedRequest(private val request: HttpRequest, private val block: Boolean) : HttpRequest by request {
        override fun executeRequest(
            responder: HttpResponder,
            nativePointer: Long,
            url: String,
            range: String,
            etag: String,
            modified: String,
            offlineUsage: Boolean,
        ) {
            mainThread.post {
                requests++
                if (block) responder.handleFailure(HttpRequest.CONNECTION_ERROR, "The network is blocked")
            }
            if (!block) request.executeRequest(responder, nativePointer, url, range, etag, modified, offlineUsage)
        }
    }
}
