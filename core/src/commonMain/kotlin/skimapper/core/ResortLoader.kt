package skimapper.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

internal const val RESORT_PATH = "resort.json"
internal const val STYLE_PATH = "style.json"
internal const val PEAKS_PATH = "peaks.json"

/** Stores the resort on the phone and reads it. [countryOverride] replaces the one in the resort file. */
class ResortLoader internal constructor(
    source: PackageSource,
    storageDirectory: String,
    fault: PackageFault?,
    private val countryOverride: String? = null,
    included: IncludedResort = IncludedResort.VERBIER,
) {
    private val store = PackageStore(
        source = if (fault == null) source else FaultyPackageSource(source, fault),
        parent = Path(storageDirectory),
        name = included.folder,
    )
    private val limits = LimitStore(Path(storageDirectory))

    /** Runs in the background and never fails: a problem becomes a message to show. Call it again to retry. */
    suspend fun load(): ResortScreen = withContext(Dispatchers.Default) {
        try {
            val copied = store.prepare()
            readScreen(copied)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            ResortScreen.Message(Wording.LOAD_FAILED, canRetry = true)
        }
    }

    private fun readScreen(copied: Boolean): ResortScreen {
        val resort = try {
            ResortFile.decode(store.read(RESORT_PATH)).let { it.copy(country = countryOverride ?: it.country) }
        } catch (error: ResortFormatException) {
            // Its checksum was right, so only copying the package again could help.
            store.delete()
            throw error
        }
        if (resort.runs.isEmpty() && resort.lifts.isEmpty()) {
            return ResortScreen.Message(Wording.NO_RUNS_OR_LIFTS, canRetry = false)
        }
        val manifest = store.readManifest()
        val baseMapArea = checkNotNull(manifest.baseMapArea) { "The manifest has no baseMapArea" }
        return ResortScreen.Ready(
            resort = resort,
            peaks = if (PEAKS_PATH in manifest.files) readPeaks() else emptyList(),
            baseMapArea = baseMapArea,
            mapStyle = fillStyle(store.read(STYLE_PATH).decodeToString(), store.location),
            loadedFrom = if (copied) Wording.COPIED_THIS_LAUNCH else Wording.ALREADY_STORED,
            limits = limits,
        )
    }

    /** The map is still useful without its peaks, so a list that can't be read is the same as an empty one. */
    private fun readPeaks(): List<Peak> = try {
        PeakFile.decode(store.read(PEAKS_PATH)).peaks
    } catch (_: Exception) {
        emptyList()
    }
}

/** Points the shared map style at the stored package. */
internal fun fillStyle(style: String, packageLocation: String): String = style.replace("{package}", packageLocation)
