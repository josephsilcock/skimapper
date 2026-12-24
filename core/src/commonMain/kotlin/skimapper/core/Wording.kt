package skimapper.core

/** The words that both apps show. */
object Wording {
    const val LOADING = "Loading resort…"
    const val LOAD_FAILED = "Couldn't load this resort."
    const val TRY_AGAIN = "Try again"
    const val NO_RUNS_OR_LIFTS = "This resort has no runs or lifts."
    const val NO_ROUTE = "No route found."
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

    const val LOCATION_HEADING = "Your location"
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

    internal fun nearest(runOrLift: String): String = "Nearest: $runOrLift"

    /** Rounded up to the next 10 metres, and at least 10. */
    internal fun metresAway(centimetres: Long): String =
        "About ${((centimetres + 999) / 1000 * 10).coerceAtLeast(10)} metres away"

    internal fun lastUpdated(minutes: Long): String =
        if (minutes == 1L) "Last updated 1 minute ago" else "Last updated $minutes minutes ago"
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
    const val MY_LOCATION = "my-location"
    const val LOCATION_NEAREST = "location-nearest"
    const val LOCATION_MESSAGE = "location-message"
    const val LOCATION_UPDATED = "location-updated"
    const val OPEN_SETTINGS = "open-settings"
}
