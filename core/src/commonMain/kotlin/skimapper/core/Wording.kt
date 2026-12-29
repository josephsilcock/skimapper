package skimapper.core

import kotlin.math.ceil

/** The words that both apps show. */
object Wording {
    const val LOADING = "Loading resort…"
    const val LOAD_FAILED = "Couldn't load this resort."
    const val TRY_AGAIN = "Try again"
    const val NO_RUNS_OR_LIFTS = "This resort has no runs or lifts."
    const val MAP_FAILED = "Couldn't load the map."

    const val SHOW_LOCATION = "Show my location"
    const val OPEN_SETTINGS = "Open Settings"
    internal const val LOCATION_REFUSED = "SkiMapper can't see your location. You can allow it in Settings."
    internal const val LOCATION_OFF = "Location is turned off on this phone. You can turn it on in Settings."
    internal const val LOCATION_WAITING = "Finding your location…"
    internal const val LOCATION_SLOW = "Still finding your location. This can take longer indoors."
    internal const val LOCATION_APPROXIMATE =
        "Your location is approximate. Allow precise location in Settings to see the nearest run or lift."
    internal const val LOCATION_INACCURATE =
        "Your location isn't accurate enough yet to show the nearest run or lift."
    internal const val LOCATION_OUTSIDE = "You're outside the area of this map."
    internal const val NOTHING_NEAR = "No runs or lifts within ${StartingPlaces.REACH_METRES} metres."

    internal const val MY_LOCATION = "My location"
    internal const val START_REFUSED =
        "SkiMapper can't see your location. Allow it in Settings, or choose another start."
    internal const val START_OFF =
        "Location is turned off on this phone. Turn it on in Settings, or choose another start."
    internal const val START_APPROXIMATE =
        "Your location is approximate. Allow precise location in Settings, or choose another start."
    internal const val START_INACCURATE = "Your location isn't accurate enough yet to start a route."
    internal const val START_OUTSIDE = "You're outside the area of this map. Choose another start."
    internal const val NOWHERE_TO_START =
        "There is nowhere to start within ${StartingPlaces.REACH_METRES} metres. Choose another start."
    internal const val START_CHECK = "Check where you are before you set off."
    internal const val START_CAUTION =
        "$START_CHECK Your location may not be exact, and the ground in between may not be safe."
    internal const val START_MOVED_SHORT = "You've moved."
    internal const val START_MOVED = "$START_MOVED_SHORT Update the route to start from where you are now."
    const val UPDATE_ROUTE = "Update route"

    const val SEARCH = "Search runs and lifts"
    const val SEARCH_PROMPT = "Type the name of a run or lift."
    const val CANCEL = "Cancel"
    const val CLOSE = "Close"
    const val CLEAR = "Clear"
    internal const val SELECTION_CLEARED = "Selection cleared."

    const val FROM = "From"
    const val TO = "To"
    const val CHOOSE_START = "Choose a start"
    const val CHOOSE_END = "Choose an end"
    internal const val HARDEST_RUNS = "Hardest runs"
    internal const val NO_LIMIT = "No limit"
    const val CLEAR_ROUTE = "Clear route"
    internal const val ROUTE_CLEARED = "Route cleared."
    internal const val PLAN_ROUTE = "Plan a route"
    internal const val FINDING_ROUTE = "Finding a route…"
    internal const val NO_ROUTE = "No route found. Try another start or end."
    internal const val SAME_PLACE = "The start and end are the same place."

    /** On the map. */
    internal const val START = "Start"
    internal const val END = "End"

    internal const val LOW_HEIGHT = "low height"
    internal const val MIDDLE_HEIGHT = "middle height"
    internal const val HIGH_HEIGHT = "high height"
    const val MAKE_TALLER = "Make taller"
    const val MAKE_SHORTER = "Make shorter"

    const val SELECTED_HEADING = "Selected"
    const val LOCATION_HEADING = "Your location"
    const val KEY = "Key"
    const val OPEN_KEY = "Key to the map"
    const val CLOSE_KEY = "Close the key to the map"
    const val ROUTE_HEADING = "Route"
    internal const val LIFTS_HEADING = "Lifts"
    internal const val RUNS_HEADING = "Runs"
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

    internal fun nearest(runOrLift: String): String = "Nearest: $runOrLift"

    internal fun metresAway(centimetres: Long): String = "About ${roundedMetres(centimetres)} metres away"

    internal fun startsOn(run: String): String = "Starts on $run"

    internal fun startsAt(lift: String): String = "Starts at $lift"

    internal fun metresAwayWhenFound(centimetres: Long): String = "${metresAway(centimetres)} when this route was found"

    internal fun endIsClose(centimetres: Long): String =
        "The end is only about ${roundedMetres(centimetres)} metres away, in a straight line."

    /** Rounded up to the next 10 metres, and at least 10. */
    private fun roundedMetres(centimetres: Long): Long = ((centimetres + 999) / 1000 * 10).coerceAtLeast(10)

    internal fun lastUpdated(minutes: Long): String = when (minutes) {
        0L -> "Last updated just now"
        1L -> "Last updated 1 minute ago"
        else -> "Last updated $minutes minutes ago"
    }

    internal fun resultCount(count: Int): String = if (count == 1) "1 result" else "$count results"

    internal fun noMatch(typed: String): String = "No runs or lifts match “$typed”."

    internal fun topOf(name: String): String = "Top of $name"

    internal fun bottomOf(name: String): String = "Bottom of $name"

    internal fun noRouteWithin(limit: String, helpful: String): String =
        "No route without runs harder than $limit. There is one if you choose $helpful."

    internal fun stepCount(count: Int): String = if (count == 1) "1 step" else "$count steps"

    internal fun numbered(number: Int, step: String): String = "$number. $step"

    internal fun walkLength(metres: Double): String = "About ${ceil(metres / 10).toInt() * 10} metres"
}

/** Identifiers that tests use to find parts of the screen in both apps. Rows use [ListRow.id]. */
object ElementId {
    const val LOADING = "loading"
    const val MESSAGE = "message"
    const val TRY_AGAIN = "try-again"
    const val MAP = "map"
    const val MAP_FAILED = "map-failed"
    const val CREDIT = "credit"
    const val KEY_BUTTON = "key-button"
    const val KEY_CLOSE = "key-close"
    const val SHEET_HEADING = "sheet-heading"
    const val LIST = "list"
    const val MY_LOCATION = "my-location"
    const val LOCATION_NEAREST = "location-nearest"
    const val LOCATION_MESSAGE = "location-message"
    const val LOCATION_UPDATED = "location-updated"
    const val OPEN_SETTINGS = "open-settings"
    const val ROUTE_START = "route-start"
    const val ROUTE_END = "route-end"
    const val ROUTE_LIMIT = "route-limit"
    const val ROUTE_STATUS = "route-status"
    const val ROUTE_MOVED = "route-moved"
    const val ROUTE_STARTS_AT = "route-starts-at"
    const val ROUTE_CAUTION = "route-caution"
    const val UPDATE_ROUTE = "update-route"
    const val CLEAR_ROUTE = "clear-route"
    const val SEARCH = "search"
    const val SEARCH_TEXT = "search-text"
    const val SEARCH_STATUS = "search-status"
    const val SEARCH_CANCEL = "search-cancel"
    const val SEARCH_CREDIT = "search-credit"
    internal const val RESULT_MY_LOCATION = "result-my-location"
    const val SELECTED = "selected"
    const val CLEAR = "clear"
}
