package skimapper.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.launch
import skimapper.core.ElementId
import skimapper.core.KeyEntry
import skimapper.core.KeyLine
import skimapper.core.ListRow
import skimapper.core.LocationState
import skimapper.core.MapCamera
import skimapper.core.MapState
import skimapper.core.ResortScreen
import skimapper.core.Wording
import skimapper.core.diagnosticRows

@Composable
fun ResortScreenView(
    screen: ResortScreen,
    location: LocationState?,
    onLocation: ((LocationState) -> LocationState) -> Unit,
    onTryAgain: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .semantics { testTagsAsResourceId = true },
    ) {
        when (screen) {
            ResortScreen.Loading -> CentredMessage(Wording.LOADING, ElementId.LOADING)
            is ResortScreen.Message -> CentredMessage(screen.text, ElementId.MESSAGE) {
                if (screen.canRetry) {
                    Button(onTryAgain, Modifier.testTag(ElementId.TRY_AGAIN)) { Text(Wording.TRY_AGAIN) }
                }
            }
            is ResortScreen.Ready -> ResortView(screen, location ?: screen.location, onLocation)
        }
    }
}

@Composable
private fun CentredMessage(text: String, id: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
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

@Composable
private fun ResortView(
    resort: ResortScreen.Ready,
    location: LocationState,
    onLocation: ((LocationState) -> LocationState) -> Unit,
) {
    var mapState by remember(resort) { mutableStateOf(MapState.LOADING) }
    var drawn by remember(resort) { mutableStateOf(emptySet<String>()) }
    var camera by remember(resort) { mutableStateOf<MapCamera?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val onShowLocation = followLocation(location, onLocation)
    LocationAnnouncement(location, onLocation)

    Column {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.4f)) {
            if (mapState == MapState.FAILED) {
                CentredMessage(Wording.MAP_FAILED, ElementId.MAP_FAILED)
            } else {
                ResortMap(
                    resort,
                    location,
                    onLocation,
                    onState = { mapState = it },
                    onDrawn = { drawn = it },
                    onCamera = { camera = it },
                    Modifier.fillMaxSize(),
                )
                LocationButton(
                    onClick = {
                        scope.launch { list.scrollToItem(0) }
                        onShowLocation()
                    },
                    Modifier.align(Alignment.BottomEnd).padding(12.dp),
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
            if (location.rows.isNotEmpty()) item { LocationSection(location) }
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

private fun LazyListScope.heading(text: String) = item { Heading(text) }

@Composable
internal fun Heading(text: String) {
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
