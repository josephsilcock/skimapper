package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LocationStateTest {
    private val run = run("a", metres(-200, 0), metres(200, 0), name = "Combe", difficulty = Difficulty.INTERMEDIATE)
    private val lift = lift("Médran", metres(0, 300), metres(0, 600))
    private val resort = resort(run.line.first(), run.line.last(), listOf(run), listOf(lift))
    private val opened = LocationState(resort, trialBaseMapArea)

    private val finding = "Finding your location…"
    private val stillFinding = "Still finding your location. This can take longer indoors."
    private val refused = "SkiMapper can't see your location. You can allow it in Settings."
    private val off = "Location is turned off on this phone. You can turn it on in Settings."
    private val approximate =
        "Your location is approximate. Allow precise location in Settings to see the nearest run or lift."
    private val inaccurate = "Your location isn't accurate enough yet to show the nearest run or lift."
    private val outside = "You're outside the area of this map."
    private val combeOnly = listOf("Nearest: Combe, Run, Red (intermediate)", "About 10 metres away")
    private val justNow = "Last updated just now"
    private val combe = combeOnly + justNow

    private fun position(
        point: Point = metres(0, 0),
        accuracy: Double = 5.0,
        time: Long = 0,
        isFallback: Boolean = false,
    ) = Position(point.latitude, point.longitude, accuracy, time, isFallback)

    private fun allowed(access: LocationAccess = LocationAccess.PRECISE) = opened.started(0).checked(access, 0)

    private val LocationState.words get() = rows.flatMap { listOfNotNull(it.title, it.detail) }

    /** Whether the accuracy, a dot and an old dot are drawn. */
    private val LocationState.drawn
        get() = Json.parseToJsonElement(geoJson).jsonObject.getValue("features").jsonArray
            .map { it.jsonObject.getValue("properties").jsonObject.getValue("kind").jsonPrimitive.content }

    @Test
    fun showsNothingUntilLocationIsAllowedOrTheUserTaps() {
        for (access in listOf(LocationAccess.NONE, LocationAccess.OFF)) {
            val state = allowed(access)
            assertEquals(emptyList(), state.words)
            assertEquals(emptyList(), state.drawn)
            assertNull(state.settings)
            assertNull(state.announcement)
        }
    }

    @Test
    fun aTapSaysWhyThereIsNoLocation() {
        val none = allowed(LocationAccess.NONE).tapped(LocationAccess.NONE, 0)
        assertEquals(listOf(refused), none.words)
        assertEquals(SettingsPage.APP, none.settings)
        assertEquals(refused, none.announcement)
        assertNull(none.move)

        val turnedOff = allowed(LocationAccess.OFF).tapped(LocationAccess.OFF, 0)
        assertEquals(listOf(off), turnedOff.words)
        assertEquals(SettingsPage.LOCATION, turnedOff.settings)
        assertEquals(off, turnedOff.announcement)
    }

    @Test
    fun saysThatItIsLookingAndThenThatItIsSlow() {
        assertEquals(listOf(finding), allowed().words)
        assertEquals(listOf(finding), allowed().checked(LocationAccess.PRECISE, 29_999).words)
        val slow = allowed().checked(LocationAccess.PRECISE, 30_000)
        assertEquals(listOf(stillFinding), slow.words)
        assertNull(slow.settings)
        assertEquals(combe, slow.located(position(time = 31_000), 31_000).words)
    }

    @Test
    fun timeInTheBackgroundIsNotSpentLooking() {
        assertEquals(listOf(finding), allowed().started(90_000).checked(LocationAccess.PRECISE, 90_000).words)
    }

    @Test
    fun showsTheNearestRunOrLiftAndUpdatesIt() {
        val state = allowed().located(position(), 0)
        assertEquals(combe, state.words)
        assertEquals("Nearest: Combe, Run, Red (intermediate), About 10 metres away", state.rows.first().label)
        assertEquals(listOf("accuracy", "dot"), state.drawn)
        assertNull(state.settings)

        val moved = state.located(position(metres(0, 311), time = 1000), 1000)
        assertEquals(listOf("Nearest: Médran, Lift", "About 20 metres away", justNow), moved.words)
    }

    @Test
    fun roundsTheDistanceUp() {
        fun distance(north: Int) = allowed().located(position(metres(0, -north)), 0).rows.first().detail
        assertEquals("About 10 metres away", distance(10))
        assertEquals("About 20 metres away", distance(11))
        assertEquals("About 130 metres away", distance(121))
    }

    @Test
    fun needsAccuracyOf100Metres() {
        val enough = allowed().tapped(LocationAccess.PRECISE, 0).located(position(accuracy = 100.0), 0)
        assertEquals(combe, enough.words)
        assertEquals(listOf("accuracy", "dot"), enough.drawn)
        assertEquals(15.0, enough.move?.minimumZoom)

        val tooLittle = allowed().tapped(LocationAccess.PRECISE, 0).located(position(accuracy = 100.1), 0)
        assertEquals(listOf(inaccurate, justNow), tooLittle.words)
        assertEquals(listOf("accuracy"), tooLittle.drawn)
        assertNull(tooLittle.settings)
        assertNull(assertNotNull(tooLittle.move).minimumZoom)
    }

    @Test
    fun approximateLocationNamesNoRunOrLift() {
        val state = allowed(LocationAccess.APPROXIMATE).tapped(LocationAccess.APPROXIMATE, 0)
        assertEquals(listOf(finding), state.words)
        assertNull(state.settings)

        // Even if the phone claims to be accurate.
        for (accuracy in listOf(5.0, 2000.0)) {
            val located = state.located(position(accuracy = accuracy), 0)
            assertEquals(listOf(approximate, justNow), located.words)
            assertEquals(listOf("accuracy"), located.drawn)
            assertEquals(SettingsPage.APP, located.settings)
            assertNull(assertNotNull(located.move).minimumZoom)
        }
    }

    @Test
    fun saysWhenNothingIsNear() {
        val state = allowed().located(position(metres(0, -600)), 0)
        assertEquals(listOf("No runs or lifts within 500 metres.", justNow), state.words)
        assertEquals(listOf("accuracy", "dot"), state.drawn)
    }

    @Test
    fun drawsNothingOutsideTheMapAndDoesNotMove() {
        val far = Point(6.1432, 46.2044)
        for (access in listOf(LocationAccess.PRECISE, LocationAccess.APPROXIMATE)) {
            val state = allowed(access).located(position(far), 0)
            assertEquals(listOf(outside, justNow), state.words)
            assertEquals(emptyList(), state.drawn)
            assertNull(state.settings)

            val tapped = state.tapped(access, 0)
            assertNull(tapped.move)
            assertEquals(outside, tapped.announcement)
            // The tap has been answered, so coming back to the map later doesn't move it.
            assertNull(tapped.located(position(time = 1000), 1000).move)
        }
        val edge = trialBaseMapArea
        assertEquals(listOf("accuracy", "dot"), allowed().located(position(Point(edge.west, edge.south)), 0).drawn)
        assertEquals(emptyList(), allowed().located(position(Point(edge.west - 0.0001, edge.south)), 0).drawn)
    }

    @Test
    fun saysHowOldThePositionIs() {
        val state = allowed().located(position(), 0)
        fun at(time: Long) = state.checked(LocationAccess.PRECISE, time)
        assertEquals(combe, at(0).words)
        assertEquals(combe, at(60_000).words)
        assertEquals(listOf("accuracy", "dot"), at(60_000).drawn)

        assertEquals(combeOnly + "Last updated 1 minute ago", at(60_001).words)
        assertEquals(listOf("accuracy", "old-dot"), at(60_001).drawn)
        assertEquals(combeOnly + "Last updated 2 minutes ago", at(179_999).words)

        val updated = at(120_000).located(position(time = 121_000), 121_000)
        assertEquals(combe, updated.words)
        assertEquals(listOf("accuracy", "dot"), updated.drawn)

        val message = allowed().located(position(accuracy = 500.0), 0).checked(LocationAccess.PRECISE, 60_001)
        assertEquals(listOf(inaccurate, "Last updated 1 minute ago"), message.words)

        val rough = allowed(LocationAccess.APPROXIMATE).located(position(accuracy = 2000.0), 0)
        assertEquals(listOf(approximate, justNow), rough.checked(LocationAccess.APPROXIMATE, 60_000).words)
        assertEquals(
            listOf(approximate, "Last updated 1 minute ago"),
            rough.checked(LocationAccess.APPROXIMATE, 60_001).words,
        )
    }

    @Test
    fun ignoresAPositionFromLongAgo() {
        assertEquals(listOf(finding), allowed().located(position(time = -60_001), 0).words)
        assertEquals(combe, allowed().located(position(time = -60_000), 0).words)
        assertEquals(
            listOf(approximate, "Last updated 9 minutes ago"),
            allowed(LocationAccess.APPROXIMATE).located(position(time = -540_000), 0).words,
        )
    }

    @Test
    fun usesAFallbackOnlyWhenTheBetterSourceIsQuiet() {
        val state = allowed().located(position(), 0)
        fun fallback(time: Long) = state.located(position(accuracy = 500.0, time = time, isFallback = true), time)
        assertEquals(combe, fallback(9_999).words)
        assertEquals(listOf(inaccurate, justNow), fallback(10_000).words)

        val onlyFallback = allowed().located(position(accuracy = 500.0, isFallback = true), 0)
        assertEquals(combe, onlyFallback.located(position(time = 1, isFallback = true), 1).words)
        assertEquals(combe, onlyFallback.located(position(time = 1), 1).words)
    }

    @Test
    fun aTapMovesTheMapOnce() {
        val state = allowed().located(position(), 0)
        assertNull(state.move)

        val tapped = state.tapped(LocationAccess.PRECISE, 0)
        val move = assertNotNull(tapped.move)
        assertEquals(metres(0, 0), Point(move.longitude, move.latitude))
        assertEquals(15.0, move.minimumZoom)
        assertNull(tapped.moved().move)
        assertNull(tapped.moved().located(position(metres(50, 0), time = 1000), 1000).move)
        assertNotSame(move, assertNotNull(tapped.moved().tapped(LocationAccess.PRECISE, 0).move))
    }

    @Test
    fun aTapKeepsTheNearestRunOrLiftInView() {
        fun zoom(metresSouth: Int) = assertNotNull(
            allowed().located(position(metres(0, -metresSouth)), 0).tapped(LocationAccess.PRECISE, 0).move?.minimumZoom,
        )
        assertEquals(15.0, zoom(0))
        assertEquals(15.0, zoom(10))
        assertEquals(15.0, zoom(80))
        assertEquals(13.1, zoom(300), absoluteTolerance = 0.05)
        assertEquals(12.4, zoom(500), absoluteTolerance = 0.05)
        // With nothing near, the map shows as far as was looked.
        assertEquals(zoom(500), zoom(600), absoluteTolerance = 0.001)

        for (metres in listOf(300, 500)) {
            // The run is straight north, and a degree north is as many points as a degree east over the cosine.
            val user = metres(0, -metres)
            val pointsPerDegree = 512 * 2.0.pow(zoom(metres)) / 360 / cos(user.latitude * PI / 180)
            assertEquals(50.0, (metres(0, 0).latitude - user.latitude) * pointsPerDegree, absoluteTolerance = 0.1)
        }
    }

    @Test
    fun theMapMovesWhenTheFirstPositionArrivesUnlessTheUserHasMovedIt() {
        val waiting = allowed().tapped(LocationAccess.PRECISE, 0)
        assertNull(waiting.move)
        assertNotNull(waiting.located(position(), 0).move)
        assertNull(waiting.mapMovedByUser().located(position(), 0).move)
        assertNotNull(waiting.mapMovedByUser().tapped(LocationAccess.PRECISE, 0).located(position(), 0).move)
    }

    /** Whether a tap that is waiting for a position still moves the map if search changes like this meanwhile. */
    private fun movesAfter(old: SearchState, new: SearchState): Boolean =
        allowed().tapped(LocationAccess.PRECISE, 0).searchChanged(old, new).located(position(), 0).move != null

    @Test
    fun choosingAResultWhileWaitingKeepsTheMapWhereThatPutIt() {
        val search = searchState(resort)
        val selected = search.chooseItem("Combe")
        assertFalse(movesAfter(search, selected))
        assertFalse(movesAfter(selected, selected.chooseItem("Combe")))
        assertFalse(movesAfter(selected, selected.cleared()))
        // The first end leaves the map alone, but the user has still gone on to something else.
        assertFalse(movesAfter(search, search.chooseStart("Top of Combe")))
    }

    @Test
    fun aRouteFoundWhileWaitingKeepsTheMapOnTheRoute() = runTest {
        val finding = searchState(resort).chooseStart("Top of Combe").chooseEnd("Bottom of Combe")
        val found = finding.withRouteFound()
        assertFalse(movesAfter(finding, found))
        assertFalse(movesAfter(found, found.routeCleared()))

        // With something selected, a new limit's route leaves the map alone.
        val limiting = found.chooseItem("Médran").withLimit("Blue (easy)")
        assertTrue(movesAfter(limiting, limiting.withRouteFound()))
    }

    @Test
    fun openingSearchTypingAndCancellingLeaveATapWaiting() {
        val search = searchState(resort)
        val typed = search.opened().typed("combe")
        assertTrue(movesAfter(search, search.opened()))
        assertTrue(movesAfter(search.opened(), typed))
        assertTrue(movesAfter(typed, typed.cancelled()))
        assertTrue(movesAfter(search, search.withLimit("Blue (easy)")))
    }

    @Test
    fun choosingAResultStopsAMoveThatHasNotBeenMadeAndTheNextTapMovesAgain() {
        val search = searchState(resort)
        val selected = search.chooseItem("Combe")
        val chosen = allowed().located(position(), 0).tapped(LocationAccess.PRECISE, 0).searchChanged(search, selected)
        assertNull(chosen.move)
        assertEquals(combe, chosen.words)
        assertNotNull(chosen.tapped(LocationAccess.PRECISE, 0).move)
    }

    @Test
    fun announcesTheFirstResultAfterATapAndNothingLater() {
        val waiting = allowed().tapped(LocationAccess.PRECISE, 0)
        assertEquals(finding, waiting.announcement)
        val slow = waiting.announced().checked(LocationAccess.PRECISE, 30_000)
        assertNull(slow.announcement)

        val located = slow.located(position(time = 31_000), 31_000)
        assertEquals("Nearest: Combe, Run, Red (intermediate), About 10 metres away", located.announcement)
        val later = located.announced().located(position(metres(0, 300), time = 32_000), 32_000)
        assertNull(later.announcement)

        // Each tap is answered, even if the answer is the same.
        assertEquals(finding, waiting.announced().tapped(LocationAccess.PRECISE, 0).announcement)
        assertNotNull(later.tapped(LocationAccess.PRECISE, 32_000).announcement)
    }

    /** Opened again after an hour, and tapped before there is a new position. */
    private fun tappedWithAnOldPosition(access: LocationAccess = LocationAccess.PRECISE) =
        allowed(access).located(position(), 0).started(HOUR).checked(access, HOUR).tapped(access, HOUR)

    @Test
    fun aTapWithAnOldPositionIsAnsweredAgainByTheNextOne() {
        val tapped = tappedWithAnOldPosition()
        assertEquals(metres(0, 0), tapped.move?.let { Point(it.longitude, it.latitude) })
        assertEquals(
            "Nearest: Combe, Run, Red (intermediate), About 10 metres away, Last updated 60 minutes ago",
            tapped.announcement,
        )

        var waiting = tapped.moved().announced()
        for (time in listOf(HOUR, HOUR + 1000, HOUR + 2000, HOUR + 60_000)) {
            waiting = waiting.checked(LocationAccess.PRECISE, time)
            assertNull(waiting.move)
            assertNull(waiting.announcement)
        }

        val now = HOUR + 63_000
        val located = waiting.located(position(metres(0, 311), time = now), now)
        assertEquals(metres(0, 311), located.move?.let { Point(it.longitude, it.latitude) })
        assertEquals("Nearest: Médran, Lift, About 20 metres away", located.announcement)

        val later = located.moved().announced().located(position(time = now + 1000), now + 1000)
        assertNull(later.move)
        assertNull(later.announcement)
    }

    @Test
    fun theMapStaysWhereTheUserMovesItAfterATapWithAnOldPosition() {
        val located = tappedWithAnOldPosition().moved().announced()
            .checked(LocationAccess.PRECISE, HOUR + 1000)
            .mapMovedByUser()
            .located(position(metres(0, 311), time = HOUR + 3000), HOUR + 3000)
        assertNull(located.move)
        assertEquals("Nearest: Médran, Lift, About 20 metres away", located.announcement)
    }

    @Test
    fun anOldApproximatePositionAnswersATap() {
        val tapped = tappedWithAnOldPosition(LocationAccess.APPROXIMATE)
        assertNotNull(tapped.move)
        assertEquals(approximate, tapped.announcement)
        val located = tapped.moved().announced().located(position(time = HOUR + 3000), HOUR + 3000)
        assertNull(located.move)
        assertNull(located.announcement)
    }

    @Test
    fun showsTheRightStateAfterAChangeInSettings() {
        val none = opened.started(0).tapped(LocationAccess.NONE, 0).announced()
        val allowed = none.started(5000).checked(LocationAccess.PRECISE, 5000)
        assertEquals(listOf(finding), allowed.words)
        val located = allowed.located(position(time = 5000), 5000)
        assertEquals(combe, located.words)
        assertEquals(metres(0, 0), located.move?.let { Point(it.longitude, it.latitude) })

        for ((access, words) in listOf(LocationAccess.NONE to refused, LocationAccess.OFF to off)) {
            val removed = located.checked(access, 6000)
            assertEquals(listOf(words), removed.words)
            assertEquals(emptyList(), removed.drawn)
            assertEquals(removed.words, removed.located(position(time = 6000), 6000).words)
        }
        // What was known precisely is forgotten.
        assertEquals(emptyList(), located.checked(LocationAccess.APPROXIMATE, 6000).drawn)
        assertEquals(emptyList(), allowed().located(position(), 0).checked(LocationAccess.NONE, 0).words)
    }

    @Test
    fun isTheSameObjectWhileNothingChanges() {
        val state = allowed().located(position(), 0)
        assertSame(state, state.checked(LocationAccess.PRECISE, 1000))
        assertNotSame(state, state.checked(LocationAccess.PRECISE, 60_001))
    }

    @Test
    fun theCircleIsAsBigAsTheAccuracy() {
        val circle = Json.parseToJsonElement(allowed().located(position(accuracy = 80.0), 0).geoJson).jsonObject
            .getValue("features").jsonArray.first().jsonObject.getValue("geometry").jsonObject
            .getValue("coordinates").jsonArray.single().jsonArray
            .map { Json.decodeFromJsonElement(PointSerializer, it) }
        assertEquals(circle.first(), circle.last())
        for (point in circle) {
            val distance = metresBetween(metres(0, 0), point)
            assertTrue(distance in 79.9..80.1, "$distance")
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
