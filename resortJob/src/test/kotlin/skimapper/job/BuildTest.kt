package skimapper.job

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import skimapper.core.Difficulty
import skimapper.core.Lift
import skimapper.core.Point
import skimapper.core.ResortFile
import skimapper.core.metresBetween
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuildTest {
    private val workspace = Workspace()
    private val bottom = At(0, 0, 1000)
    private val top = At(0, 1000, 1300)
    private val lift = sourceLift("Lift", bottom, top)

    /** From the top of the lift to its bottom, by way of the east. */
    private val run = sourceRun("Run", top, At(400, 500, 1150), bottom)

    private fun build(
        runs: List<JsonObject>,
        lifts: List<JsonObject> = listOf(lift),
        links: List<HandWrittenLink> = emptyList(),
        limits: LowerLimits? = null,
        start: At = bottom,
        end: At = At(400, 500),
    ): Int {
        workspace.sources(runs, lifts)
        workspace.settings("test", start, end, links, limits)
        return workspace.run("build", "test")
    }

    private fun built(
        runs: List<JsonObject>,
        lifts: List<JsonObject> = listOf(lift),
        links: List<HandWrittenLink> = emptyList(),
        limits: LowerLimits? = null,
    ): ResortFile {
        assertEquals(0, build(runs, lifts, links, limits), workspace.output.joinToString("\n"))
        return workspace.resort()
    }

    private fun assertFails(exitCode: Int, message: String) {
        assertEquals(1, exitCode)
        assertContains(workspace.output.joinToString("\n"), message)
    }

    private fun ResortFile.run(name: String) = runs.single { it.name == name }.line
    private fun ResortFile.lift(name: String) = lifts.single { it.name == name }.line

    /** A run that starts [gap] metres east of the top of the lift. */
    private fun runStarting(gap: Int) = sourceRun("Run", At(gap, 1000, 1300), At(400, 500, 1150), bottom)

    @Test
    fun aGapOf3MetresBecomesASharedPoint() {
        val resort = built(listOf(runStarting(3)))

        assertEquals(emptyList(), resort.walkingLinks)
        assertEquals(listOf(top.point, At(3, 1000).point, At(400, 500).point, bottom.point), resort.run("Run"))
        assertEquals(listOf(bottom.point, top.point), resort.lift("Lift"))
    }

    @Test
    fun aGapOf30MetresBecomesAWalkingLink() {
        val resort = built(listOf(runStarting(30)))

        assertEquals(setOf(top.point, At(30, 1000).point), resort.walkingLinks.single().line.toSet())
        assertEquals(3, resort.run("Run").size)
    }

    @Test
    fun aGapOf58MetresBecomesAWalkingLink() {
        val resort = built(listOf(sourceRun("Run", At(58, 1000, 1290), At(400, 500, 1150), bottom)))

        assertEquals(setOf(top.point, At(58, 1000).point), resort.walkingLinks.single().line.toSet())
    }

    @Test
    fun aGapOf70MetresIsLeftOpen() {
        assertFails(build(listOf(runStarting(70))), "The resort doesn't join up")
        assertContains(workspace.output.joinToString("\n"), "Walking links: 0")
    }

    @Test
    fun aHandWrittenLinkClosesAGapOf70Metres() {
        val link = HandWrittenLink(top.point, At(70, 1000).point, "The path past the restaurant")
        val resort = built(listOf(runStarting(70)), links = listOf(link))

        assertEquals(setOf(top.point, At(70, 1000).point), resort.walkingLinks.single().line.toSet())
        assertContains(workspace.report(), "The path past the restaurant")
    }

    @Test
    fun aHandWrittenLinkCannotBeOver300Metres() {
        val link = HandWrittenLink(top.point, At(310, 1000).point, "Too far")
        assertFails(build(listOf(runStarting(310)), links = listOf(link)), "The limit is 300")
    }

    @Test
    fun aHandWrittenLinkCannotClimbOver15Metres() {
        val below = sourceRun("Run", At(70, 1000, 1284), At(400, 500, 1150), bottom)
        val link = HandWrittenLink(top.point, At(70, 1000).point, "Too steep")
        assertFails(build(listOf(below), links = listOf(link)), "climbs 16 metres. The limit is 15")
    }

    @Test
    fun aHandWrittenLinkNeedsKnownHeights() {
        val unknown = sourceRun("Run", At(70, 1000, null), At(400, 500, 1150), bottom)
        val link = HandWrittenLink(top.point, At(70, 1000).point, "Nobody knows how steep")
        assertFails(build(listOf(unknown), links = listOf(link)), "has an end with no known height")
    }

    @Test
    fun aHandWrittenLinkMustStartAndEndSomewhereReal() {
        val link = HandWrittenLink(top.point, At(-300, 1000).point, "Nothing is there")
        assertFails(build(listOf(run), links = listOf(link)), "no lift end or run is within 10 metres")
    }

    @Test
    fun aLinkGoesToTheNearestPointPartWayAlongARun() {
        // The second lift ends 20 metres west of the middle of a run that goes straight down.
        val straight = sourceRun("Straight", top, At(0, 0, 1000), name = "Straight")
        val other = sourceLift("Other", At(-300, 0, 1000), At(-20, 500, 1150))
        val back = sourceRun("Back", bottom, At(-300, 0, 1000))
        val resort = built(listOf(run, straight, back), listOf(lift, other))

        val link = resort.walkingLinks.single { At(-20, 500).point in it.line }
        val joined = link.line.single { it != At(-20, 500).point }
        assertTrue(metresBetween(joined, At(0, 500).point) < 0.1)
        assertEquals(listOf(top.point, joined, bottom.point), resort.run("Straight"))
    }

    @Test
    fun aLiftAndARunCanBeJoinedAtBothEnds() {
        val resort = built(listOf(sourceRun("Run", At(20, 1000, 1300), At(400, 500, 1150), At(20, 0, 1000))))
        assertEquals(
            setOf(setOf(top.point, At(20, 1000).point), setOf(bottom.point, At(20, 0).point)),
            resort.walkingLinks.map { it.line.toSet() }.toSet(),
        )
    }

    @Test
    fun bothEndsOfAShortRunAreJoined() {
        // The lift ends 20 metres from one end of a 30-metre run, and the long run starts 20 metres from its other end.
        val short = sourceRun("Short", At(20, 1000, 1300), At(50, 1000, 1298))
        val long = sourceRun("Run", At(70, 1000, 1297), At(400, 500, 1150), bottom)
        val resort = built(listOf(short, long))

        val links = resort.walkingLinks.map { it.line.toSet() }
        assertContains(links, setOf(top.point, At(20, 1000).point))
        assertContains(links, setOf(At(50, 1000).point, At(70, 1000).point))
    }

    @Test
    fun linesThatAlreadyMeetGetNoLink() {
        // The second run starts 32 metres from the top of the lift, then goes through it. The first run starts there.
        val through = sourceRun("Through", At(-30, 1010, 1303), top, At(-300, 700, 1250), At(-300, 300, 1100), bottom)
        assertEquals(emptyList(), built(listOf(run, through)).walkingLinks)
    }

    @Test
    fun onlyTheShortestLinkIsAddedBetweenTwoLines() {
        // The run's start is 25 metres from the lift, and a point just after it is 20 metres away.
        val near = sourceRun("Run", At(20, 1015, 1301), At(20, 1000, 1300), At(400, 500, 1150), bottom)
        assertEquals(setOf(top.point, At(20, 1000).point), built(listOf(near)).walkingLinks.single().line.toSet())
        assertContains(workspace.report(), "Runs that can only be joined part way along: 1")
        assertContains(workspace.report(), "first 15 m missed")
    }

    @Test
    fun neverJoinsToTheMiddleOfALift() {
        // One run ends 3 metres from the middle of the lift, and another crosses it there.
        val beside = sourceRun("Beside", top, At(300, 700, 1250), At(3, 500, 1150))
        val across = sourceRun("Across", top, At(-300, 600, 1200), At(0, 500, 1150), At(300, 300, 1100), bottom)
        val resort = built(listOf(run, across, beside))

        assertEquals(listOf(bottom.point, top.point), resort.lift("Lift"))
        assertTrue(resort.walkingLinks.none { link -> link.line.any { metresBetween(it, At(0, 500).point) < 1 && it !in resort.run("Across") } })
        assertContains(workspace.report(), "Runs with no way back to a lift: 0")
    }

    @Test
    fun aRunThatEndsBesideTheMiddleOfALiftLeadsNowhere() {
        for (gap in listOf(3, 30)) {
            val beside = sourceRun("Beside", top, At(300, 700, 1250), At(gap, 500, 1150))
            val resort = built(listOf(run, beside))

            assertEquals(listOf(bottom.point, top.point), resort.lift("Lift"))
            assertEquals(emptyList(), resort.walkingLinks, "A gap of $gap metres")
            assertContains(workspace.report(), "Runs with no way back to a lift: 1\n  ${ourId("run", "Beside")}, Beside")
        }
    }

    @Test
    fun aSteepGapIsLeftOpen() {
        val below = sourceRun("Run", At(30, 1000, 1284), At(400, 500, 1150), bottom)
        assertFails(build(listOf(below)), "too steep or with no known height: 1")
        built(listOf(sourceRun("Run", At(30, 1000, 1286), At(400, 500, 1150), bottom)))
    }

    @Test
    fun liftsThatEndCloseTogetherShareAPoint() {
        val second = sourceLift("Second", At(-300, 500, 1100), At(-4, 1000, 1300))
        val back = sourceRun("Back", top, At(-300, 500, 1100))
        val resort = built(listOf(run, back), listOf(lift, second))

        assertEquals(1, resort.lifts.map { it.line.last() }.distinct().size)
        assertEquals(emptyList(), resort.walkingLinks)
    }

    @Test
    fun nothingMovesByMoreThan5Metres() {
        // Several lift ends near one stretch of run, on both sides of it, and near each other.
        val runs = listOf(
            sourceRun("Run", At(3, 1002, 1300), At(300, 990, 1250), At(400, 500, 1150), At(4, -2, 1000)),
            sourceRun("Straight", At(-3, 1003, 1300), At(0, 0, 1000)),
        )
        val lifts = listOf(
            lift,
            sourceLift("North", At(2, 4, 1000), At(150, 1000, 1275)),
            sourceLift("South", At(-2, -4, 1000), At(151, 992, 1275)),
        )
        val resort = built(runs, lifts)

        val sources = runs + lifts
        for ((name, line) in resort.runs.map { it.name to it.line } + resort.lifts.map { it.name to it.line }) {
            val feature = Feature(sources.single { Feature(it).text("name") == name })
            val original = feature.lines.single().map { it.point }
            assertTrue(samples(line).all { distance(it, original) <= 5.01 }, "$name moved away from its line")
            assertTrue(samples(original).all { distance(it, line) <= 5.01 }, "$name no longer covers its line")
        }
    }

    /** Points every metre or so along a line. */
    private fun samples(line: List<Point>) = line.zipWithNext().flatMap { (a, b) ->
        val count = metresBetween(a, b).toInt() + 1
        (0..count).map {
            val part = it.toDouble() / count
            Point(a.longitude + (b.longitude - a.longitude) * part, a.latitude + (b.latitude - a.latitude) * part)
        }
    }

    private fun distance(point: Point, line: List<Point>): Double {
        // Finds the nearest sample, then allows for the point being between two samples.
        return samples(line).minOf { metresBetween(point, it) }.let { if (it <= 5.1) minOf(it, 5.0) else it }
    }

    @Test
    fun aRunMappedUphillIsReversed() {
        val resort = built(listOf(sourceRun("Run", bottom, At(400, 500, 1150), top)))
        assertEquals(listOf(top.point, At(400, 500).point, bottom.point), resort.run("Run"))
        assertContains(workspace.report(), "Reversed, because they were mapped the wrong way round: 1")
    }

    @Test
    fun aRunThatEnds3MetresHigherIsReversed() {
        val gentle = sourceRun("Gentle", At(400, 500, 1150), At(500, 500, 1153))
        val resort = built(listOf(run, sourceRun("To", top, At(500, 500, 1153)), gentle))
        assertEquals(listOf(At(500, 500).point, At(400, 500).point), resort.run("Gentle"))
    }

    @Test
    fun aLiftMappedDownhillIsReversed() {
        assertEquals(listOf(bottom.point, top.point), built(listOf(run), listOf(sourceLift("Lift", top, bottom))).lift("Lift"))
    }

    @Test
    fun aLineThatIsSlightlyTheWrongWayRoundKeepsItsDirection() {
        val flat = sourceRun("Flat", At(400, 500, 1150), At(500, 500, 1152))
        val resort = built(listOf(run, flat, sourceRun("On", At(500, 500, 1152), bottom)))
        assertEquals(listOf(At(400, 500).point, At(500, 500).point), resort.run("Flat"))
        assertContains(workspace.report(), "though it seems slightly wrong: 1\n  ${ourId("run", "Flat")}, Flat")
    }

    @Test
    fun aLineWithNoHeightsKeepsItsDirection() {
        val unknown = sourceRun("Unknown", At(0, 1000, null), At(-300, 500, null), At(0, 0, null))
        val resort = built(listOf(run, unknown))
        assertEquals(top.point, resort.run("Unknown").first())
        assertContains(workspace.report(), "because their heights aren't known: 1\n  ${ourId("run", "Unknown")}, Unknown")
    }

    @Test
    fun leavesOutWhatSkiersCannotUse() {
        val square = JsonArray(listOf(JsonArray(listOf(top, At(100, 900), At(0, 900), top).map { it.json })))
        val runs = listOf(
            run,
            sourceRun("Tour", top, bottom, uses = listOf("skitour", "hike")),
            sourceRun("Freeride", top, bottom, difficulty = "freeride"),
            sourceRun("Extreme", top, bottom, difficulty = "extreme"),
            sourceRun("Unrated", top, bottom, difficulty = null),
            sourceRun("Area", geometry = shape("Polygon", square)),
            sourceRun("Elsewhere", At(5000, 5000), At(5000, 4000)),
        )
        val lifts = listOf(
            lift,
            sourceLift("Planned", bottom, top, status = "planned"),
            sourceLift("Private", bottom, top, access = "private"),
            sourceLift("Train", bottom, top, type = "railway"),
            sourceLift("Funicular", bottom, top, type = "funicular"),
        )
        val resort = built(runs, lifts)

        assertEquals(listOf("Run"), resort.runs.map { it.name })
        assertEquals(setOf("Lift", "Funicular"), resort.lifts.map { it.name }.toSet())
        for (count in listOf(
            "runs that aren't for downhill skiing: 1", "runs with difficulty freeride or extreme: 2",
            "runs with no difficulty: 1", "runs drawn as an area: 1", "lifts that aren't operating: 1",
            "private lifts: 1", "railways: 1",
        )) assertContains(workspace.report(), count)
    }

    @Test
    fun usesOnlyRunsAndLiftsThatAreOperating() {
        for (status in listOf("proposed", "planned", "construction", "disused", "abandoned")) {
            val runs = listOf(
                run,
                sourceRun("Closed", top, bottom, status = status),
                sourceRun("Closed trail", top, bottom, status = status, uses = listOf("hike")),
            )
            val lifts = listOf(
                lift,
                sourceLift("Closed", bottom, top, status = status),
                sourceLift("Closed and private", bottom, top, status = status, access = "private"),
            )
            val resort = built(runs, lifts)

            assertEquals(listOf("Run"), resort.runs.map { it.name }, status)
            assertEquals(listOf("Lift"), resort.lifts.map { it.name }, status)
            for (count in listOf(
                "runs that aren't operating: 2", "runs that aren't for downhill skiing: 0",
                "lifts that aren't operating: 2", "private lifts: 0",
            )) assertContains(workspace.report(), count, message = status)
        }
    }

    @Test
    fun anUnknownStatusOutsideTheAreaDoesNotMatter() {
        built(
            listOf(run, sourceRun("Elsewhere", At(5000, 5000), At(5000, 4000), status = "broken")),
            listOf(lift, sourceLift("Elsewhere", At(5000, 4000), At(5000, 5000), status = "broken")),
        )
        assertContains(workspace.report(), "runs that aren't operating: 0")
        assertContains(workspace.report(), "lifts that aren't operating: 0")
    }

    @Test
    fun listsWhatCrossesTheEdge() {
        val outside = At(0, 2000, 900)
        val runs = listOf(run, sourceRun("Over the edge", top, outside))
        val resort = built(runs, listOf(lift, sourceLift("Next valley", outside, top)))

        assertEquals(1, resort.runs.size)
        assertEquals(1, resort.lifts.size)
        // They have no ID, because they aren't in the resort file or the list of IDs.
        fun start(place: At) = "starts at ${place.point.latitude}, ${place.point.longitude}\n"
        assertContains(workspace.report(), "Runs that cross the area's edge: 1\n  Over the edge, ${start(top)}")
        assertContains(workspace.report(), "Lifts that cross the area's edge: 1\n  Next valley, ${start(outside)}")
    }

    @Test
    fun aLiftInTwoPartsBecomesTwoLifts() {
        val middle = At(0, 500, 1150)
        val parts = JsonArray(listOf(listOf(bottom, middle), listOf(middle, top)).map { part -> JsonArray(part.map { it.json }) })
        val resort = built(listOf(run), listOf(sourceLift("Lift", geometry = shape("MultiLineString", parts))))

        assertEquals(listOf("Lift", "Lift"), resort.lifts.map { it.name })
        assertEquals(2, resort.lifts.map { it.id }.distinct().size)
        assertEquals(
            setOf(listOf(bottom.point, middle.point), listOf(middle.point, top.point)),
            resort.lifts.map { it.line }.toSet(),
        )
    }

    @Test
    fun copiesNamesAndLeavesOutMissingOnes() {
        val awkward = """The "Wall } \ {{"""
        val names = listOf(null, awkward, "A; B")
        val resort = built(listOf(run) + names.mapIndexed { index, name -> sourceRun("$index", top, bottom, name = name) })
        assertEquals(setOf("Run", null, awkward, "A; B"), resort.runs.map { it.name }.toSet())
    }

    @Test
    fun copiesEachDifficulty() {
        val difficulties = mapOf(
            "novice" to Difficulty.NOVICE,
            "easy" to Difficulty.EASY,
            "intermediate" to Difficulty.INTERMEDIATE,
            "advanced" to Difficulty.ADVANCED,
            "expert" to Difficulty.EXPERT,
        )
        val resort = built(listOf(run) + difficulties.keys.map { sourceRun(it, top, bottom, difficulty = it) })
        for ((name, difficulty) in difficulties) {
            assertEquals(difficulty, resort.runs.single { it.name == name }.difficulty, name)
        }
    }

    @Test
    fun countsRunsThatCrossWithoutJoiningThem() {
        val east = sourceRun("East", top, At(-400, 600, 1200), At(400, 400, 1100), bottom)
        val west = sourceRun("West", top, At(400, 600, 1200), At(-400, 400, 1100), bottom)
        assertEquals(0, build(listOf(east, west), end = At(400, 400)), workspace.output.joinToString("\n"))
        val resort = workspace.resort()

        assertContains(workspace.report(), "two runs cross without a shared point: 1")
        assertEquals(4, resort.run("East").size)
        assertEquals(4, resort.run("West").size)
    }

    @Test
    fun theSameSourceAlwaysGivesTheSameFiles() {
        val runs = listOf(runStarting(30), sourceRun("Other", At(-20, 990, 1299), At(-200, 500, 1100), At(-10, 5, 1000)))
        val lifts = listOf(lift, sourceLift("Second", At(-15, 0, 1000), At(-10, 1000, 1300)))
        fun files() = listOf(IDS_FILE, RESORT_FILE, REPORT_FILE).map { workspace.data.resolve("test/$it").readText() }

        built(runs, lifts)
        val first = files()
        built(runs, lifts)
        assertEquals(first, files())
        built(runs.reversed(), lifts.reversed())
        assertEquals(first, files())
    }

    @Test
    fun writesTheCountryAndCreditsEverySource() {
        val resort = built(listOf(run))
        assertEquals("CH", resort.country)
        for (source in listOf(
            "OpenSkiData", "OpenSkiMap.org", "OpenStreetMap contributors", "ODbL", "Skimap.org", "Who's On First",
            "Mapterhorn", "Protomaps",
        )) assertContains(resort.credit, source)
    }

    @Test
    fun aFailedCheckLeavesTheLastGoodFileAlone() {
        built(listOf(run))
        val folder = workspace.data.resolve("test")
        val files = listOf(IDS_FILE, RESORT_FILE, REPORT_FILE)
        val before = files.map { folder.resolve(it).readBytes() }

        // The second lift is on its own, so only half of the lifts join up.
        val alone = sourceLift("Alone", At(1000, 0, 1000), At(1000, 1000, 1300))
        assertFails(build(listOf(run), listOf(lift, alone)), "only 1 of 2 lifts are in its main part, under 90%")

        before.zip(files) { bytes, name -> assertContentEquals(bytes, folder.resolve(name).readBytes()) }
        assertEquals(
            files.toSet() + "settings.json",
            folder.listDirectoryEntries().map { it.name }.toSet(),
        )
    }

    @Test
    fun theLimitsCanBeLoweredWithAReason() {
        val alone = sourceLift("Alone", At(1000, 0, 1000), At(1000, 1000, 1300))
        built(listOf(run), listOf(lift, sourceLift("Twin", bottom, top), alone), limits = LowerLimits(60, 90, "The bus goes there"))
        assertContains(workspace.report(), "The bus goes there")

        assertFails(build(listOf(run), limits = LowerLimits(50, 90, " ")), "the lower limits need a reason")
    }

    @Test
    fun failsIfRunsCannotBeReached() {
        val alone = sourceRun("Alone", At(1000, 1000, 1300), At(1000, 0, 1000))
        assertFails(build(listOf(run, alone)), "only 1 of 2 runs can be reached from its main part")
    }

    @Test
    fun findsPointsOutsideTheArea() {
        val resort = built(listOf(run))
        val settings = readSettings(workspace.data, "test")
        assertEquals(emptyList(), check(resort, settings, emptyList()).problems)

        // The run goes 400 metres east, and the lift stays inside.
        val narrow = settings.copy(area = settings.area.copy(east = At(300, 0).point.longitude))
        assertEquals(
            listOf("${ourId("run", "Run")} is partly outside the area"),
            check(resort, narrow, emptyList()).problems,
        )
    }

    @Test
    fun samplesTheSame50PairsOfLiftsEachTime() {
        val lifts = List(20) { Lift("lift-$it", null, listOf(bottom.point, top.point)) }
        fun sample(from: List<Lift>) = samplePairs(from).map { (a, b) -> a.id to b.id }

        val pairs = sample(lifts)
        assertEquals(50, pairs.distinct().size)
        assertEquals(50, pairs.size)
        assertTrue(pairs.none { (from, to) -> from == to })
        assertEquals(pairs, sample(lifts.reversed()))
    }

    @Test
    fun printsTheSlowestSampleRouteButLeavesItOutOfTheReport() {
        built(listOf(run), listOf(lift, sourceLift("Twin", bottom, top)))

        val message = "the slowest sample route took"
        assertContains(workspace.output.joinToString("\n"), message)
        assertFalse(message in workspace.report())
    }

    @Test
    fun failsIfThereIsNoExampleRoute() {
        // The route starts where a run ends beside the middle of the lift, which leads nowhere.
        val beside = sourceRun("Beside", top, At(300, 700, 1250), At(30, 500, 1150))
        assertFails(build(listOf(run, beside), start = At(30, 500)), "There is no example route")
    }

    @Test
    fun theExampleRouteNeedsALiftAndARun() {
        assertFails(build(listOf(run), end = top), "The example route has no run")
    }

    @Test
    fun oneBadResortDoesNotStopTheOthers() {
        workspace.sources(listOf(run), listOf(lift))
        workspace.settings("bad", bottom, top)
        workspace.settings("good", bottom, At(400, 500))

        assertFails(workspace.run("build"), "Not built: bad")
        assertTrue(workspace.data.resolve("good/$RESORT_FILE").exists())
        assertFalse(workspace.data.resolve("bad/$RESORT_FILE").exists())
    }

    @Test
    fun failsWithNoRunsOrNoLifts() {
        assertFails(build(emptyList()), "There are no runs in its area")
        assertFails(build(listOf(run), emptyList()), "There are no lifts in its area")
    }

    @Test
    fun buildsOnlyTheResortsThatAreNamed() {
        workspace.sources(listOf(run), listOf(lift))
        for (id in listOf("a", "b", "c")) workspace.settings(id, bottom, At(400, 500))
        assertEquals(0, workspace.run("build", "a", "c"), workspace.output.joinToString("\n"))
        assertEquals(listOf(true, false, true), listOf("a", "b", "c").map { workspace.data.resolve(it).resolve(RESORT_FILE).exists() })
        assertEquals(1, workspace.run("build", "a", "d"))
        assertContains(workspace.output.last(), "There is no resort called d")
    }

    @Test
    fun listsTheResortsItKnows() {
        workspace.settings("good", bottom, top)
        assertFails(workspace.run("build", "../good"), "The ones with settings are: good")
    }

    @Test
    fun saysHowToDownloadIfThereAreNoFiles() {
        workspace.settings("test", bottom, top)
        assertFails(workspace.run("build"), "download")
    }

    @Test
    fun stopsAtADamagedFile() {
        build(listOf(run))
        val file = workspace.source.resolve(RUNS_FILE)
        val text = file.readText()
        for (end in listOf(10, text.length / 2, text.length - 5)) {
            file.writeText(text.take(end))
            assertFails(workspace.run("build"), "$RUNS_FILE is damaged")
        }
        file.writeText("""{"type":"FeatureCollection","features":[{"properties":oops}]}""")
        assertFails(workspace.run("build"), "$RUNS_FILE isn't as expected, at feature 1")
    }

    @Test
    fun stopsIfAnythingFollowsTheEndOfAFile() {
        built(listOf(run))
        val before = contents(workspace.data.resolve("test"))
        // Without the check, this would change the resort's files.
        workspace.sources(listOf(sourceRun("Renamed", top, At(400, 500, 1150), bottom)), listOf(lift))
        for (name in listOf(RUNS_FILE, LIFTS_FILE)) {
            val file = workspace.source.resolve(name)
            val good = file.readText()
            for (extra in listOf("word", "}", Workspace.collection(emptyList()))) {
                file.writeText(good + extra)
                assertFails(workspace.run("build"), "$name isn't as expected, at feature 1: something follows the end")
                assertEquals(before, contents(workspace.data.resolve("test")))
            }
            file.writeText(good)
        }
    }

    @Test
    fun acceptsOnlySpaceAfterTheEndOfAFile() {
        build(listOf(run))
        val file = workspace.source.resolve(RUNS_FILE)
        val text = file.readText().trimEnd()
        for (space in listOf("", " \t\r\n\n ")) {
            file.writeText(text + space)
            assertEquals(0, workspace.run("build"), workspace.output.joinToString("\n"))
        }
    }

    @Test
    fun stopsIfAFieldIsNotAsExpected() {
        for ((bad, message) in listOf(
            run.without("difficulty") to "it has no difficulty",
            run.without("uses") to "it has no uses",
            run.without("sources") to "it has no sources",
            sourceRun("Run", top, bottom, sources = listOf("path/1")) to "a source's ID is path/1",
            sourceRun("Run", top, bottom, sources = listOf("way/one")) to "a source's ID is way/one",
            sourceRun("Run", top, bottom, difficulty = "purple") to "difficulty is purple",
            run.without("status") to "it has no status",
            sourceRun("Run", top, bottom, status = "abandoned").without("uses") to "it has no uses",
            sourceRun("Run", top, bottom, status = null) to "status is null, which isn't known",
            sourceRun("Run", top, bottom, status = "broken") to "status is broken, which isn't known",
            sourceRun("Run", top, bottom, status = "broken", uses = listOf("hike")) to "status is broken",
            sourceRun("Run", top, At(0, 2000, 900), status = "broken") to "status is broken",
        )) assertFails(build(listOf(bad)), "$RUNS_FILE isn't as expected, at feature 1: $message")
        for ((bad, message) in listOf(
            lift.without("access") to "it has no access",
            lift.without("status") to "it has no status",
            lift.without("sources") to "it has no sources",
            sourceLift("Lift", bottom, top, type = "catapult") to "liftType is catapult",
            sourceLift("Lift", bottom, top, status = null) to "status is null, which isn't known",
            sourceLift("Lift", bottom, top, status = "broken") to "status is broken, which isn't known",
            sourceLift("Lift", bottom, top, status = "broken", access = "private") to "status is broken",
            sourceLift("Lift", At(0, 2000, 900), top, status = "broken") to "status is broken",
        )) assertFails(build(listOf(run), listOf(bad)), "$LIFTS_FILE isn't as expected, at feature 1: $message")
        assertFails(build(listOf(run, run)), "another feature has the same ID")
    }

    @Test
    fun namesCannotAddLinesToTheReport() {
        val name = "../../x\n\u001b[2J"
        assertEquals(name, built(listOf(run, sourceRun("odd", top, At(-300, 700, 1200), name = name))).runs.single { it.name != "Run" }.name)
        assertContains(workspace.report(), "../../x  [2J")
    }

    @Test
    fun explainsAWrongCommand() {
        assertFails(workspace.run(), "Usage")
        assertFails(workspace.run("publish"), "Usage")
        assertNull(workspace.output.firstOrNull { "Exception" in it })
    }
}
