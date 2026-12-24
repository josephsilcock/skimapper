package skimapper.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/** The hardest runs that routes may use, in the order the choices are shown. Null means that any run will do. */
internal enum class RouteLimit(val hardest: Difficulty?) {
    NONE(null),
    NOVICE(Difficulty.NOVICE),
    EASY(Difficulty.EASY),
    INTERMEDIATE(Difficulty.INTERMEDIATE),
    ADVANCED(Difficulty.ADVANCED),
    ;

    fun allows(difficulty: Difficulty): Boolean = hardest == null || difficulty <= hardest

    /** The limits that allow more than this one, lowest first. */
    val higher: List<RouteLimit> get() = if (this == NONE) emptyList() else entries.drop(ordinal + 1) + NONE

    fun words(country: String?): String = hardest?.let { signFor(it, country).words } ?: Wording.NO_LIMIT
}

/** One of the limits on offer. [id] is also its identifier for tests. */
class LimitChoice internal constructor(internal val limit: RouteLimit, val words: String, val isCurrent: Boolean) {
    val id: String = "limit-${limit.name.lowercase()}"
}

/** Remembers the limit in one small file, which holds the difficulty's name. With no limit there is no file. */
internal class LimitStore(directory: Path) {
    private val files = SystemFileSystem
    private val stored = Path(directory, "hardest-runs")
    private val partial = Path(directory, "hardest-runs.partial")

    /** One at a time, so that the last limit chosen is the last one written. */
    private val saving = CoroutineScope(Dispatchers.Default.limitedParallelism(1))

    fun read(): RouteLimit = try {
        val name = files.source(stored).buffered().use { it.readString() }
        RouteLimit.entries.find { it.fileName == name } ?: RouteLimit.NONE
    } catch (_: Exception) {
        RouteLimit.NONE
    }

    /** Returns straight away and saves in the background. If that fails, the limit lasts until the app is closed. */
    fun save(limit: RouteLimit): Job = saving.launch {
        try {
            val name = limit.fileName
            if (name == null) {
                files.delete(stored, mustExist = false)
            } else {
                files.sink(partial).buffered().use { it.writeString(name) }
                files.atomicMove(partial, stored)
            }
        } catch (_: Exception) {
        }
    }

    /** The name that the resort file uses. */
    private val RouteLimit.fileName: String?
        get() = hardest?.let { Difficulty.serializer().descriptor.getElementName(it.ordinal) }
}
