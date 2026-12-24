package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class SearchTest {
    private fun resortOf(runs: List<Run> = emptyList(), lifts: List<Lift> = emptyList()) =
        resort(at(0, 0), at(0, 1), runs, lifts)

    /** Runs with these names, too far apart to be joined. */
    private fun runsNamed(vararg names: String?) =
        resortOf(names.mapIndexed { index, name -> run("run-$index", at(index * 10, 1), at(index * 10, 0), name = name) })

    private fun ResortFile.found(text: String) = ResortSearch(this).find(text).map { it.row.title }

    private fun ResortFile.pieces(text: String) = ResortSearch(this).find(text).map { it.pieceIds }

    @Test
    fun ignoresCapitalsAndAccentsOnBothSides() {
        val resort = runsNamed("Médran 2", "Etiértses")
        for (typed in listOf("medran", "MÉDRAN", "Médran", "me\u0301dran")) {
            assertEquals(listOf("Médran 2"), resort.found(typed), typed)
        }
        assertEquals(listOf("Me\u0301dran"), runsNamed("Me\u0301dran").found("médran"))
    }

    @Test
    fun matchesLettersThatAreNotJustAccented() {
        val names = mapOf(
            "Bjørnen" to "bjornen", "Hafjell Æ" to "hafjell ae", "Sacré-Cœur" to "sacre coeur",
            "Weißhorn" to "weisshorn", "Białka" to "bialka",
        )
        for ((name, plain) in names) {
            assertEquals(listOf(name), runsNamed(name).found(plain))
            assertEquals(listOf(name), runsNamed(name).found(name.uppercase()))
            assertEquals(listOf(plain), runsNamed(plain).found(name))
        }
    }

    @Test
    fun anythingElseOnlySeparatesWords() {
        val resort = runsNamed("Châble - Verbier", "Esserts-Le Rouge", "L'Alpe (haut)")
        assertEquals(listOf("Châble - Verbier"), resort.found("  chable/verbier! "))
        assertEquals(listOf("Esserts-Le Rouge"), resort.found("esserts le"))
        assertEquals(listOf("L'Alpe (haut)"), resort.found("l’alpe haut"))
    }

    @Test
    fun needsEveryWordInAnyOrder() {
        val resort = runsNamed("Route des Ruinettes", "Route de Clambin")
        assertEquals(listOf("Route des Ruinettes"), resort.found("route ruin"))
        assertEquals(listOf("Route des Ruinettes"), resort.found("nettes route"))
        assertEquals(emptyList(), resort.found("route xyz"))
    }

    @Test
    fun findsNothingWithoutALetterOrDigit() {
        for (typed in listOf("", "   ", "-", "?! …")) assertEquals(emptyList(), runsNamed("Combe", "-").found(typed), typed)
    }

    @Test
    fun putsTheBestMatchesFirst() {
        assertEquals(
            listOf("Le Rouge", "Le Rouge Superieur", "Rouge Le", "Leo Rouget", "Esserts-Le Rouge", "Cercle Rouge"),
            runsNamed("Cercle Rouge", "Leo Rouget", "Esserts-Le Rouge", "Rouge Le", "Le Rouge Superieur", "Le Rouge")
                .found("le rouge"),
        )
    }

    @Test
    fun putsShorterNamesFirstThenAlphabeticalOrderIgnoringAccents() {
        assertEquals(
            listOf("Combe z", "Combe aa", "Combe éa", "Combe fa"),
            runsNamed("Combe fa", "Combe éa", "Combe aa", "Combe z").found("combe"),
        )
    }

    @Test
    fun keepsARunAndALiftWithTheSameNameApartWithTheLiftFirst() {
        val resort = resortOf(
            runs = listOf(run("run-a", at(0, 1), at(0, 0), name = "Same")),
            lifts = listOf(Lift("lift-a", "Same", listOf(at(0, 0), at(0, 1)))),
        )
        assertEquals(
            listOf(ListRow("result-lift-a", "Same", "Lift"), ListRow("result-run-a", "Same", "Run, Blue (easy)")),
            ResortSearch(resort).find("same").map { it.row },
        )
    }

    @Test
    fun joinsPiecesThatAreCloseToAnotherPieceInTheGroup() {
        // Points on this line are 80 metres apart, and only the middle piece joins the first two.
        fun north(steps: Int) = Point(7.0, 46.0 + steps * 0.00072)
        val resort = resortOf(
            listOf(
                run("a", north(0), north(1), name = "Long"),
                run("b", north(4), north(5), name = "Long"),
                run("far", north(20), north(21), name = "Long"),
                run("middle", north(2), north(3), name = "Long"),
                run("other", north(1), north(2), name = "long"),
            ),
        )
        assertEquals(listOf(listOf("a", "b", "middle"), listOf("far"), listOf("other")), resort.pieces("long"))
    }

    @Test
    fun joinsPiecesUpTo100MetresApart() {
        // At this latitude, 0.00129 degrees is just under 100 metres and 0.0013 just over.
        fun piecesWithGap(degrees: Double) = resortOf(
            listOf(
                run("a", Point(6.99, 46.0), Point(7.0, 46.0), name = "Same"),
                run("b", Point(7.0 + degrees, 46.0), Point(7.01, 46.0), name = "Same"),
            ),
        ).pieces("same")
        assertEquals(listOf(listOf("a", "b")), piecesWithGap(0.00129))
        assertEquals(listOf(listOf("a"), listOf("b")), piecesWithGap(0.0013))
    }

    @Test
    fun measuresTheGapToTheNearestPartOfALine() {
        val long = listOf(at(0, 0), at(0, 20))
        fun east(degrees: Double) = Point(at(0, 0).longitude + degrees, at(0, 10).latitude)
        // At this latitude, 0.00129 degrees is just under 100 metres and 0.0013 just over.
        assertTrue(areWithin(100.0, long, listOf(east(0.00129), east(0.01))))
        assertTrue(areWithin(100.0, listOf(east(0.00129), east(0.01)), long))
        assertTrue(!areWithin(100.0, long, listOf(east(0.0013), east(0.01))))
        assertTrue(areWithin(100.0, long, listOf(east(-0.01), east(0.01))), "They cross")
    }

    @Test
    fun givesEachDifficultyOnceEasiestFirst() {
        val difficulties = listOf(Difficulty.ADVANCED, Difficulty.EASY, Difficulty.ADVANCED)
        val resort = resortOf(difficulties.mapIndexed { index, difficulty ->
            run("run-$index", at(0, index + 1), at(0, index), name = "Mixed", difficulty = difficulty)
        })
        assertEquals("Mixed, Run, Blue (easy), Black (advanced)", ResortSearch(resort).find("mixed").single().row.label)
    }

    @Test
    fun findsNamesInOtherScripts() {
        val resort = runsNamed("白馬 ゲレンデ", "Эльбрус", "हिमालय", "스키장")
        assertEquals(listOf("白馬 ゲレンデ"), resort.found("ゲレンデ"))
        assertEquals(listOf("白馬 ゲレンデ"), resort.found("白馬"))
        assertEquals(listOf("Эльбрус"), resort.found("ЭЛЬ"))
        assertEquals(listOf("हिमालय"), resort.found("हिमालय"))
        assertEquals(listOf("스키장"), resort.found("스키"))
    }

    @Test
    fun givesTheEndToStartFromFirst() {
        val resort = resortOf(
            runs = listOf(run("run-a", at(0, 1), at(1, 1), at(1, 0), name = "Same")),
            lifts = listOf(Lift("lift-a", "Same", listOf(at(0, 0), at(0, 1)))),
        )
        val ends = ResortSearch(resort).findEnds("same")
        assertEquals(
            listOf(
                ListRow("result-lift-a-bottom", "Bottom of Same", "Lift"),
                ListRow("result-lift-a-top", "Top of Same", "Lift"),
                ListRow("result-run-a-top", "Top of Same", "Run, Blue (easy)"),
                ListRow("result-run-a-bottom", "Bottom of Same", "Run, Blue (easy)"),
            ),
            ends.map { it.row },
        )
        assertEquals(listOf(at(0, 0), at(0, 1), at(0, 1), at(1, 0)), ends.map { it.point })
    }

    /** The top and bottom of a run made of these lines. */
    private fun endsOf(vararg lines: List<Point>): List<Point?> {
        val pieces = lines.mapIndexed { index, line -> run("piece-$index", *line.toTypedArray(), name = "Run") }
        return ResortSearch(resortOf(pieces)).findEnds("run").map { it.point }
    }

    @Test
    fun aRunInOnePieceGoesFromItsFirstPointToItsLast() {
        assertEquals<List<Point?>>(listOf(at(0, 5), at(3, 0)), endsOf(listOf(at(0, 5), at(1, 2), at(3, 0))))
    }

    @Test
    fun joinedPiecesGoFromTheFirstToTheLastWhateverTheirOrderInTheFile() {
        val upper = listOf(at(0, 9), at(0, 6))
        val middle = listOf(at(0, 6), at(0, 3))
        val lower = listOf(at(0, 3), at(0, 0))
        for (order in listOf(arrayOf(upper, middle, lower), arrayOf(lower, upper, middle))) {
            assertEquals<List<Point?>>(listOf(at(0, 9), at(0, 0)), endsOf(*order))
        }
    }

    @Test
    fun separatePiecesUseTheLongestOne() {
        // They cross, so they are one result, but they share no point where a skier could change.
        val short = listOf(at(-1, 5), at(1, 5))
        val long = listOf(at(0, 6), at(0, 0))
        assertEquals<List<Point?>>(listOf(at(0, 6), at(0, 0)), endsOf(short, long))
    }

    @Test
    fun aBranchingRunUsesTheLongestWayDown() {
        val trunk = listOf(at(0, 9), at(0, 6), at(0, 3))
        val fromPartWay = listOf(at(0, 6), at(5, 0))
        val fromTheEnd = listOf(at(0, 3), at(0, 1))
        assertEquals<List<Point?>>(listOf(at(0, 9), at(5, 0)), endsOf(trunk, fromPartWay, fromTheEnd))
    }

    @Test
    fun piecesThatPartAndMeetAgainCountTheirShortestWay() {
        // The long way round would make the first way down longer, but nobody has to take it.
        val top = listOf(at(0, 9), at(0, 6))
        val direct = listOf(at(0, 6), at(0, 3))
        val longWayRound = listOf(at(0, 6), at(9, 6), at(9, 3), at(0, 3))
        val otherBranch = listOf(at(0, 6), at(-5, 1))
        assertEquals<List<Point?>>(listOf(at(0, 9), at(-5, 1)), endsOf(top, direct, longWayRound, otherBranch))
    }

    @Test
    fun aLoopUsesItsLongestPieceOrStartsAndEndsAtOnePoint() {
        val short = listOf(at(0, 0), at(0, 3))
        val long = listOf(at(0, 3), at(4, 3), at(0, 0))
        assertEquals<List<Point?>>(listOf(at(0, 3), at(0, 0)), endsOf(short, long))
        assertEquals<List<Point?>>(listOf(at(0, 0), at(0, 0)), endsOf(listOf(at(0, 0), at(3, 0), at(3, 3), at(0, 0))))
    }

    @Test
    fun aTieUsesTheFirstInFileOrder() {
        val left = listOf(at(0, 5), at(-3, 0))
        val right = listOf(at(0, 5), at(3, 0))
        assertEquals<List<Point?>>(listOf(at(0, 5), at(-3, 0)), endsOf(left, right))
        assertEquals<List<Point?>>(listOf(at(0, 5), at(3, 0)), endsOf(right, left))
    }

    @Test
    fun findsTheEndsOfVerbiersRunsAndLifts() {
        val search = ResortSearch(realResort)
        fun titles(text: String) = search.findEnds(text).map { it.row.title }
        assertEquals(
            listOf(
                "Top of Medran", "Bottom of Medran", "Bottom of Médran 2", "Top of Médran 2",
                "Bottom of Médran 4", "Top of Médran 4",
            ),
            titles("medran"),
        )
        assertEquals("result-lift-medran-2-bottom", search.findEnds("medran 2").first().row.id)
    }

    @Test
    fun findsNothingInAResortWithoutNames() {
        assertEquals(emptyList(), runsNamed(null, null).found("unnamed"))
        assertEquals(emptyList(), runsNamed(null, null).found("run"))
    }

    @Test
    fun searchesAThousandRunsAndLiftsInUnder50Milliseconds() {
        val resort = resortOf(
            runs = (1..800).map { run("run-$it", at(it, 1), at(it, 0), name = "Piste des Évêques $it") },
            lifts = (1..200).map { Lift("lift-$it", "Télésiège $it", listOf(at(it, 0), at(it, 1))) },
        )
        val search = ResortSearch(resort)
        repeat(20) { search.find("e") } // Leaves out the time the JVM takes to load the code.
        for (typed in listOf("e", "piste 1", "tele siege", "xyz")) {
            val time = measureTime { search.find(typed) }
            assertTrue(time < 50.milliseconds, "“$typed” took $time")
        }
        assertEquals(1000, search.find("e").size)
    }

    @Test
    fun findsVerbiersRunsAndLifts() {
        fun labels(text: String, country: String = "CH") =
            ResortSearch(realResort.copy(country = country)).find(text).map { it.row.label }

        val medran = listOf("Medran, Run, Red (intermediate)", "Médran 2, Lift", "Médran 4, Lift")
        assertEquals(medran, labels("medran"))
        assertEquals(medran, labels("MÉDRAN"))
        assertEquals(
            listOf("Rouge, Lift", "Le Rouge, Run, Blue (easy)", "Esserts-Le Rouge, Run, Blue (easy)"),
            labels("rouge"),
        )
        assertEquals(listOf("Route des Ruinettes, Run, Blue (easy)"), labels("route ruin"))
        assertEquals(listOf(listOf("run-combe-1", "run-combe-2", "run-combe-3")), realResort.pieces("combe"))
        assertEquals(listOf("Hattey, Run, Blue (easy), Red (intermediate)"), labels("hattey"))
        assertEquals(listOf("Hattey, Run, Green (easy), Blue (intermediate)"), labels("hattey", country = "US"))
    }

    @Test
    fun findsEveryNamedRunAndLiftInVerbierByItsFullName() {
        val search = ResortSearch(realResort)
        val named = realResort.runs.map { it.id to it.name } + realResort.lifts.map { it.id to it.name }
        for ((id, name) in named) {
            if (name != null) assertTrue(search.find(name).any { id in it.pieceIds }, "$name ($id)")
        }
    }
}
