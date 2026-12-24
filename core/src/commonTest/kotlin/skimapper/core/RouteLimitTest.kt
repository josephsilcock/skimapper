package skimapper.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RouteLimitTest {
    private val directory = temporaryDirectory()
    private val file = Path(directory, "hardest-runs")

    private val top = at(0, 10)
    private val middle = at(0, 5)
    private val bottom = at(0, 0)

    private suspend fun load(fault: PackageFault? = null, country: String? = null) =
        assertIs<ResortScreen.Ready>(ResortLoader(realPackage, directory.toString(), fault, country).load())

    @Test
    fun allowsRunsUpToTheHardest() {
        val allowed = RouteLimit.entries.associateWith { limit -> Difficulty.entries.filter(limit::allows) }
        assertEquals(
            mapOf(
                RouteLimit.NONE to Difficulty.entries.toList(),
                RouteLimit.NOVICE to listOf(Difficulty.NOVICE),
                RouteLimit.EASY to listOf(Difficulty.NOVICE, Difficulty.EASY),
                RouteLimit.INTERMEDIATE to listOf(Difficulty.NOVICE, Difficulty.EASY, Difficulty.INTERMEDIATE),
                RouteLimit.ADVANCED to Difficulty.entries - Difficulty.EXPERT,
            ),
            allowed,
        )
    }

    @Test
    fun findsNoRouteDownARunThatIsTooHard() {
        for (limit in RouteLimit.entries) {
            for (difficulty in Difficulty.entries) {
                val finder = RouteFinder(resort(top, bottom, listOf(run("Run", top, bottom, difficulty = difficulty))))
                val steps = finder.find(RouteEnds(top, bottom), limit)
                assertEquals(limit.allows(difficulty), steps != null, "$difficulty with the limit $limit")
            }
        }
    }

    @Test
    fun neverLimitsLiftsAndWalks() {
        val resort = resort(
            start = bottom,
            end = at(1, 10),
            lifts = listOf(lift("Lift", bottom, top)),
            links = listOf(walk("Link", top, at(1, 10))),
        )
        val steps = assertNotNull(RouteFinder(resort).find(resort.route, RouteLimit.NOVICE))
        assertEquals(listOf(StepKind.LIFT, StepKind.WALK), steps.map { it.kind })
    }

    @Test
    fun judgesEachPieceOfARunByItsOwnDifficulty() {
        val pieces = listOf(
            run("run-1", top, middle, name = "Mixed", difficulty = Difficulty.EASY),
            run("run-2", middle, bottom, name = "Mixed", difficulty = Difficulty.INTERMEDIATE),
        )
        val finder = RouteFinder(resort(top, bottom, pieces))
        assertEquals(1, finder.find(RouteEnds(top, middle), RouteLimit.EASY)?.size)
        assertNull(finder.find(RouteEnds(middle, bottom), RouteLimit.EASY))
        assertNull(finder.find(RouteEnds(top, bottom), RouteLimit.EASY))
        assertEquals(2, finder.find(RouteEnds(top, bottom), RouteLimit.INTERMEDIATE)?.size)
    }

    @Test
    fun namesNoLimitWhenOnlyAnExpertRunWouldDo() = runTest {
        val state = searchState(resort(top, bottom, listOf(run("Run", top, bottom, difficulty = Difficulty.EXPERT))))
            .chooseStart("Top of Run").chooseEnd("Bottom of Run")
        assertEquals(
            "No route without runs harder than Black (advanced). There is one if you choose No limit.",
            state.withLimit("Black (advanced)").withRouteFound().route.status,
        )
        assertEquals("1 step", state.withRouteFound().route.status)
    }

    @Test
    fun offersTheSameFiveChoicesInTheCountrysWords() {
        fun words(country: String?) =
            RoutePlan(resort(top, bottom).copy(country = country), RouteLimit.NONE).limitChoices.map { it.words }
        assertEquals(
            listOf("No limit", "Green (novice)", "Blue (easy)", "Red (intermediate)", "Black (advanced)"),
            words("CH"),
        )
        assertEquals(
            listOf(
                "No limit", "Green (novice)", "Green (easy)", "Blue (intermediate)", "Black diamond (advanced)",
            ),
            words("US"),
        )
        assertEquals(
            listOf("No limit", "Green (novice)", "Green (easy)", "Red (intermediate)", "Black (advanced)"),
            words("JP"),
        )
    }

    @Test
    fun marksTheCurrentChoiceAndIdentifiesEach() {
        val choices = RoutePlan(resort(top, bottom), RouteLimit.EASY).limitChoices
        assertEquals(
            listOf("limit-none", "limit-novice", "limit-easy", "limit-intermediate", "limit-advanced"),
            choices.map { it.id },
        )
        assertEquals(listOf("limit-easy"), choices.filter { it.isCurrent }.map { it.id })
    }

    @Test
    fun remembersEachLimitByTheNameInTheResortFile() = runTest {
        val names = mapOf(
            RouteLimit.NOVICE to "novice",
            RouteLimit.EASY to "easy",
            RouteLimit.INTERMEDIATE to "intermediate",
            RouteLimit.ADVANCED to "advanced",
        )
        for ((limit, name) in names) {
            LimitStore(directory).save(limit).join()
            assertEquals(name, readFile(file).decodeToString())
            assertEquals(limit, LimitStore(directory).read())
        }
        LimitStore(directory).save(RouteLimit.NONE).join()
        assertEquals(RouteLimit.NONE, LimitStore(directory).read())
    }

    @Test
    fun hasNoLimitWhenTheFileIsMissingOrDamaged() {
        assertEquals(RouteLimit.NONE, LimitStore(directory).read())
        for (text in listOf("", "Red (intermediate)", "interm", "expert", "\u0000\ufffd")) {
            writeFile(file, text)
            assertEquals(RouteLimit.NONE, LimitStore(directory).read(), "“$text”")
        }
    }

    @Test
    fun savesTheLastOfSeveralQuickChanges() = runTest {
        val store = LimitStore(directory)
        repeat(50) {
            store.save(RouteLimit.NOVICE)
            store.save(RouteLimit.NONE)
            store.save(RouteLimit.ADVANCED)
            store.save(RouteLimit.EASY).join()
            assertEquals(RouteLimit.EASY, store.read())
        }
    }

    @Test
    fun aLimitThatCannotBeSavedStillWorks() = runTest {
        val missing = Path(directory, "missing")
        LimitStore(missing).save(RouteLimit.EASY).join()
        assertEquals(RouteLimit.NONE, LimitStore(missing).read())

        val state = searchState(realResort, limits = LimitStore(missing)).withLimit("Blue (easy)")
        assertEquals("Hardest runs, Blue (easy)", state.route.limitButton.label)
    }

    @Test
    fun startsWithTheRememberedLimitInEachCountrysWords() = runTest {
        assertEquals("Hardest runs, No limit", load().search.route.limitButton.label)

        LimitStore(directory).save(RouteLimit.INTERMEDIATE).join()
        assertEquals("Hardest runs, Red (intermediate)", load().search.route.limitButton.label)
        assertEquals("Hardest runs, Blue (intermediate)", load(country = "US").search.route.limitButton.label)
    }

    @Test
    fun aLimitThatIsChosenIsThereTheNextTime() = runTest {
        load().search.withLimit("Red (intermediate)")
        waitUntilSaved(RouteLimit.INTERMEDIATE)
        val reopened = load().search
        assertNull(reopened.route.status)
        assertEquals(
            "7 steps",
            reopened.chooseStart("Bottom of Médran 2").chooseEnd("Bottom of Mayentzet").withRouteFound().route.status,
        )

        reopened.withLimit("No limit")
        waitUntilSaved(RouteLimit.NONE)
        assertEquals("Hardest runs, No limit", load().search.route.limitButton.label)
    }

    /** In real time, because the test's own clock doesn't wait for other threads. */
    private suspend fun waitUntilSaved(limit: RouteLimit) = withContext(Dispatchers.Default) {
        withTimeout(10.seconds) { while (LimitStore(directory).read() != limit) delay(10.milliseconds) }
    }

    @Test
    fun theLimitSurvivesCopyingThePackageAgain() = runTest {
        load()
        LimitStore(directory).save(RouteLimit.INTERMEDIATE).join()
        val copied = load(PackageFault.NO_ROUTE)
        assertEquals("Copied this launch", copied.loadedFrom)
        assertEquals("Hardest runs, Red (intermediate)", copied.search.route.limitButton.label)
        assertTrue(SystemFileSystem.exists(file))
    }
}
