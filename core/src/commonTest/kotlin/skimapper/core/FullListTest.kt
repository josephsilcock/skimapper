package skimapper.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The list of every run and lift that search shows before a name is typed. */
class FullListTest {
    private val start = searchState(realResort)

    private fun List<ListSection>.item(id: String): ListedItem = flatMap { it.items }.single { it.row.id == id }

    private fun SearchState.chooseRow(id: String) = opened().run { chosen(everything.item(id).result, unknownLocation) }

    @Test
    fun hasEveryLiftThenEveryRunInFileOrder() {
        val list = start.opened().everything
        assertEquals(listOf("Lifts" to 10, "Runs" to 50), list.map { it.heading to it.items.size })
        assertEquals(realResort.lifts.map { it.id } + realResort.runs.map { it.id }, list.flatMap { it.items }.map { it.row.id })
        assertEquals("Médran 2, Lift", list.item("lift-medran-2").row.label)
        assertEquals("Unnamed lift", list.item("lift-unnamed-3").row.label)
        assertEquals("Combe, Run, Red (intermediate)", list.item("run-combe-1").row.label)
        assertEquals("Unnamed run, Blue (easy)", list.last().items.last().row.label)
    }

    @Test
    fun leavesOutAHeadingWithNothingUnderIt() {
        val run = run("run", at(0, 1), at(0, 0))
        val lift = lift("lift", at(0, 0), at(0, 1))
        fun headings(runs: List<Run>, lifts: List<Lift>) =
            searchState(resort(at(0, 0), at(0, 1), runs, lifts)).opened().everything.map { it.heading }
        assertEquals(listOf("Runs"), headings(listOf(run), emptyList()))
        assertEquals(listOf("Lifts"), headings(emptyList(), listOf(lift)))
    }

    @Test
    fun showsOnlyForARunOrLiftWithNoLetterOrDigitTyped() {
        assertEquals(emptyList(), start.everything)
        val list = start.opened().everything
        assertSame(list, start.opened().typed(" - ").everything)
        for (typed in listOf("c", "7", "xyz")) assertEquals(emptyList(), start.opened().typed(typed).everything)
        for (choosingEnd in listOf(start.openedForStart(), start.openedForEnd())) {
            assertEquals(emptyList(), choosingEnd.everything)
            assertEquals(emptyList(), choosingEnd.typed(" - ").everything)
        }
    }

    @Test
    fun isTheSameObjectAfterTypingAndCancelling() {
        val list = start.opened().everything
        val typed = start.opened().typed("combe")
        assertSame(list, typed.typed("").everything)
        assertSame(list, typed.cancelled().opened().everything)
        assertSame(list, start.chooseRow("run-combe-2").opened().everything)
    }

    @Test
    fun everyRowSelectsItsOwnPiece() {
        val manyRuns = (1..800).map { run("run-$it", at(it, 1), at(it, 0), name = "Piste $it".takeIf { _ -> it % 3 != 0 }) }
        val manyLifts = (1..200).map { Lift("lift-$it", "Télésiège ${it / 4}".takeIf { _ -> it % 5 != 0 }, listOf(at(it, 0), at(it, 1))) }
        for (resort in listOf(realResort, resort(at(0, 0), at(0, 1), manyRuns, manyLifts))) {
            val search = searchState(resort).opened()
            val items = search.everything.flatMap { it.items }
            assertEquals(resort.runs.size + resort.lifts.size, items.size)
            for (item in items) {
                assertTrue(item.row.id in item.result.pieceIds, item.row.id)
                assertNotNull(search.chosen(item.result, unknownLocation).selected)
            }
        }
    }

    @Test
    fun aNamedPieceSelectsItsWholeSearchResult() {
        for (id in listOf("run-combe-1", "run-combe-2", "run-combe-3")) {
            val item = start.opened().everything.item(id)
            assertSame(start.opened().typed("combe").results.single().pieceIds, item.result.pieceIds)
        }
        val byRow = start.chooseRow("run-hattey-2")
        val bySearch = start.chooseItem("Hattey")
        assertEquals("Hattey, Run, Blue (easy)", start.opened().everything.item("run-hattey-2").row.label)
        assertEquals("Hattey, Run, Blue (easy), Red (intermediate)", byRow.selected?.label)
        assertEquals(bySearch.selected, byRow.selected)
        assertEquals(bySearch.focus.area, byRow.focus.area)
        assertEquals(bySearch.overlay.geoJson, byRow.overlay.geoJson)
        assertEquals("selected", byRow.destination)
    }

    @Test
    fun aPieceOfTheSameNameFarAwaySelectsItsOwnResult() {
        val pieces = listOf(
            run("here-1", at(0, 5), at(0, 4), name = "Blue"),
            run("far", at(90, 5), at(90, 4), name = "Blue"),
            run("here-2", at(0, 4), at(0, 3), name = "Blue"),
        )
        val list = searchState(resort(at(0, 0), at(0, 1), pieces)).opened().everything
        assertEquals(listOf("here-1", "here-2"), list.item("here-1").result.pieceIds)
        assertEquals(listOf("far"), list.item("far").result.pieceIds)
        assertSame(list.item("here-1").result, list.item("here-2").result)
    }

    @Test
    fun aRunWithNoNameSelectsOnlyItself() {
        val chosen = start.chooseRow("run-unnamed-15")
        assertEquals("Unnamed run, Green (novice)", chosen.selected?.label)
        val line = realResort.runs.single { it.id == "run-unnamed-15" }.line
        assertEquals(MapArea.around(line), chosen.focus.area)
        assertEquals(SheetHeight.MIDDLE, chosen.sheet.height)
        assertEquals("Unnamed lift", start.chooseRow("lift-unnamed-1").selected?.label)
    }
}
