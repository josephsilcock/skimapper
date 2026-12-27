package skimapper.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import skimapper.core.Clearing
import skimapper.core.ElementId
import skimapper.core.KeyEntry
import skimapper.core.KeyLine
import skimapper.core.LimitChoice
import skimapper.core.ListRow
import skimapper.core.LocationState
import skimapper.core.MapCamera
import skimapper.core.MapState
import skimapper.core.ResortScreen
import skimapper.core.RouteButton
import skimapper.core.RoutePlan
import skimapper.core.SearchState
import skimapper.core.Wording
import skimapper.core.diagnosticRows
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ResortScreenView(
    screen: ResortScreen,
    search: SearchState?,
    onSearch: (SearchState) -> Unit,
    location: LocationState?,
    onLocation: ((LocationState) -> LocationState) -> Unit,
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
            is ResortScreen.Ready ->
                ResortWithSearch(screen, search ?: screen.search, onSearch, location ?: screen.location, onLocation)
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
private fun ResortWithSearch(
    resort: ResortScreen.Ready,
    search: SearchState,
    onSearch: (SearchState) -> Unit,
    location: LocationState,
    onLocation: ((LocationState) -> LocationState) -> Unit,
) {
    val list = rememberLazyListState()
    val chosen = remember { Destination() }
    val onShowLocation = followLocation(location, onLocation)
    var wasJustChosen by remember { mutableStateOf(false) }
    LaunchedEffect(search.choice) {
        if (wasJustChosen) {
            list.scrollToItem(0)
            // "Your location" can fill a small screen, and TalkBack can only be moved to something that is on it.
            if (search.selected == null) list.showRoute()
            chosen.focus.requestFocus() // Moves TalkBack there.
            delay(500.milliseconds) // Until it has started to read that.
            wasJustChosen = false
        }
    }
    // Moving TalkBack would cut this short, but it waits for what is being read.
    if (!wasJustChosen) LocationAnnouncement(location, onLocation)
    ClearingAnnouncement(search.clearing, list, chosen)

    ResortView(resort, search, onSearch, location, onLocation, onShowLocation, list, chosen)
    if (search.isOpen) {
        SearchView(
            search,
            onSearch,
            onChoose = {
                wasJustChosen = true
                val changed = search.chosen(it, location)
                onSearch(changed)
                if (changed.choice?.isMyLocation == true) onShowLocation()
            },
        )
    }
}

@Composable
private fun ResortView(
    resort: ResortScreen.Ready,
    search: SearchState,
    onSearch: (SearchState) -> Unit,
    location: LocationState,
    onLocation: ((LocationState) -> LocationState) -> Unit,
    onShowLocation: () -> Unit,
    list: LazyListState,
    chosen: Destination,
) {
    var mapState by remember(resort) { mutableStateOf(MapState.LOADING) }
    var drawn by remember(resort) { mutableStateOf(emptySet<String>()) }
    var isRouteBehindButton by remember(resort) { mutableStateOf(false) }
    var camera by remember(resort) { mutableStateOf<MapCamera?>(null) }
    val scope = rememberCoroutineScope()
    val result = remember { RouteResult() }
    RouteAnnouncement(search.route, result)

    // Leaves out the keyboard, which would make the map shorter while search is open.
    Column(Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
        OutlinedButton(
            { onSearch(search.opened()) },
            Modifier
                .takesFocus(chosen, search, ElementId.SEARCH)
                .fillMaxWidth()
                .padding(16.dp, 4.dp)
                .heightIn(min = 48.dp)
                .testTag(ElementId.SEARCH),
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
                    search.overlay,
                    location,
                    onLocation,
                    onState = { mapState = it },
                    onDrawn = { layers, isBehind ->
                        drawn = layers
                        isRouteBehindButton = isBehind
                    },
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
        Credit(resort.credit)
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag(ElementId.LIST), list) {
            // These items stay when there is nothing in them. If the route's item moved, Compose would make it again,
            // and TalkBack would announce the route again. The list passes over an item with no height, and what
            // appeared in it later would be out of view above the top.
            item {
                Box(Modifier.heightIn(min = 1.dp)) {
                    search.selected?.let { SelectedSection(it, search, onSearch, chosen) }
                }
            }
            item {
                Box(Modifier.heightIn(min = 1.dp)) {
                    if (location.rows.isNotEmpty()) LocationSection(location)
                }
            }
            // One item, because TalkBack can only be moved to something in an item that is on the screen.
            item { RouteChoices(search, onSearch, location, chosen, result) }
            rows(search.route.steps)
            heading(Wording.KEY_HEADING)
            item { Key(search.key) }
            heading(Wording.LIFTS_HEADING)
            rows(resort.lifts)
            heading(Wording.RUNS_HEADING)
            rows(resort.runs)
            if (BuildConfig.DEBUG) {
                heading(Wording.DIAGNOSTICS_HEADING)
                rows(
                    diagnosticRows(
                        resort.loadedFrom, mapState, drawn, isRouteBehindButton, camera, MapNetwork.requests,
                    ),
                )
            }
        }
    }
}

/** Stops growing at [LARGEST_CREDIT_SCALE]. It is always on the screen, so it would leave no room for the list. */
@Composable
private fun Credit(text: String) {
    val density = LocalDensity.current
    val limited = if (density.fontScale > LARGEST_CREDIT_SCALE) {
        Density(density.density, LARGEST_CREDIT_SCALE)
    } else {
        density
    }
    CompositionLocalProvider(LocalDensity provides limited) {
        Text(
            text,
            Modifier.testTag(ElementId.CREDIT).padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

private const val LARGEST_CREDIT_SCALE = 1.3f

/** Where TalkBack should go. */
private class Destination {
    val focus = FocusRequester()
    val position = BringIntoViewRequester()
}

/** Says what was cleared to someone using a screen reader, and shows [control] and moves TalkBack to it. */
@Composable
private fun ClearingAnnouncement(clearing: Clearing?, list: LazyListState, control: Destination) {
    val view = LocalView.current
    // Android can restart the screen after something was cleared, such as for a new text size, which starts this again.
    var last by remember { mutableStateOf(clearing) }
    LaunchedEffect(clearing) {
        if (clearing === last) return@LaunchedEffect
        last = clearing
        if (clearing == null) return@LaunchedEffect
        @Suppress("DEPRECATION") // A live region would stay silent when the same thing is cleared again.
        view.announceForAccessibility(clearing.announcement)
        withFrameNanos {} // Until the list has been laid out without what was cleared.
        if (clearing.elementId == ElementId.ROUTE_START) {
            list.showRoute() // The list may no longer have it, because it is shorter without its ends.
            // Its top first, in case it is taller than the list.
            control.position.bringIntoView(Rect(0f, 0f, 1f, 1f))
            control.position.bringIntoView()
        }
        control.focus.requestFocus()
    }
}

/** What TalkBack still has to say about the route. The list forgets what its items remember when they scroll away. */
private class RouteResult {
    /**
     * TalkBack misses a result that arrives while the menu is closing, so it gets it once it is back on the button. It
     * also stays silent if updating the route gives the same words again, unless they have been away for a moment.
     */
    var isHeld by mutableStateOf(false)

    /** The app is waiting for the user's location, or finding the route now that it has it. */
    var isAwaited = false
    var statusPlace: LayoutCoordinates? = null
}

/** Says the route's result if the status is out of view, because TalkBack ignores a live region there. */
@Composable
private fun RouteAnnouncement(route: RoutePlan, result: RouteResult) {
    val isMenuClosed = LocalWindowInfo.current.isWindowFocused
    val view = LocalView.current
    LaunchedEffect(result.isHeld, isMenuClosed, route) {
        if (route.isWaitingForLocation) result.isAwaited = true
        if (!route.canUpdate) result.isAwaited = false // The route was cleared, or has another start.
        val isNews = result.isHeld || (result.isAwaited && !route.isWaitingForLocation)
        if (!isNews || !isMenuClosed || route.request != null) return@LaunchedEffect
        delay(500.milliseconds)
        result.isHeld = false
        result.isAwaited = route.isWaitingForLocation
        val isInView = result.statusPlace?.let { it.isAttached && !it.boundsInWindow().isEmpty } ?: false
        @Suppress("DEPRECATION")
        if (!isInView) route.status?.let(view::announceForAccessibility)
    }
}

/** Lets [chosen] move TalkBack to the element with this [id], if it is where the last choice or clearing leads. */
private fun Modifier.takesFocus(chosen: Destination, search: SearchState, id: String): Modifier =
    if ((search.clearing?.elementId ?: search.choice?.elementId) == id) {
        bringIntoViewRequester(chosen.position).focusRequester(chosen.focus).focusable()
    } else {
        this
    }

private const val ROUTE_ITEM = 2

/** Scrolls to the item with the route's ends, unless some of it is in view. */
private suspend fun LazyListState.showRoute() {
    if (layoutInfo.visibleItemsInfo.none { it.index == ROUTE_ITEM }) scrollToItem(ROUTE_ITEM)
}

@Composable
private fun SelectedSection(
    selected: ListRow,
    search: SearchState,
    onSearch: (SearchState) -> Unit,
    chosen: Destination,
) {
    Column {
        Heading(Wording.SELECTED_HEADING)
        ListRowView(selected, Modifier.takesFocus(chosen, search, selected.id))
        TextButton(
            { onSearch(search.cleared()) },
            Modifier.padding(start = 4.dp).testTag(ElementId.CLEAR),
        ) { Text(Wording.CLEAR) }
    }
}

@Composable
private fun RouteChoices(
    search: SearchState,
    onSearch: (SearchState) -> Unit,
    location: LocationState,
    chosen: Destination,
    result: RouteResult,
) {
    val route = search.route

    Column {
        Heading(Wording.ROUTE_HEADING)
        RouteButtonView(route.startButton, Modifier.takesFocus(chosen, search, route.startButton.id)) {
            onSearch(search.openedForStart())
        }
        RouteButtonView(route.endButton, Modifier.takesFocus(chosen, search, route.endButton.id)) {
            onSearch(search.openedForEnd())
        }
        LimitPicker(route) {
            result.isHeld = true
            onSearch(search.limited(it, location))
        }
        route.status?.let {
            Text(
                it,
                Modifier
                    .takesFocus(chosen, search, ElementId.ROUTE_STATUS)
                    .onGloballyPositioned { place -> result.statusPlace = place }
                    .clearAndSetSemantics {
                        testTag = ElementId.ROUTE_STATUS
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = if (result.isHeld) "" else it
                    }
                    .padding(16.dp, 8.dp),
            )
        }
        for (note in route.notes) ListRowView(note)
        if (route.canUpdate) {
            TextButton(
                {
                    result.isHeld = true
                    onSearch(search.routeUpdated(location))
                },
                Modifier.padding(start = 4.dp).testTag(ElementId.UPDATE_ROUTE),
            ) { Text(Wording.UPDATE_ROUTE) }
        }
        if (route.canClear) {
            TextButton(
                { onSearch(search.routeCleared()) },
                Modifier.padding(start = 4.dp).testTag(ElementId.CLEAR_ROUTE),
            ) { Text(Wording.CLEAR_ROUTE) }
        }
    }
}

@Composable
private fun LimitPicker(route: RoutePlan, onChoose: (LimitChoice) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        RouteButtonView(route.limitButton, Modifier) { isOpen = true }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            // The menu is a window of its own, so it doesn't get this from the screen.
            Modifier.semantics { testTagsAsResourceId = true },
            offset = DpOffset(16.dp, 0.dp),
        ) {
            for (choice in route.limitChoices) {
                DropdownMenuItem(
                    text = { Text(choice.words) },
                    onClick = {
                        isOpen = false
                        if (!choice.isCurrent) onChoose(choice)
                    },
                    Modifier.testTag(choice.id).semantics {
                        role = Role.RadioButton
                        selected = choice.isCurrent
                    },
                    leadingIcon = { RadioButton(choice.isCurrent, onClick = null) },
                )
            }
        }
    }
}

@Composable
private fun RouteButtonView(button: RouteButton, modifier: Modifier, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier
            .fillMaxWidth()
            .padding(16.dp, 4.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            // One label, so that TalkBack reads the whole button together.
            .clearAndSetSemantics {
                testTag = button.id
                contentDescription = button.label
            }
            .heightIn(min = 48.dp)
            .padding(16.dp, 8.dp),
    ) {
        Text(button.heading, style = MaterialTheme.typography.bodySmall)
        Text(button.title)
        button.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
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
