package skimapper.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log2

/** What the phone lets the app know about where it is. */
enum class LocationAccess {
    /** Not asked yet, refused, or not allowed by the phone. */
    NONE,

    /** Turned off for the whole phone. */
    OFF,
    APPROXIMATE,
    PRECISE,
    ;

    /** Whether to ask the phone for positions. */
    val isAllowed: Boolean get() = this == APPROXIMATE || this == PRECISE
}

/** Where the phone says it is. */
data class Position(
    val latitude: Double,
    val longitude: Double,
    val accuracyMetres: Double,
    /** When it was measured, in milliseconds on the same clock as the `now` given to [LocationState]. */
    val time: Long,
    /** From a source to use only when a better one has gone quiet. */
    val isFallback: Boolean,
)

/** The page of the phone's settings that would put a problem right. */
enum class SettingsPage { APP, LOCATION }

/** Where to move the map. */
class MapMove internal constructor(
    val latitude: Double,
    val longitude: Double,
    /** Zoom in to this unless the map is already closer. Null means that the zoom shouldn't change. */
    val minimumZoom: Double?,
)

/**
 * Where the user is, and what the screen says about it. Each function returns the state after something has happened.
 * Times are in milliseconds, on any clock that keeps going while the app is in the background.
 *
 * It holds the user's position, so it must never be saved, logged or sent anywhere.
 */
class LocationState private constructor(private val source: Source, private val facts: Facts) {
    private class Source(val resort: ResortFile, val baseMapArea: MapArea) {
        val startingPlaces = StartingPlaces(resort)
    }

    private data class Facts(
        val access: LocationAccess = LocationAccess.NONE,
        val position: Position? = null,
        val nearest: StartingPlace? = null,
        val now: Long = 0,
        val waitingSince: Long = 0,
        val wasTapped: Boolean = false,
        /** The user has tapped, and the map hasn't moved to an up-to-date position for it yet. */
        val isMovePending: Boolean = false,
        /** The user has tapped, and hasn't been told an up-to-date result yet. */
        val isResultPending: Boolean = false,
        /** The last tap was the user choosing their location as the start of a route. */
        val isTapForStart: Boolean = false,
        /** The user has chosen their location as the start, and [tapped] hasn't been called for it yet. */
        val isAskingForStart: Boolean = false,
        /** Their location is the start and there is no end yet, so the route has nothing to tell them. */
        val isStartAlone: Boolean = false,
        val move: MapMove? = null,
        val announcement: String? = null,
    )

    internal constructor(resort: ResortFile, baseMapArea: MapArea) :
        this(Source(resort, baseMapArea), Facts())

    val access: LocationAccess get() = facts.access

    /** For the app to carry out once, and then call [moved]. */
    val move: MapMove? get() = facts.move

    /** For a screen reader to say once. The app then calls [announced]. */
    val announcement: String? get() = facts.announcement

    private val isStale: Boolean = facts.position?.let { facts.now - it.time > STALE_MILLISECONDS } ?: false

    /** The "Your location" section, or empty if there shouldn't be one. */
    val rows: List<ListRow> = listOfNotNull(
        facts.nearest?.let {
            val name = Wording.nearest(source.resort.rowOf(it.id).label)
            ListRow(ElementId.LOCATION_NEAREST, name, Wording.metresAway(it.centimetres))
        },
        message()?.let { ListRow(ElementId.LOCATION_MESSAGE, it, detail = null) },
        // Always there with a position, so that the rows below stay where they are when it gets old.
        facts.position?.let {
            val minutes = if (isStale) (facts.now - it.time) / 60_000 else 0
            ListRow(ElementId.LOCATION_UPDATED, Wording.lastUpdated(minutes), detail = null)
        },
    )

    /** Which settings to offer, or null if none would help. */
    val settings: SettingsPage?
        get() = when {
            rows.isEmpty() -> null
            access == LocationAccess.NONE -> SettingsPage.APP
            access == LocationAccess.OFF -> SettingsPage.LOCATION
            access == LocationAccess.APPROXIMATE && facts.position?.isOnMap == true -> SettingsPage.APP
            else -> null
        }

    /** GeoJSON for the style's source called [MapSource.LOCATION]. */
    val geoJson: String = locationGeoJson(facts.position?.takeIf { it.isOnMap }, hasDot = isAccurate, isStale = isStale)

    /** Where the user is, if it is known well enough to start a route there. */
    internal val startPosition: Point? get() = facts.position?.takeIf { isAccurate && !isStale }?.point

    /** Why no route can start where the user is, or null if one can. */
    internal val startProblem: String?
        get() {
            val position = facts.position
            return when {
                facts.isAskingForStart && !access.isAllowed -> Wording.LOCATION_WAITING
                access == LocationAccess.NONE -> Wording.START_REFUSED
                access == LocationAccess.OFF -> Wording.START_OFF
                position == null -> waiting(since = facts.waitingSince)
                isWaiting -> waiting(since = maxOf(facts.waitingSince, position.time + STALE_MILLISECONDS))
                !position.isOnMap -> Wording.START_OUTSIDE
                access == LocationAccess.APPROXIMATE -> Wording.START_APPROXIMATE
                !position.isAccurate -> Wording.START_INACCURATE
                facts.nearest == null -> Wording.NOWHERE_TO_START
                else -> null
            }
        }

    private val isAccurate: Boolean
        get() = access == LocationAccess.PRECISE && facts.position.let { it != null && it.isAccurate }

    private fun message(): String? {
        val position = facts.position
        return when {
            access == LocationAccess.NONE -> Wording.LOCATION_REFUSED.takeIf { facts.wasTapped }
            access == LocationAccess.OFF -> Wording.LOCATION_OFF.takeIf { facts.wasTapped }
            position == null -> waiting(since = facts.waitingSince)
            !position.isOnMap -> Wording.LOCATION_OUTSIDE
            access == LocationAccess.APPROXIMATE -> Wording.LOCATION_APPROXIMATE
            !position.isAccurate -> Wording.LOCATION_INACCURATE
            facts.nearest == null -> Wording.NOTHING_NEAR
            else -> null
        }
    }

    /** Whether a better answer to a tap is on its way. Approximate positions are often old, so they are good enough. */
    private val isWaiting: Boolean
        get() = access.isAllowed && (facts.position == null || access == LocationAccess.PRECISE && isStale)

    private fun waiting(since: Long): String =
        if (facts.now - since >= SLOW_MILLISECONDS) Wording.LOCATION_SLOW else Wording.LOCATION_WAITING

    /** The app has come on screen and starts to look for a position. */
    fun started(now: Long): LocationState = after(facts.copy(now = now, waitingSince = now))

    /** To be called regularly while the app is on screen, because access and the time change what to show. */
    fun checked(access: LocationAccess, now: Long): LocationState = after(facts.with(access, now))

    /**
     * The user has tapped the button or chosen their location as the start of a route, and has answered the system's
     * question if there was one. [searchChanged] has to be called first, because it tells the two apart.
     */
    fun tapped(access: LocationAccess, now: Long): LocationState {
        val isForStart = facts.isAskingForStart
        val tapped = facts.with(access, now).copy(
            wasTapped = true,
            isMovePending = !isForStart,
            isResultPending = !isForStart || facts.isStartAlone,
            isTapForStart = isForStart,
            isAskingForStart = false,
        )
        return after(tapped, isTap = true)
    }

    /** The phone has given a position. */
    fun located(position: Position, now: Long): LocationState {
        val previous = facts.position
        val hasBetterSource = position.isFallback && previous != null && !previous.isFallback &&
            position.time - previous.time < FALLBACK_MILLISECONDS
        // Phones can start with a position from long ago. Android updates an approximate one only every 10 minutes, so
        // an old one is the best there is.
        val isOld = access == LocationAccess.PRECISE && now - position.time > STALE_MILLISECONDS
        if (!access.isAllowed || hasBetterSource || isOld) return this
        return after(facts.copy(position = position, nearest = nearest(position), now = now))
    }

    /** The user has moved the map, or chosen something else to see on it. */
    fun mapMovedByUser(): LocationState = LocationState(source, facts.copy(isMovePending = false, move = null))

    /** The user has just chosen their location as the start of a route, and [tapped] will follow. */
    internal fun chosenAsStart(): LocationState = LocationState(source, facts.copy(isAskingForStart = true))

    /**
     * To be called after each change to search or the route, so that a tap from before it can't move the map again, and
     * the result of choosing this as the start isn't announced once it is out of date.
     */
    fun searchChanged(old: SearchState, new: SearchState): LocationState {
        val isNewChoice = new.choice !== old.choice
        val state = if (isNewChoice || new.focus !== old.focus) mapMovedByUser() else this
        val isStart = new.route.isFromMyLocation
        val isStartAlone = isStart && !new.route.hasBothEnds
        val changed = state.facts.copy(
            isAskingForStart = isStart && (state.facts.isAskingForStart || isNewChoice && new.choice?.isMyLocation == true),
            isStartAlone = isStartAlone,
            isResultPending = state.facts.isResultPending && (isStartAlone || !state.facts.isTapForStart),
        )
        return if (changed == state.facts) state else LocationState(source, changed)
    }

    fun moved(): LocationState = LocationState(source, facts.copy(move = null))

    fun announced(): LocationState = LocationState(source, facts.copy(announcement = null))

    private fun Facts.with(access: LocationAccess, now: Long): Facts =
        if (access == this.access) {
            copy(now = now)
        } else {
            // A position from before the change may be one that the app may no longer know.
            copy(access = access, now = now, waitingSince = now, position = null, nearest = null, move = null)
        }

    private fun nearest(position: Position): StartingPlace? {
        if (access != LocationAccess.PRECISE || !position.isAccurate || !position.isOnMap) return null
        return source.startingPlaces.near(position.point).firstOrNull()
    }

    /** Answers the user's tap if that is now possible. Returns this same object if nothing has changed on the screen. */
    private fun after(facts: Facts, isTap: Boolean = false): LocationState {
        val next = LocationState(source, facts)
        var answered = facts
        // While waiting, a tap is answered with what is known, and once more when an up-to-date position arrives.
        val canAnswer = isTap || !next.isWaiting
        if (facts.isMovePending && facts.position != null && canAnswer) {
            answered = answered.copy(isMovePending = next.isWaiting, move = next.moveToPosition())
        }
        if (facts.isResultPending && next.rows.isNotEmpty() && canAnswer) {
            // While waiting, the second row says how old the position is.
            val result = if (next.isWaiting) next.rows else next.rows.take(1)
            answered = answered.copy(announcement = result.joinToString { it.label }, isResultPending = next.isWaiting)
        }
        return when {
            answered != facts -> LocationState(source, answered)
            facts.copy(now = this.facts.now) == this.facts && next.rows == rows && next.geoJson == geoJson &&
                next.startProblem == startProblem -> this
            else -> next
        }
    }

    private fun moveToPosition(): MapMove? = facts.position?.takeIf { it.isOnMap }?.let {
        MapMove(it.latitude, it.longitude, if (isAccurate) zoomToShowNearest(it) else null)
    }

    /** The closest zoom, up to [BaseMap.LOCATION_ZOOM], that keeps the nearest run or lift in view around [position]. */
    private fun zoomToShowNearest(position: Position): Double {
        val metres = facts.nearest?.let { it.centimetres / 100.0 } ?: StartingPlaces.REACH_METRES.toDouble()
        val metresAround = 2 * PI * EARTH_RADIUS_METRES * cos(position.latitude * PI / 180)
        // The map is 512 points wide at zoom 0, and twice as wide at each zoom after that.
        return minOf(BaseMap.LOCATION_ZOOM, log2(NEAREST_POINTS / metres * metresAround / 512))
    }

    private val Position.point get() = Point(longitude, latitude)
    private val Position.isAccurate get() = accuracyMetres <= ACCURATE_METRES
    private val Position.isOnMap
        get() = source.baseMapArea.run { longitude in west..east && latitude in south..north }

    private companion object {
        const val ACCURATE_METRES = 100.0

        /** How far from the middle of the map the nearest run or lift can be. Maps can be only about 100 points high. */
        const val NEAREST_POINTS = 50.0
        const val SLOW_MILLISECONDS = 30_000L
        const val STALE_MILLISECONDS = 60_000L
        const val FALLBACK_MILLISECONDS = 10_000L
    }
}
