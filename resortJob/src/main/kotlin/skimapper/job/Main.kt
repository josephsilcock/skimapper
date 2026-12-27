package skimapper.job

import java.net.URI
import java.nio.file.Path
import java.time.Clock
import kotlin.io.path.Path
import kotlin.system.exitProcess

private const val USAGE = """Usage:
  download            Download OpenSkiData's files, at most once every 24 hours.
                      With --if-needed, use files that are less than 24 hours old again
  build [resort ID]...
                      Build these resorts, or all of them, from the downloaded files
  base-map [resort ID] --pmtiles <path> --date <YYYYMMDD>
                      Cut the base map of one resort, or all of them, from the Protomaps build of that date.
                      <path> is where the go-pmtiles tool is.
                      With --if-needed, cut only those that are missing or can't be used
  package [resort ID] Make and check the package of one resort, or all of them, without using the network
  app-package <folder> <output folder>
                      Make and check the package that the apps include, from a published one. Their builds run this
Options:
  --source <folder>   Where the downloaded files are kept. The default is resort-data/.source
  --base-maps <folder> Where the base maps are kept. The default is resort-data/.base-maps
  --results <file>    For build and package: write what happened to each resort to this file
  --hold-back         With --results: a resort whose data or settings are
                      at fault is only written there, and isn't an error"""

/** A problem to explain to the person running the job, without a stack trace. */
internal open class JobException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A problem that isn't with one resort's source data or settings, so `--hold-back` doesn't allow it. */
internal class FaultException(message: String, cause: Throwable? = null) : JobException(message, cause)

fun main(arguments: Array<String>) {
    val server = URI("https://tiles.openskimap.org/geojson/")
    exitProcess(runJob(arguments.toList(), Path("resort-data"), Path("resorts/trial"), server))
}

/** Returns the exit code. [shared] has the style, fonts and icons that go in every package. */
internal fun runJob(
    arguments: List<String>,
    data: Path,
    shared: Path,
    server: URI,
    clock: Clock = Clock.systemUTC(),
    print: (String) -> Unit = ::println,
): Int {
    try {
        val words = arguments.toMutableList()
        fun option(name: String): String? {
            val index = words.indexOf(name)
            if (index < 0) return null
            words.removeAt(index)
            if (index >= words.size) throw JobException(USAGE)
            return words.removeAt(index)
        }
        val source = option("--source")?.let(::Path) ?: data.resolve(".source")
        val tool = option("--pmtiles")
        val date = option("--date")
        val results = option("--results")?.let(::Path)
        val ifNeeded = words.remove("--if-needed")
        val holdBack = words.remove("--hold-back")
        if (holdBack && results == null) throw JobException(USAGE)
        val baseMaps = BaseMaps(data, option("--base-maps")?.let(::Path), print)
        val downloads = Downloads(source, server, clock, print = print)
        when {
            words == listOf("download") -> downloads.download(ifNeeded)
            words.firstOrNull() == "base-map" && words.size <= 2 && ifNeeded ->
                baseMaps.cutNeeded(words.getOrNull(1), tool?.let(::Path), date)
            ifNeeded -> throw JobException(USAGE)
            words.firstOrNull() == "build" ->
                finish(Builder(data, downloads, print).build(words.drop(1)), "Not built", results, holdBack)
            words.firstOrNull() == "base-map" && words.size <= 2 && tool != null && date != null ->
                baseMaps.cut(words.getOrNull(1), Path(tool), date)
            words.firstOrNull() == "package" && words.size <= 2 ->
                finish(Packager(data, shared, baseMaps, print).make(words.getOrNull(1)), "Not packaged", results, holdBack)
            words.firstOrNull() == "app-package" && words.size == 3 ->
                Packager(data, shared, baseMaps, print).makeForApps(Path(words[1]), Path(words[2]))
            else -> throw JobException(USAGE)
        }
        return 0
    } catch (error: JobException) {
        print(error.message.orEmpty())
        return 1
    }
}
