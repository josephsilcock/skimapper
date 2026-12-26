package skimapper.job

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.writeText

/** What happened to one resort. `server/publish/outcomes.ts` reads it. */
@Serializable
internal data class Outcome(
    /** Why it couldn't be made, or null if it was. */
    val failure: Failure?,
    /** What looks wrong in the new build, compared with the last one. */
    val findings: List<Finding>,
    /** Null if the build didn't get as far as making one. */
    val report: String?,
)

/** [isFault] is true if the problem isn't with the resort's source data or settings. */
@Serializable
internal data class Failure(val message: String, val isFault: Boolean)

/** One thing that looks wrong, and the runs or lifts that it is about. */
@Serializable
internal data class Finding(val problem: String, val items: List<String>)

/**
 * Writes the outcomes to [file], unless it is null, then stops if any resort failed. With [holdBack], only a fault stops
 * it.
 */
internal fun finish(outcomes: Map<String, Outcome>, problem: String, file: Path?, holdBack: Boolean) {
    file?.writeText(Json.encodeToString(outcomes))
    val failed = outcomes.filterValues { it.failure != null && (it.failure.isFault || !holdBack) }.keys
    if (failed.isNotEmpty()) throw JobException("$problem: ${failed.sorted().joinToString()}")
}
