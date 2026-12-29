package skimapper.core

import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTimedValue

/** Checks the trial package, which has the style, fonts and icons for every resort, and its example route. */
class VerbierPackageTest {
    private val manifest = PackageManifest.decode(realPackage.read(PackageManifest.PATH))
    private val resort = realResort
    private val style = Json.parseToJsonElement(realPackage.read(STYLE_PATH).decodeToString()).jsonObject

    @Test
    fun findsTheExpectedRoute() {
        val steps = assertNotNull(resort.findRoute())
        assertEquals(
            listOf(
                StepKind.LIFT to "Médran 2",
                StepKind.WALK to null,
                StepKind.RUN to "Mix",
                StepKind.RUN to "Route des Ruinettes",
                StepKind.RUN to "Les Profs",
                StepKind.RUN to "Combe",
                StepKind.RUN to null,
                StepKind.WALK to null,
            ),
            steps.map { it.kind to it.name },
        )
        assertEquals(resort.lifts.single { it.name == "Médran 2" }.line.first(), steps.first().line.first())
        assertEquals(resort.lifts.single { it.name == "Mayentzet" }.line.first(), steps.last().line.last())
        for ((step, next) in steps.zipWithNext()) assertEquals(step.line.last(), next.line.first(), "There is a gap")
    }

    @Test
    fun findsTheRouteInUnder100Milliseconds() {
        resort.findRoute() // Leaves out the time the JVM takes to load the code.
        val (_, time) = measureTimedValue { resort.findRoute() }
        assertTrue(time < 100.milliseconds, "It took $time")
    }

    /** The places that maestro/steps/check-location.yaml uses. */
    @Test
    fun findsTheExpectedPlacesToStart() {
        fun nearest(latitude: Double, longitude: Double): String {
            val time = 0L
            return LocationState(resort, trialBaseMapArea)
                .checked(LocationAccess.PRECISE, time)
                .located(Position(latitude, longitude, accuracyMetres = 5.0, time, isFallback = false), time)
                .rows.first().label
        }
        assertEquals("Nearest: Combe, Run, Red (intermediate), About 10 metres away", nearest(46.0931, 7.2508))
        assertEquals("Nearest: Médran 2, Lift, About 10 metres away", nearest(46.0936, 7.2336))
        assertTrue(nearest(46.0923, 7.2432).startsWith("Nearest: Hattey, Run, Red (intermediate), "))
        assertEquals("No runs or lifts within 500 metres.", nearest(46.0950, 7.2200))
        assertEquals("You're outside the area of this map.", nearest(46.2044, 6.1432))
    }

    @Test
    fun findsTheLimitThatWouldHelpInUnder200Milliseconds() = runTest {
        // No limit helps here, so it has to try them all.
        val finding = searchState(resort).withLimit("Green (novice)")
            .chooseStart("Bottom of Médran 2").chooseEnd("Top of Médran 4")
        val request = assertNotNull(finding.route.request)
        request.find() // Leaves out the time the JVM takes to load the code.
        val (answer, time) = measureTimedValue { request.find() }
        assertNull(answer.steps)
        assertNull(answer.helpful)
        assertTrue(time < 200.milliseconds, "It took $time")
    }

    @Test
    fun everyLimitIsKeptBetweenAllNamedRunsAndLifts() = runTest(timeout = 5.minutes) {
        val searching = searchState(resort).openedForStart()
        val names = (resort.runs.map { it.name } + resort.lifts.map { it.name }).filterNotNull().distinct()
        val points = names.flatMap { searching.typed(it).results }.map { assertNotNull(it.point) }.distinct()
        val finder = RouteFinder(resort)

        for (limit in RouteLimit.entries) {
            val withoutHarderRuns = RouteFinder(resort.copy(runs = resort.runs.filter { limit.allows(it.difficulty) }))
            for (start in points) {
                for (end in points - start) {
                    val ends = RouteEnds(start, end)
                    val answer = RouteRequest(finder, ends, limit).find()
                    for (step in answer.steps.orEmpty()) {
                        assertTrue(step.difficulty?.let(limit::allows) ?: true, "$step with the limit $limit")
                    }
                    assertEquals(withoutHarderRuns.find(ends), answer.steps, "$ends with the limit $limit")
                    if (answer.steps == null) {
                        val expected = limit.higher.find { finder.find(ends, it) != null }
                        assertEquals(expected, answer.helpful, "$ends with the limit $limit")
                    }
                }
            }
        }
    }

    @Test
    fun hasNoRouteWithoutWalkingLinks() {
        assertNull(resort.copy(walkingLinks = emptyList()).findRoute())
    }

    @Test
    fun staysInTheAgreedAreaWithShortWalkingLinks() {
        val points = (resort.runs.map { it.line } + resort.lifts.map { it.line }).flatten()
        assertTrue(points.all { it.longitude in 7.210..7.262 && it.latitude in 46.078..46.108 })
        for (link in resort.walkingLinks) {
            assertTrue(link.line.zipWithNext(::metresBetween).sum() <= 60, "${link.id} is too long")
        }
    }

    @Test
    fun creditsEverySource() {
        for (source in listOf("OpenSkiData", "OpenSkiMap.org", "OpenStreetMap contributors", "ODbL", "Protomaps")) {
            assertTrue(source in resort.credit, source)
        }
        assertTrue("Open Database License" in resort.licence)
    }

    @Test
    fun manifestListsEveryFileWithItsChecksum() {
        assertEquals(filesIn(realPackageLocation) - PackageManifest.PATH, manifest.files.keys)
        for ((path, checksum) in manifest.files) {
            assertEquals(checksum, sha256(realPackage.read(path)), "Run update-manifest.sh, because $path has changed")
        }
    }

    @Test
    fun isUnder10Megabytes() {
        assertTrue(manifest.files.keys.sumOf { realPackage.read(it).size } < 10_000_000)
    }

    @Test
    fun styleReadsOnlyStoredFiles() {
        val addresses = strings(style).filter { "://" in it }
        assertEquals(6, addresses.size, "$addresses")
        for (address in addresses) {
            assertTrue(address.startsWith("file://{package}/") || address.startsWith("pmtiles://file://{package}/"), address)
        }
    }

    @Test
    fun styleHasTheLayersThatDiagnosticsLooksFor() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(emptyList(), MapPart.entries.flatMap { it.layers } - layers.toSet())
    }

    /** The style must use this property, because the country decides which colour goes with each difficulty. */
    @Test
    fun styleDrawsEachRunInTheColourItIsGiven() {
        assertEquals("""["to-color",["get","colour"]]""", paint("runs").getValue("line-color").toString())

        for (difficulty in Difficulty.entries) {
            val changed = resort.copy(runs = listOf(resort.runs.first().copy(difficulty = difficulty)), lifts = emptyList())
            val run = Json.parseToJsonElement(resortGeoJson(changed)).jsonObject.getValue("features").jsonArray.single()
            assertEquals(
                hex(signFor(difficulty, resort.country).colour.rgb),
                run.jsonObject.getValue("properties").jsonObject.getValue("colour").jsonPrimitive.content,
            )
        }
    }

    @Test
    fun theKeyMatchesTheStyle() {
        val lifts = paint("lifts-overview")
        assertEquals(hex(KeyLine.LIFT.colour), lifts.getValue("line-color").jsonPrimitive.content)
        // The style measures dashes in line widths.
        val width = lifts.getValue("line-width").jsonPrimitive.double
        assertEquals(KeyLine.LIFT.dashes, lifts.getValue("line-dasharray").jsonArray.map { it.jsonPrimitive.double * width })
        assertEquals(KeyLine.LIFT.width, width)
        assertEquals(hex(KeyLine.ROUTE.colour), paint("route").getValue("line-color").jsonPrimitive.content)
        assertEquals(hex(KeyLine.BACKGROUND), paint("basemap-earth").getValue("fill-color").jsonPrimitive.content)

        // Zoomed in, only the dashes differ, and every lift is drawn once at each zoom.
        val overview = layer("lifts-overview")
        val close = layer("lifts")
        assertEquals(lifts - "line-dasharray", paint("lifts") - "line-dasharray")
        assertEquals("[1,1.5]", paint("lifts").getValue("line-dasharray").toString())
        assertEquals(overview - "id" - "maxzoom" - "paint", close - "id" - "minzoom" - "paint")
        assertEquals("12", overview.getValue("maxzoom").toString())
        assertEquals("12", close.getValue("minzoom").toString())
    }

    @Test
    fun everyRunHasAnEdgeThatCoversNoOtherRun() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(layers.indexOf("route") + 1, layers.indexOf("runs-edge"))
        assertTrue(layers.indexOf("runs-edge") < layers.indexOf("runs"), "$layers")
        assertEquals(layer("runs") - "id" - "paint", layer("runs-edge") - "id" - "paint")
        assertEquals("#ffffff", paint("runs-edge").getValue("line-color").jsonPrimitive.content)
        assertFalse("line-dasharray" in paint("runs-edge"))

        val edge = widthStops("runs-edge")
        val runs = widthStops("runs")
        assertEquals(runs.keys, edge.keys)
        for ((zoom, width) in edge) {
            assertTrue(width > runs.getValue(zoom), "The runs would hide their edge at zoom $zoom")
            assertTrue(widthStops("route").getValue(zoom) >= width + 4, "The edge would hide the route at zoom $zoom")
        }
    }

    @Test
    fun theRouteIsDrawnUnderneathTheRunsAndLifts() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertTrue(layers.indexOf("route") < minOf(layers.indexOf("runs"), layers.indexOf("lifts")), "$layers")

        val route = widthStops("route")
        val runs = widthStops("runs")
        assertEquals(runs.keys, route.keys)
        for ((zoom, width) in runs) {
            assertTrue(route.getValue(zoom) >= width + 4, "The runs would hide the route at zoom $zoom")
        }
    }

    @Test
    fun onlyTheDotIsDrawnAboveTheRuns() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals("location-dot", layers.last())
        // The circle would dull the colours, which say how hard the runs are.
        assertEquals(layers.indexOf("highlight-edge") - 1, layers.indexOf("location-accuracy"))
        assertEquals(layers.indexOf("runs") - 1, layers.indexOf("location-accuracy-edge"))
        assertTrue(layers.indexOf("runs") < layers.indexOf("lifts"), "$layers")
    }

    /** Runs are solid, so a dashed edge can't be taken for a blue run. */
    @Test
    fun theEdgeOfTheCircleIsDashed() {
        assertEquals(2, paint("location-accuracy-edge").getValue("line-dasharray").jsonArray.size)
        assertFalse("line-dasharray" in paint("runs"))
    }

    /** The style must draw what the core sends: a circle, and a dot whose colour says whether it is old. */
    @Test
    fun styleDrawsThePositionAndItsAccuracy() {
        fun kinds(isStale: Boolean): List<String> {
            val position = Position(46.09, 7.23, accuracyMetres = 5.0, time = 0, isFallback = false)
            val drawn = Json.parseToJsonElement(locationGeoJson(position, hasDot = true, isStale)).jsonObject
            return drawn.getValue("features").jsonArray
                .map { it.jsonObject.getValue("properties").jsonObject.getValue("kind").jsonPrimitive.content }
        }
        val (circle, dot) = kinds(isStale = false)
        val (oldCircle, oldDot) = kinds(isStale = true)
        assertEquals(circle, oldCircle)

        for (id in listOf("location-accuracy", "location-accuracy-edge")) {
            assertEquals("""["==",["get","kind"],"$circle"]""", layer(id).getValue("filter").toString())
        }
        assertEquals(
            """["match",["get","kind"],["$dot","$oldDot"],true,false]""",
            layer("location-dot").getValue("filter").toString(),
        )
        // The dot's colour, then the colour of anything else, which can only be the old dot.
        val colour = paint("location-dot").getValue("circle-color").jsonArray
        assertEquals("""["match",["get","kind"],"$dot"]""", JsonArray(colour.take(3)).toString())
        assertEquals(5, colour.size)
        assertEquals(listOf("#1d4ed8", "#6b7280"), colour.drop(3).map { it.jsonPrimitive.content })
    }

    @Test
    fun theHighlightShowsOnBothSidesOfTheRouteRunsAndLifts() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(listOf("highlight-edge", "highlight", "route"), layers.subList(layers.indexOf("route") - 2, layers.indexOf("route") + 1))

        val edge = widthStops("highlight-edge")
        val band = widthStops("highlight")
        for ((zoom, width) in widthStops("route")) {
            assertTrue(band.getValue(zoom) >= width + 6, "The route would hide the highlight at zoom $zoom")
            assertTrue(edge.getValue(zoom) >= band.getValue(zoom) + 3, "The band would hide its edge at zoom $zoom")
        }
    }

    @Test
    fun theRoutesEndsAreDrawnOnTopOfEverythingButTheDotAndNeverLoseTheirWords() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject }
        val top = layers.takeLast(3).take(2)
        assertEquals(listOf("route-ends", "route-end-labels"), top.map { it.getValue("id").jsonPrimitive.content })
        assertEquals("true", top.last().getValue("layout").jsonObject.getValue("text-allow-overlap").jsonPrimitive.content)
    }

    /** Zoomed out, icons give way to each other so that they don't hide the runs, and a name goes with its icon. */
    @Test
    fun liftNamesAreShownOnlyWithTheirIconsWhenZoomedOut() {
        val overview = layer("lift-overview")
        val icons = layer("lift-icons")
        val labels = layer("lift-labels")
        assertEquals("12", overview.getValue("maxzoom").toString())
        assertEquals(listOf("12", "12"), listOf(icons, labels).map { it.getValue("minzoom").toString() })
        assertTrue(listOf(overview.keys, icons.keys, labels.keys).none { "minzoom" in it && "maxzoom" in it })

        val together = overview.getValue("layout").jsonObject
        assertEquals("true", together.getValue("text-optional").toString())
        assertEquals("false", together.getValue("icon-optional").toString())
        assertEquals(emptyList(), together.keys.filter { "overlap" in it || "ignore-placement" in it })

        // Apart from that, they look the same as the closer layers.
        val iconLayout = icons.getValue("layout").jsonObject
        assertEquals("true", iconLayout.getValue("icon-allow-overlap").toString())
        assertEquals(
            iconLayout - "icon-allow-overlap" + labels.getValue("layout").jsonObject,
            together - "text-optional" - "icon-optional",
        )
        assertEquals(labels.getValue("paint"), overview.getValue("paint"))
        assertEquals(icons.getValue("filter"), overview.getValue("filter"))
    }

    /** The map places the names of the highest layer first, so a peak comes before a village and gives way to the rest. */
    @Test
    fun peaksGiveWayToEveryNameButVillages() {
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject }
        val names = layers.filter { it.getValue("type").jsonPrimitive.content == "symbol" }.map { it.getValue("id").jsonPrimitive.content }
        assertEquals(listOf("basemap-places", "peaks-overview", "peaks"), names.take(3))
        val first = layers.indexOf(layer("basemap-places"))
        assertEquals(listOf(layer("peaks-overview"), layer("peaks")), layers.subList(first + 1, first + 3))
        for (id in listOf("peaks-overview", "peaks")) {
            assertEquals(emptyList(), layer(id).getValue("layout").jsonObject.keys.filter { "overlap" in it || "ignore-placement" in it })
        }
    }

    @Test
    fun onlyTheMainPeaksAreShownWhenZoomedOut() {
        val overview = layer("peaks-overview")
        val close = layer("peaks")
        assertEquals("12", overview.getValue("maxzoom").toString())
        assertEquals("12", close.getValue("minzoom").toString())
        assertFalse("minzoom" in overview || "maxzoom" in close)
        assertEquals("""["==",["get","kind"],"main-peak"]""", overview.getValue("filter").toString())
        assertEquals("""["match",["get","kind"],["peak","main-peak"],true,false]""", close.getValue("filter").toString())

        // The highest have the lowest key, which is placed first. A peak with no height counts as 0.
        val layout = close.getValue("layout").jsonObject
        assertEquals("""["-",["number",["get","height"],0]]""", layout.getValue("symbol-sort-key").toString())
        assertEquals("""["get","label"]""", layout.getValue("text-field").toString())
        assertEquals(overview.getValue("layout"), JsonObject(layout - "symbol-sort-key"))
        assertEquals(paint("peaks-overview"), paint("peaks"))
    }

    /** Otherwise there would be plain strips where the screen goes past the detailed base map. */
    @Test
    fun aWideMapIsDrawnUnderTheDetailedOne() {
        val sources = style.getValue("sources").jsonObject
        val detailed = sources.getValue("basemap").jsonObject
        val layers = style.getValue("layers").jsonArray.map { it.jsonObject }
        assertEquals("background", layers.first().getValue("id").jsonPrimitive.content)

        val parts = listOf("earth", "scrub", "rock", "glaciers", "villages", "forest", "water", "streams", "roads")
        val zooms = setOf("minzoom", "maxzoom")
        var position = 2
        fun check(source: String, tileZoom: Int, parts: List<String>, drawn: Map<String, Int>) {
            assertEquals(detailed + ("maxzoom" to JsonPrimitive(tileZoom)), sources.getValue(source).jsonObject.toMap())

            val wide = layers.filter { it["source"]?.jsonPrimitive?.content == source }
            assertEquals(parts.map { "$source-$it" }, wide.map { it.getValue("id").jsonPrimitive.content })
            assertEquals(wide, layers.drop(position).take(wide.size))
            position += wide.size
            for ((part, layer) in parts.zip(wide)) {
                assertFalse("layout" in layer, "It could show text, which needs fonts")
                assertEquals(layer("basemap-$part") - "id" - "source" - zooms, layer - "id" - "source" - zooms)
                assertEquals(drawn.mapValues { JsonPrimitive(it.value) }, layer.filterKeys { it in zooms })
            }
        }
        check("basemap-wide", BaseMap.WIDE_ZOOM, parts - "scrub" - "streams", drawn = emptyMap())
        check("basemap-wide-9", BaseMap.WIDE_MIDDLE_ZOOM, parts, drawn = mapOf("minzoom" to 10, "maxzoom" to 12))
        check("basemap-wide-11", BaseMap.WIDE_CLOSE_ZOOM, parts, drawn = mapOf("minzoom" to 12))
        val all = parts.dropLast(1) + "cliffs" + "buildings" + "roads"
        assertEquals(all.map { "basemap-$it" }, layers.subList(position, position + all.size).map { it.getValue("id").jsonPrimitive.content })

        assertEquals(paint("basemap-earth").getValue("fill-color"), paint("background").getValue("background-color"))
    }

    /** Smoothing draws each fill twice, which made dragging slower on Android. docs/development.md says more. */
    @Test
    fun theBaseMapsFillsAreDrawnOnce() {
        val fills = style.getValue("layers").jsonArray.map { it.jsonObject }.filter {
            it.getValue("type").jsonPrimitive.content == "fill" && it.getValue("id").jsonPrimitive.content.startsWith("basemap")
        }
        assertTrue(fills.isNotEmpty())
        for (fill in fills) {
            assertEquals("false", fill.getValue("paint").jsonObject["fill-antialias"].toString(), "${fill["id"]}")
        }
    }

    @Test
    fun styleHasTheSourcesThatTheAppsFill() {
        val overlay = searchState(resort).overlay
        val sources = style.getValue("sources").jsonObject.keys
        assertEquals(emptySet(), overlay.geoJson.keys + MapSource.RESORT + MapSource.LOCATION - sources)
    }

    /** Without it, iPhone sometimes leaves out the wide map. docs/development.md says why. */
    @Test
    fun aLayerOfTheDetailedMapIsUnderTheWideOne() {
        val under = style.getValue("layers").jsonArray[1].jsonObject
        assertEquals("basemap-under-wide", under.getValue("id").jsonPrimitive.content)
        assertEquals(layer("basemap-earth") - "id", under - "id")
    }

    /** The line's width at each zoom that the style gives one for. */
    private fun widthStops(layer: String): Map<Double, Double> {
        val width = paint(layer).getValue("line-width").jsonArray
        assertEquals("""["interpolate",["linear"],["zoom"]]""", JsonArray(width.take(3)).toString())
        return width.drop(3).map { it.jsonPrimitive.double }.chunked(2).associate { (zoom, value) -> zoom to value }
    }

    private fun paint(layer: String): JsonObject = layer(layer).getValue("paint").jsonObject

    private fun layer(id: String): JsonObject = style.getValue("layers").jsonArray.map { it.jsonObject }
        .single { it.getValue("id").jsonPrimitive.content == id }

    private fun hex(rgb: Int) = "#" + rgb.toString(16).padStart(6, '0')

    @Test
    fun manifestHasTheBaseMapsArea() {
        // A PMTiles header holds west, south, east and north from byte 102, in ten-millionths of a degree.
        val header = realPackage.read("basemap.pmtiles").copyOf(127)
        val bounds = (0..3).map { side ->
            (0..3).fold(0) { number, byte -> number or ((header[102 + side * 4 + byte].toInt() and 0xff) shl (8 * byte)) } / 1e7
        }
        assertEquals(bounds, manifest.baseMapArea?.run { listOf(west, south, east, north) })
        assertEquals(trialBaseMapArea, manifest.baseMapArea)
    }

    @Test
    fun cameraLimitsLeaveRoomForTheWholeResort() {
        val area = MapArea.around(resort.runs.flatMap { it.line } + resort.lifts.flatMap { it.line })
        val limit = trialBaseMapArea
        assertTrue(area.west > limit.west && area.east < limit.east)
        assertTrue(area.south > limit.south && area.north < limit.north)

        // On a small phone the uncovered map is about 320 by 180 points, with margins of 32 at the top and bottom.
        val pointsPerDegree = 512 * 2.0.pow(BaseMap.MIN_ZOOM) / 360
        for (sideMargin in listOf(MapFocus.SIDE_MARGIN, MapFocus.ROUTE_SIDE_MARGIN)) {
            assertTrue((area.east - area.west) * pointsPerDegree < 320 - 2 * sideMargin)
        }
        assertTrue((area.north - area.south) * pointsPerDegree / cos(area.north * PI / 180) < 180 - 64)
    }

    @Test
    fun fontCoversEveryName() {
        // The package holds the font's characters 0 to 511.
        val names = resort.runs.mapNotNull { it.name } + resort.lifts.mapNotNull { it.name }
        assertEquals(emptyList(), names.filter { name -> name.any { it.code > 511 } })
    }

    private fun filesIn(directory: Path, prefix: String = ""): Set<String> =
        SystemFileSystem.list(directory).filter { it.name != ".DS_Store" }.flatMap {
            if (SystemFileSystem.metadataOrNull(it)?.isDirectory == true) {
                filesIn(it, "$prefix${it.name}/")
            } else {
                setOf(prefix + it.name)
            }
        }.toSet()

    private fun strings(element: JsonElement): List<String> = when (element) {
        is JsonObject -> element.values.flatMap(::strings)
        is JsonArray -> element.flatMap(::strings)
        is JsonPrimitive -> listOf(element.content)
    }
}
