package skimapper.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import skimapper.core.ElementId
import skimapper.core.KeyEntry
import skimapper.core.KeyLine
import skimapper.core.ListRow
import skimapper.core.MapCamera
import skimapper.core.MapState
import skimapper.core.ResortScreen
import skimapper.core.SearchState
import skimapper.core.Wording
import skimapper.core.diagnosticRows

@Composable
fun ResortScreenView(
    screen: ResortScreen,
    search: SearchState?,
    onSearch: (SearchState) -> Unit,
    onTryAgain: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .semantics { testTagsAsResourceId = true },
    ) {
        when (screen) {
            ResortScreen.Loading -> CentredMessage(Wording.LOADING, ElementId.LOADING)
            is ResortScreen.Message -> CentredMessage(screen.text, ElementId.MESSAGE) {
                if (screen.canRetry) {
                    Button(onTryAgain, Modifier.testTag(ElementId.TRY_AGAIN)) { Text(Wording.TRY_AGAIN) }
                }
            }
            is ResortScreen.Ready -> ResortWithSearch(screen, search ?: screen.search, onSearch)
        }
    }
}

@Composable
private fun CentredMessage(text: String, id: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            Modifier.testTag(id).semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center,
        )
        action()
    }
}

/** Search covers the map and list instead of replacing them, so that they are as they were when it closes. */
@Composable
private fun ResortWithSearch(resort: ResortScreen.Ready, search: SearchState, onSearch: (SearchState) -> Unit) {
    val list = rememberLazyListState()
    val selectedRow = remember { FocusRequester() }
    var wasJustChosen by remember { mutableStateOf(false) }
    LaunchedEffect(search.focus) {
        if (wasJustChosen) {
            wasJustChosen = false
            list.scrollToItem(0)
            selectedRow.requestFocus() // Moves TalkBack there.
        }
    }

    ResortView(resort, search, onSearch, list, selectedRow)
    if (search.isOpen) {
        SearchView(
            search,
            onSearch,
            onChoose = {
                wasJustChosen = true
                onSearch(search.chosen(it))
            },
        )
    }
}

@Composable
private fun ResortView(
    resort: ResortScreen.Ready,
    search: SearchState,
    onSearch: (SearchState) -> Unit,
    list: LazyListState,
    selectedRow: FocusRequester,
) {
    var mapState by remember(resort) { mutableStateOf(MapState.LOADING) }
    var drawn by remember(resort) { mutableStateOf(emptySet<String>()) }
    var camera by remember(resort) { mutableStateOf<MapCamera?>(null) }

    // Leaves out the keyboard, which would make the map shorter while search is open.
    Column(Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
        OutlinedButton(
            { onSearch(search.opened()) },
            Modifier.fillMaxWidth().padding(16.dp, 4.dp).heightIn(min = 48.dp).testTag(ElementId.SEARCH),
        ) {
            Text(Wording.SEARCH, Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.35f)) {
            if (mapState == MapState.FAILED) {
                CentredMessage(Wording.MAP_FAILED, ElementId.MAP_FAILED)
            } else {
                ResortMap(
                    resort,
                    search.focus,
                    onState = { mapState = it },
                    onDrawn = { drawn = it },
                    onCamera = { camera = it },
                    Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            resort.credit,
            Modifier.testTag(ElementId.CREDIT).padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
        )
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag(ElementId.LIST), list) {
            search.selected?.let { selected ->
                heading(Wording.SELECTED_HEADING)
                item { ListRowView(selected, Modifier.focusRequester(selectedRow).focusable()) }
                item {
                    TextButton(
                        { onSearch(search.cleared()) },
                        Modifier.padding(start = 4.dp).testTag(ElementId.CLEAR),
                    ) { Text(Wording.CLEAR) }
                }
            }
            heading(Wording.KEY_HEADING)
            item { Key(resort.key) }
            heading(Wording.ROUTE_HEADING)
            if (resort.steps.isEmpty()) {
                item { Text(Wording.NO_ROUTE, Modifier.testTag(ElementId.NO_ROUTE).padding(16.dp, 8.dp)) }
            }
            rows(resort.steps)
            heading(Wording.LIFTS_HEADING)
            rows(resort.lifts)
            heading(Wording.RUNS_HEADING)
            rows(resort.runs)
            if (BuildConfig.DEBUG) {
                heading(Wording.DIAGNOSTICS_HEADING)
                rows(diagnosticRows(resort.loadedFrom, mapState, drawn, camera, MapNetwork.requests))
            }
        }
    }
}

@Composable
private fun Key(entries: List<KeyEntry>) {
    FlowRow(
        Modifier.padding(16.dp, 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (entry in entries) {
            Row(
                Modifier.clearAndSetSemantics {
                    testTag = entry.id
                    contentDescription = entry.words
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sample(entry.line)
                Text(entry.words, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Sample(line: KeyLine) {
    Canvas(Modifier.size(32.dp, 16.dp).background(rgb(KeyLine.BACKGROUND))) {
        val middle = size.height / 2
        drawLine(
            rgb(line.colour),
            start = Offset(0f, middle),
            end = Offset(size.width, middle),
            strokeWidth = line.width.dp.toPx(),
            pathEffect = line.dashes.takeIf { it.isNotEmpty() }
                ?.let { dashes -> PathEffect.dashPathEffect(dashes.map { it.dp.toPx() }.toFloatArray()) },
        )
    }
}

private fun rgb(colour: Int) = Color(0xff000000.toInt() or colour)

private fun LazyListScope.heading(text: String) = item {
    Text(
        text,
        Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

private fun LazyListScope.rows(rows: List<ListRow>) = items(rows, key = { it.id }) { ListRowView(it) }

@Composable
internal fun ListRowView(row: ListRow, modifier: Modifier = Modifier) {
    // One label, so that TalkBack reads the name, kind and difficulty together.
    Column(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                testTag = row.id
                contentDescription = row.label
            }
            .padding(16.dp, 8.dp),
    ) {
        Text(row.title)
        row.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
