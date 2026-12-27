package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ResortLoaderTest {
    private val directory = temporaryDirectory()

    private suspend fun load(
        fault: PackageFault? = null,
        source: PackageSource = realPackage,
        country: String? = null,
        included: IncludedResort = IncludedResort.VERBIER,
    ) = ResortLoader(source, directory.toString(), fault, country, included).load()

    @Test
    fun showsTheResortFromItsStoredCopy() = runTest {
        val first = assertIs<ResortScreen.Ready>(load())
        assertEquals("Copied this launch", first.loadedFrom)
        assertTrue("pmtiles://file://$directory/verbier/basemap.pmtiles" in first.mapStyle, first.mapStyle)
        assertTrue("{package}" !in first.mapStyle)

        val second = assertIs<ResortScreen.Ready>(load())
        assertEquals("Already stored", second.loadedFrom)
        assertEquals(first.runs, second.runs)
    }

    @Test
    fun listsEveryRunAndLift() = runTest {
        val screen = assertIs<ResortScreen.Ready>(load())

        assertEquals(realResort.runs.map { it.id }, screen.runs.map { it.id })
        assertEquals(realResort.lifts.map { it.id }, screen.lifts.map { it.id })
        assertTrue(ListRow("run-les-profs", "Les Profs", "Run, Black (advanced)") in screen.runs)
        assertTrue(ListRow("run-unnamed-1", "Unnamed run", "Run, Red (intermediate)") in screen.runs)
        assertTrue(ListRow("lift-medran-2", "Médran 2", "Lift") in screen.lifts)
        assertTrue(ListRow("lift-unnamed-1", "Unnamed lift", "Lift") in screen.lifts)
    }

    @Test
    fun opensTheMapOnTheWholeResort() = runTest {
        val points = (realResort.runs.map { it.line } + realResort.lifts.map { it.line }).flatten()
        val area = assertIs<ResortScreen.Ready>(load()).mapArea
        assertEquals(points.minOf { it.longitude }, area.west)
        assertEquals(points.minOf { it.latitude }, area.south)
        assertEquals(points.maxOf { it.longitude }, area.east)
        assertEquals(points.maxOf { it.latitude }, area.north)
    }

    @Test
    fun theCountryChangesTheMapKeyAndListTogether() = runTest {
        val screen = assertIs<ResortScreen.Ready>(load(country = "US"))
        val profs = ListRow("run-les-profs", "Les Profs", "Run, Black diamond (advanced)")

        assertTrue(profs in screen.runs)
        assertTrue("Black diamond (advanced)" in screen.search.key.map { it.words })
        assertEquals(realResort.runs.map { signFor(it.difficulty, "US").colour }, runColours(screen))

        val normal = assertIs<ResortScreen.Ready>(load())
        assertEquals("Already stored", normal.loadedFrom, "It shouldn't change the stored package")
        assertEquals(realResort.runs.map { signFor(it.difficulty, "CH").colour }, runColours(normal))
    }

    @Test
    fun aCountryThatIsNotListedLooksLikeVerbier() = runTest {
        val normal = assertIs<ResortScreen.Ready>(load())
        val other = assertIs<ResortScreen.Ready>(load(country = "ZZ"))
        assertEquals(normal.search.key, other.search.key)
        assertEquals(normal.runs, other.runs)
        assertEquals(normal.resortGeoJson, other.resortGeoJson)
    }

    private fun runColours(screen: ResortScreen.Ready) =
        Json.parseToJsonElement(screen.resortGeoJson).jsonObject.getValue("features").jsonArray
            .map { it.jsonObject.getValue("properties").jsonObject }
            .filter { it.getValue("kind").jsonPrimitive.content == "run" }
            .map { run ->
                val rgb = run.getValue("colour").jsonPrimitive.content.removePrefix("#").toInt(16)
                RunColour.entries.single { it.rgb == rgb }
            }

    @Test
    fun offersToTryAgainWhenThePackageIsUnreadable() = runTest {
        val message = ResortScreen.Message("Couldn't load this resort.", canRetry = true)
        assertEquals(message, load(PackageFault.UNREADABLE))
        assertIs<ResortScreen.Ready>(load())
    }

    @Test
    fun tryingAgainWorksWhenOnlyTheFirstLoadIsUnreadable() = runTest {
        val loader = ResortLoader(realPackage, directory.toString(), PackageFault.UNREADABLE_ONCE)
        assertEquals(ResortScreen.Message("Couldn't load this resort.", canRetry = true), loader.load())
        assertEquals("Copied this launch", assertIs<ResortScreen.Ready>(loader.load()).loadedFrom)

        val nextLaunch = assertIs<ResortScreen.Ready>(load())
        assertEquals("Copied this launch", nextLaunch.loadedFrom, "The good package should replace it")
        assertEquals("Already stored", assertIs<ResortScreen.Ready>(load()).loadedFrom)
    }

    @Test
    fun keepsFailingWhenThePackageStaysUnreadable() = runTest {
        val loader = ResortLoader(realPackage, directory.toString(), PackageFault.UNREADABLE)
        repeat(2) { assertIs<ResortScreen.Message>(loader.load()) }
    }

    @Test
    fun tryingAgainRepeatsTheCopy() = runTest {
        var failures = 1
        val source = object : PackageSource {
            override fun read(path: String): ByteArray {
                if (path == STYLE_PATH && failures-- > 0) error("Disk error")
                return realPackage.read(path)
            }
        }
        val loader = ResortLoader(source, directory.toString(), fault = null)

        assertIs<ResortScreen.Message>(loader.load())
        assertEquals("Copied this launch", assertIs<ResortScreen.Ready>(loader.load()).loadedFrom)
    }

    @Test
    fun rejectsAnUndamagedPackageInAnUnknownFormat() = runTest {
        val source = FakePackage(files = mutableMapOf(RESORT_PATH to """{"formatVersion": 9}""".encodeToByteArray()))

        assertEquals(ResortScreen.Message("Couldn't load this resort.", canRetry = true), load(source = source))
        assertEquals(listOf(RESORT_PATH), source.copied)
        load(source = source)
        assertEquals(listOf(RESORT_PATH, RESORT_PATH), source.copied, "Trying again should copy it again")
    }

    @Test
    fun cannotLoadAPackageThatDoesNotSayWhatAreaItsBaseMapCovers() = runTest {
        val files = PackageManifest.decode(realPackage.read(PackageManifest.PATH)).files.keys
        val source = FakePackage(files = files.associateWithTo(mutableMapOf()) { realPackage.read(it) })
        assertEquals(ResortScreen.Message("Couldn't load this resort.", canRetry = true), load(source = source))

        source.area = MapArea(west = 7.1, south = 46.0, east = 7.4, north = 46.2)
        val screen = assertIs<ResortScreen.Ready>(load(source = source))
        assertEquals(source.area, screen.baseMapArea)
    }

    /** Between the trial's base map and the edge of this one. */
    @Test
    fun thePackageDecidesWhatIsOutsideTheMap() = runTest {
        suspend fun words(source: PackageSource): String {
            val position = Position(46.16, 7.36, accuracyMetres = 5.0, time = 0, isFallback = false)
            return assertIs<ResortScreen.Ready>(load(source = source)).location
                .checked(LocationAccess.PRECISE, 0).located(position, 0).rows.single().title
        }
        assertEquals("You're outside the area of this map.", words(realPackage))

        val larger = object : PackageSource {
            override fun read(path: String) = realPackage.read(path).let {
                if (path != PackageManifest.PATH) return@let it
                PackageManifest.decode(it).copy(baseMapArea = MapArea(7.15, 46.0275, 7.42, 46.215)).encode()
            }
        }
        assertEquals("No runs or lifts within 500 metres.", words(larger))
    }

    @Test
    fun keepsTheTrialApartFromVerbier() = runTest {
        load()
        assertEquals("Copied this launch", assertIs<ResortScreen.Ready>(load(included = IncludedResort.TRIAL)).loadedFrom)
        assertEquals("Already stored", assertIs<ResortScreen.Ready>(load(included = IncludedResort.TRIAL)).loadedFrom)
        assertEquals("Already stored", assertIs<ResortScreen.Ready>(load()).loadedFrom)
    }

    @Test
    fun refusesAnUnknownResort() {
        assertEquals(IncludedResort.VERBIER, IncludedResort.fromOption(null))
        assertEquals(IncludedResort.TRIAL, IncludedResort.fromOption("trial"))
        assertFailsWith<IllegalArgumentException> { IncludedResort.fromOption("trail") }
    }

    @Test
    fun saysWhenTheResortIsEmpty() = runTest {
        assertEquals(
            ResortScreen.Message("This resort has no runs or lifts.", canRetry = false),
            load(PackageFault.NO_RUNS_OR_LIFTS),
        )
    }

    @Test
    fun asksForTheFontFromTheWebOnlyWithThatFault() = runTest {
        val normal = assertIs<ResortScreen.Ready>(load())
        assertTrue("https://" !in normal.mapStyle)

        val online = assertIs<ResortScreen.Ready>(load(PackageFault.ONLINE_FONT))
        assertEquals(
            normal.mapStyle.replace("file://$directory/verbier/fonts/", "https://example.invalid/fonts/"),
            online.mapStyle,
        )
        assertTrue("https://example.invalid/fonts/{fontstack}/{range}.pbf" in online.mapStyle)

        assertEquals(normal.mapStyle, assertIs<ResortScreen.Ready>(load()).mapStyle)
    }

    @Test
    fun aNormalLaunchReplacesABrokenPackage() = runTest {
        assertEquals("No route found. Try another start or end.", exampleRoute(load(PackageFault.NO_ROUTE)).status)
        val screen = assertIs<ResortScreen.Ready>(load())
        assertEquals("Copied this launch", screen.loadedFrom)
        assertEquals("8 steps", exampleRoute(screen).status)
    }

    private suspend fun exampleRoute(screen: ResortScreen): RoutePlan = assertIs<ResortScreen.Ready>(screen).search
        .chooseStart("Bottom of Médran 2").chooseEnd("Bottom of Mayentzet").withRouteFound().route

    @Test
    fun refusesAnUnknownFault() {
        assertEquals(null, PackageFault.fromOption(null))
        assertEquals(PackageFault.NO_ROUTE, PackageFault.fromOption("no-route"))
        assertFailsWith<IllegalArgumentException> { PackageFault.fromOption("no-rout") }
    }
}
