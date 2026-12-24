package skimapper.core

/** The words that both apps show. */
object Wording {
    const val LOADING = "Loading resort…"
    const val LOAD_FAILED = "Couldn't load this resort."
    const val TRY_AGAIN = "Try again"
    const val NO_RUNS_OR_LIFTS = "This resort has no runs or lifts."
    const val NO_ROUTE = "No route found."
    const val MAP_FAILED = "Couldn't load the map."

    const val SEARCH = "Search runs and lifts"
    const val SEARCH_PROMPT = "Type the name of a run or lift."
    const val CANCEL = "Cancel"
    const val CLEAR = "Clear"

    const val SELECTED_HEADING = "Selected"
    const val KEY_HEADING = "Key"
    const val ROUTE_HEADING = "Route"
    const val LIFTS_HEADING = "Lifts"
    const val RUNS_HEADING = "Runs"
    const val DIAGNOSTICS_HEADING = "Diagnostics"

    const val RUN = "Run"
    const val LIFT = "Lift"
    const val ROUTE = "Route"
    const val WALK = "Walk"
    const val UNNAMED_RUN = "Unnamed run"
    const val UNNAMED_LIFT = "Unnamed lift"

    const val COPIED_THIS_LAUNCH = "Copied this launch"
    const val ALREADY_STORED = "Already stored"

    fun mapLabel(resortName: String): String = "Map of $resortName"

    internal fun resultCount(count: Int): String = if (count == 1) "1 result" else "$count results"

    internal fun noMatch(typed: String): String = "No runs or lifts match “$typed”."
}

/** Identifiers that tests use to find parts of the screen in both apps. Rows use [ListRow.id]. */
object ElementId {
    const val LOADING = "loading"
    const val MESSAGE = "message"
    const val TRY_AGAIN = "try-again"
    const val MAP = "map"
    const val MAP_FAILED = "map-failed"
    const val CREDIT = "credit"
    const val LIST = "list"
    const val NO_ROUTE = "no-route"
    const val SEARCH = "search"
    const val SEARCH_TEXT = "search-text"
    const val SEARCH_STATUS = "search-status"
    const val SEARCH_CANCEL = "search-cancel"
    const val SELECTED = "selected"
    const val CLEAR = "clear"
}
