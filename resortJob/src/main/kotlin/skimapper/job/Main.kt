package skimapper.job

import java.net.URI
import java.nio.file.Path
import java.time.Clock
import kotlin.io.path.Path
import kotlin.system.exitProcess

private const val USAGE = """Usage:
  download            Download OpenSkiData's files, at most once every 24 hours
  build [resort ID]   Build one resort, or all of them, from the downloaded files
Options:
  --source <folder>   Where the downloaded files are kept. The default is resort-data/.source"""

/** A problem to explain to the person running the job, without a stack trace. */
internal class JobException(message: String, cause: Throwable? = null) : Exception(message, cause)

fun main(arguments: Array<String>) {
    exitProcess(runJob(arguments.toList(), Path("resort-data"), URI("https://tiles.openskimap.org/geojson/")))
}

/** Returns the exit code. */
internal fun runJob(
    arguments: List<String>,
    data: Path,
    server: URI,
    clock: Clock = Clock.systemUTC(),
    print: (String) -> Unit = ::println,
): Int {
    try {
        val words = arguments.toMutableList()
        var source = data.resolve(".source")
        val option = words.indexOf("--source")
        if (option >= 0) {
            words.removeAt(option)
            if (option >= words.size) throw JobException(USAGE)
            source = Path(words.removeAt(option))
        }
        val downloads = Downloads(source, server, clock, print = print)
        when {
            words == listOf("download") -> downloads.download()
            words.firstOrNull() == "build" && words.size <= 2 -> Builder(data, downloads, print).build(words.getOrNull(1))
            else -> throw JobException(USAGE)
        }
        return 0
    } catch (error: JobException) {
        print(error.message.orEmpty())
        return 1
    }
}
