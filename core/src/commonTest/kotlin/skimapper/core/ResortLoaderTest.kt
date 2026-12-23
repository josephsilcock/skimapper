package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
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

    private suspend fun load(fault: PackageFault? = null, source: PackageSource = realPackage) =
        ResortLoader(source, directory.toString(), fault).load()

    @Test
    fun showsTheResortFromItsStoredCopy() = runTest {
        val first = assertIs<ResortScreen.Ready>(load())
        assertEquals("Copied this launch", first.loadedFrom)
        assertTrue("pmtiles://file://$directory/verbier/basemap.pmtiles" in first.mapStyle, first.mapStyle)
        assertTrue("{package}" !in first.mapStyle)

        val second = assertIs<ResortScreen.Ready>(load())
        assertEquals("Already stored", second.loadedFrom)
        assertEquals(first.steps, second.steps)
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
    fun opensTheMapOnTheWholeRoute() = runTest {
        val area = assertIs<ResortScreen.Ready>(load()).mapArea
        for (point in routeLine(realResort.findRoute().orEmpty())) {
            assertTrue(point.longitude in area.west..area.east && point.latitude in area.south..area.north, "$point")
        }
    }

    @Test
    fun drawsTheWholeRouteAsOneLine() = runTest {
        val screen = assertIs<ResortScreen.Ready>(load())
        val feature = Json.parseToJsonElement(screen.routeGeoJson).jsonObject.getValue("features").jsonArray.single()
        val geometry = feature.jsonObject.getValue("geometry").jsonObject
        assertEquals("LineString", geometry.getValue("type").jsonPrimitive.content)

        val line = geometry.getValue("coordinates").jsonArray.map { point ->
            val (longitude, latitude) = point.jsonArray.map { it.jsonPrimitive.double }
            Point(longitude, latitude)
        }
        assertEquals(routeLine(realResort.findRoute()!!), line)
        assertEquals(realResort.route.start, line.first())
        assertEquals(realResort.route.end, line.last())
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
    fun saysWhenTheResortIsEmpty() = runTest {
        assertEquals(
            ResortScreen.Message("This resort has no runs or lifts.", canRetry = false),
            load(PackageFault.NO_RUNS_OR_LIFTS),
        )
    }

    @Test
    fun stillShowsTheResortWithoutARoute() = runTest {
        val screen = assertIs<ResortScreen.Ready>(load(PackageFault.NO_ROUTE))
        assertEquals(emptyList(), screen.steps)
        assertEquals(realResort.runs.size, screen.runs.size)
        assertEquals("""{"type":"FeatureCollection","features":[]}""", screen.routeGeoJson)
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
        load(PackageFault.NO_ROUTE)
        val screen = assertIs<ResortScreen.Ready>(load())
        assertEquals("Copied this launch", screen.loadedFrom)
        assertTrue(screen.steps.isNotEmpty())
    }

    @Test
    fun refusesAnUnknownFault() {
        assertEquals(null, PackageFault.fromOption(null))
        assertEquals(PackageFault.NO_ROUTE, PackageFault.fromOption("no-route"))
        assertFailsWith<IllegalArgumentException> { PackageFault.fromOption("no-rout") }
    }
}
