package skimapper.android

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import skimapper.core.Clearing
import skimapper.core.Edges
import skimapper.core.ElementId
import skimapper.core.KeyEntry
import skimapper.core.KeyLine
import skimapper.core.KeyMove
import skimapper.core.LimitChoice
import skimapper.core.ListMove
import skimapper.core.ListRow
import skimapper.core.LocationState
import skimapper.core.MapCamera
import skimapper.core.MapState
import skimapper.core.ResortScreen
import skimapper.core.RouteButton
import skimapper.core.RoutePlan
import skimapper.core.ScreenLayout
import skimapper.core.ScreenMiddle
import skimapper.core.ScreenShape
import skimapper.core.ScreenSize
import skimapper.core.SearchState
import skimapper.core.Wording
import skimapper.core.diagnosticRows
import skimapper.core.diagnosticRowsForList

@Composable
fun ResortScreenView(
    screen: ResortScreen,
    search: SearchState?,
    onSearch: (SearchState) -> Unit,
    location: LocationState?,
    onLocation: ((LocationState) -> LocationState) -> Unit,
    onTryAgain: () -> Unit,
    list: LazyListState,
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
                ResortWithSearch(screen, search ?: screen.search, onSearch, location ?: screen.location, onLocation, list)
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
    list: LazyListState,
) {
    val chosen = remember { Destination() }
    val onShowLocation = followLocation(location, onLocation)
    var wasJustChosen by remember { mutableStateOf(false) }
    val result = remember { RouteResult() }
    LaunchedEffect(search.choice) {
        if (wasJustChosen) {
            // While a route is being found, the list waits for the answer.
            if (search.choice?.elementId != ElementId.SHEET_HEADING) list.scrollToItem(0)
            // "Your location" can fill a small screen, and TalkBack can only be moved to something that is on it.
            when (search.destination) {
                ElementId.ROUTE_START, ElementId.ROUTE_END -> list.showRoute()
                ElementId.ROUTE_STATUS -> list.showMessage()
            }
            chosen.focus.requestFocus() // Moves TalkBack there.
            delay(500.milliseconds) // Until it has started to read that.
            wasJustChosen = false
        }
    }
    // Moving TalkBack would cut this short, but it waits for what is being read.
    if (!wasJustChosen) LocationAnnouncement(location, onLocation)
    ClearingAnnouncement(search.clearing, list, chosen)
    FollowRoute(search.listMove, list, chosen, result)
    FollowKey(search.keyMove, list, chosen, result)
    BackHandler(search.sheet.isKeyOpen) { onSearch(search.keyClosed()) }

    ResortView(resort, search, onSearch, location, onLocation, onShowLocation, list, chosen, result)
    if (search.isOpen) {
        SearchView(
            search,
            resort.credit,
            onSearch,
            onChoose = {
                wasJustChosen = true
                val changed = search.chosen(it, location)
                if (changed.route.request != null) result.isHeld = true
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
    result: RouteResult,
) {
    var mapState by remember(resort) { mutableStateOf(MapState.LOADING) }
    var drawn by remember(resort) { mutableStateOf(emptySet<String>()) }
    var isRouteCovered by remember(resort) { mutableStateOf(false) }
    var camera by remember(resort) { mutableStateOf<MapCamera?>(null) }
    var screenMiddle by remember(resort) { mutableStateOf<ScreenMiddle?>(null) }
    var searchHeight by remember { mutableStateOf<Double?>(null) }
    var creditHeight by remember { mutableStateOf<Double?>(null) }
    var lowContent by remember { mutableStateOf<Double?>(null) }
    var keyContent by remember { mutableStateOf<Double?>(null) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Leaves out the keyboard, which would move everything while search is open.
    val system = WindowInsets.systemBars.union(WindowInsets.displayCutout).edges()
    RouteAnnouncement(search.route, result)

    val diagnostics = if (BuildConfig.DEBUG) {
        diagnosticRows(resort.loadedFrom, mapState, drawn, isRouteCovered, camera, screenMiddle, MapNetwork.requests)
    } else {
        emptyList()
    }
    val onUpdateRoute = {
        result.isHeld = true
        onSearch(search.routeUpdated(location))
    }

    val window = LocalWindowInfo.current.containerSize
    val size = ScreenSize(window.width / density.density.toDouble(), window.height / density.density.toDouble())
    Box(Modifier.fillMaxSize()) {
        val hasPanel = size.hasPanel
        val layout = ScreenLayout(ScreenShape(size, system, searchHeight ?: 0.0, creditHeight ?: 0.0), lowContent ?: 0.0)
        val motion = rememberSheetMotion(layout, search.sheet, keyContent)
        val settledHeight by rememberUpdatedState(layout.sheetHeight(search.sheet.height))
        val listPadding = remember(motion, system.bottom) {
            ListPadding(system.bottom.dp) { if (motion.isDragged) 0.0 else motion.current - settledHeight }
        }
        val sheetHeight = { if (hasPanel) 0f else motion.current }

        val searchButton = @Composable {
            SearchButton(
                onClick = { onSearch(search.opened()) },
                Modifier
                    .onSizeChanged { searchHeight = it.height / density.density.toDouble() }
                    .padding(16.dp, 4.dp),
                Modifier.takesFocus(chosen, search, ElementId.SEARCH),
            )
        }
        val rows = @Composable {
            ResortList(search, onSearch, location, onUpdateRoute, list, chosen, result, listPadding)
        }
        val headingModifier = Modifier.takesFocus(chosen, search, ElementId.SHEET_HEADING)
        val key = @Composable {
            KeyView(
                search.sheet.heading,
                headingModifier,
                onClose = { onSearch(search.keyClosed()) },
                onContent = { keyContent = it },
                system.bottom.dp,
                entries = { Key(search.key) },
                diagnostics = {
                    if (diagnostics.isNotEmpty()) {
                        Heading(Wording.DIAGNOSTICS_HEADING)
                        for (row in diagnosticRowsForList(diagnostics)) ListRowView(row)
                    }
                },
            )
        }

        val covered = layout.covered(search.sheet.height)
        if (mapState == MapState.FAILED) {
            val coveredNow = keyContent?.takeIf { search.sheet.isKeyOpen }?.let(layout::coveredWithKey) ?: covered
            Box(Modifier.padding(coveredNow).consumeWindowInsets(WindowInsets.safeDrawing)) {
                CentredMessage(Wording.MAP_FAILED, ElementId.MAP_FAILED)
            }
        } else {
            Box(Modifier.readInOrder(ReadingOrder.MAP)) {
                ResortMap(
                    resort,
                    search.focus,
                    search.overlay,
                    location,
                    onLocation,
                    // The map aims at what these leave uncovered. Null until they are measured. The map is added before
                    // that, because Android sometimes gives a map added a frame later nowhere to draw.
                    layout.takeIf {
                        searchHeight != null && creditHeight != null && (hasPanel || lowContent != null)
                    },
                    search.sheet.height,
                    onState = { mapState = it },
                    onDrawn = { layers, isCovered, middle ->
                        drawn = layers
                        isRouteCovered = isCovered
                        screenMiddle = middle
                    },
                    onCamera = { camera = it },
                    Modifier.fillMaxSize(),
                )
            }
        }
        Diagnostics(diagnostics, Modifier.padding(start = covered.left.dp, top = covered.top.dp))

        // Lets the status bar be read over the map.
        Box(Modifier.fillMaxWidth().height(system.top.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)))
        if (!hasPanel) Box(Modifier.padding(top = system.top.dp)) { searchButton() }

        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(start = if (hasPanel) size.panelWidth.dp else 0.dp)
                .offset { IntOffset(0, -sheetHeight().dp.roundToPx()) },
        ) {
            if (mapState != MapState.FAILED && layout.hasLocationButton(search.sheet)) {
                LocationButton(
                    onClick = {
                        onSearch(search.locationShown())
                        scope.launch { list.scrollToItem(0) }
                        onShowLocation()
                    },
                    Modifier
                        .align(Alignment.End)
                        .padding(end = system.right.dp)
                        .padding(12.dp)
                        .readInOrder(ReadingOrder.LOCATION_BUTTON),
                )
            }
            CreditBar(
                resort.credit,
                search.keyButtonLabel,
                onKey = { onSearch(search.keyTapped()) },
                Modifier.onSizeChanged { creditHeight = it.height / density.density.toDouble() },
                Modifier.takesFocus(chosen, search, ElementId.KEY_BUTTON),
                PaddingValues(
                    start = if (hasPanel) 0.dp else system.left.dp,
                    end = system.right.dp,
                    bottom = if (hasPanel) system.bottom.dp else 0.dp,
                ),
            )
        }
        if (hasPanel) {
            SidePanel(search.sheet, layout, headingModifier, searchButton, rows, key)
        } else {
            SheetView(
                search.sheet,
                layout,
                motion,
                onHeight = { onSearch(search.withSheet(it)) },
                onLowContent = { lowContent = it },
                headingModifier,
                low = {
                    val hasLargeText = density.fontScale > LARGEST_MAP_TEXT_SCALE
                    Column {
                        for (row in search.route.atLow(hasLargeText)) RouteRowView(row, onUpdateRoute)
                    }
                },
                rows,
                key,
                Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * What the system covers below the list, and [excess], which is how much taller the sheet is than it will be once it stops
 * sliding. Without that, the list would stop at its end for the taller sheet, and be in the wrong place in the shorter one.
 */
private class ListPadding(private val system: Dp, private val excess: () -> Double) : PaddingValues {
    override fun calculateBottomPadding(): Dp = system + excess().coerceAtLeast(0.0).dp
    override fun calculateTopPadding(): Dp = 0.dp
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp
}

@Composable
private fun ResortList(
    search: SearchState,
    onSearch: (SearchState) -> Unit,
    location: LocationState,
    onUpdateRoute: () -> Unit,
    list: LazyListState,
    chosen: Destination,
    result: RouteResult,
    padding: PaddingValues,
) {
    LazyColumn(Modifier.fillMaxSize().testTag(ElementId.LIST).readInOrder(ReadingOrder.LIST), list, padding) {
        // These items stay when there is nothing in them. The list passes over an item with no height, and what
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
        item {
            Column(Modifier.heightIn(min = 1.dp)) {
                for (row in search.route.aboveSteps) {
                    if (row.id == ElementId.ROUTE_STATUS) {
                        RouteMessage(row, result, Modifier.takesFocus(chosen, search, row.id))
                    } else {
                        RouteRowView(row, onUpdateRoute)
                    }
                }
            }
        }
        items(search.route.steps, key = { it.id }) { ListRowView(it) }
        items(search.route.belowSteps, key = { it.id }) { RouteRowView(it, onUpdateRoute) }
    }
}

@Composable
private fun SearchButton(onClick: () -> Unit, modifier: Modifier, focusModifier: Modifier) {
    MapText {
        Box(modifier.readInOrder(ReadingOrder.SEARCH)) {
            OutlinedButton(
                onClick,
                focusModifier.fillMaxWidth().heightIn(min = 48.dp).testTag(ElementId.SEARCH),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Text(Wording.SEARCH, Modifier.weight(1f))
            }
        }
    }
}

/** The credit, and the button for the map's key. [margins] are what the system covers beside and below them. */
@Composable
private fun CreditBar(
    credit: String,
    keyLabel: String,
    onKey: () -> Unit,
    modifier: Modifier,
    keyModifier: Modifier,
    margins: PaddingValues,
) {
    MapText {
        Row(
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.93f))
                .padding(margins),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Credit(credit, Modifier.weight(1f).readInOrder(ReadingOrder.CREDIT).testTag(ElementId.CREDIT))
            Box(Modifier.readInOrder(ReadingOrder.KEY_BUTTON)) {
                Text(
                    Wording.KEY,
                    keyModifier
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(role = Role.Button, onClick = onKey)
                        .clearAndSetSemantics {
                            testTag = ElementId.KEY_BUTTON
                            contentDescription = keyLabel
                        }
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .wrapContentHeight()
                        .padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
internal fun Credit(text: String, modifier: Modifier) {
    Text(text, modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.labelSmall)
}

/** Has what the tests read, so that they don't have to open the key. It can't be seen or touched. */
@Composable
private fun Diagnostics(rows: List<ListRow>, modifier: Modifier) {
    Column(modifier.readInOrder(ReadingOrder.MAP)) {
        for (row in rows) {
            Box(
                Modifier.size(3.dp).semantics {
                    testTag = row.id
                    contentDescription = row.label
                },
            )
        }
    }
}

/** What is here is read together, at this place in the [ReadingOrder]. */
internal fun Modifier.readInOrder(place: Float): Modifier = semantics {
    isTraversalGroup = true
    traversalIndex = place
}

private fun Modifier.padding(edges: Edges): Modifier =
    edges.run { padding(left.dp, top.dp, right.dp, bottom.dp) }

@Composable
private fun WindowInsets.edges(): Edges {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    fun dp(pixels: Int) = pixels / density.density.toDouble()
    return Edges(dp(getLeft(density, direction)), dp(getTop(density)), dp(getRight(density, direction)), dp(getBottom(density)))
}

/** Where TalkBack should go. */
private class Destination {
    val focus = FocusRequester()
    val position = BringIntoViewRequester()
}

/** Scrolls to a new route or message, and moves TalkBack to the message if the user has just chosen an end. */
@Composable
private fun FollowRoute(move: ListMove?, list: LazyListState, message: Destination, result: RouteResult) {
    // Android can restart the screen later, such as for a new text size, which starts this again.
    var last by remember { mutableStateOf(move) }
    LaunchedEffect(move) {
        if (move == null || move === last) return@LaunchedEffect
        last = move
        when (move.target) {
            ListMove.Target.ROUTE -> list.scrollToItem(RESULT_ITEM)
            ListMove.Target.MESSAGE -> list.showMessage()
        }
        if (move.movesScreenReader) {
            result.isHeld = false
            withFrameNanos {} // Until the list has been laid out with the message.
            message.focus.requestFocus()
        }
    }
}

/** Moves TalkBack to the key when it opens, and to where it should go when the key closes. */
@Composable
private fun FollowKey(move: KeyMove?, list: LazyListState, destination: Destination, result: RouteResult) {
    // Android can restart the screen later, such as for a new text size, which starts this again.
    var last by remember { mutableStateOf(move) }
    LaunchedEffect(move) {
        if (move == null || move === last) return@LaunchedEffect
        last = move
        withFrameNanos {} // Until the sheet has been laid out again.
        if (move.elementId == ElementId.ROUTE_STATUS) {
            result.isHeld = false
            list.showMessage()
        }
        destination.focus.requestFocus()
    }
}

/** Says what was cleared to someone using a screen reader, and shows [control] and moves TalkBack to it. */
@Composable
private fun ClearingAnnouncement(clearing: Clearing?, list: LazyListState, control: Destination) {
    val view = LocalView.current
    val context = LocalContext.current
    val accessibility = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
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
            list.showStart(control)
            if (accessibility.isTouchExplorationEnabled) {
                // TalkBack only follows to a control that it already knew was on the screen, and it is told what is there a
                // few times a second. It also takes the scrolling for the user's, which can make it scroll by itself.
                delay(500.milliseconds)
                list.showStart(control)
            }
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
    var messagePlace: LayoutCoordinates? = null
}

/** Says the route's result, unless it is a message in view. That is a live region, which TalkBack ignores out of view. */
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
        val isInView = result.messagePlace?.let { it.isAttached && !it.boundsInWindow().isEmpty } ?: false
        @Suppress("DEPRECATION")
        if (route.message == null || !isInView) route.announcement?.let(view::announceForAccessibility)
    }
}

/** Lets [chosen] move TalkBack to the element with this [id], if it is where the last choice or clearing leads. */
private fun Modifier.takesFocus(chosen: Destination, search: SearchState, id: String): Modifier =
    if (search.destination == id) {
        bringIntoViewRequester(chosen.position).focusRequester(chosen.focus).focusable()
    } else {
        this
    }

private const val ROUTE_ITEM = 2

/** Has the message, and what else comes before the steps. */
private const val RESULT_ITEM = 3

/** Scrolls to the item with the route's ends, unless some of it is in view. */
private suspend fun LazyListState.showRoute() {
    if (layoutInfo.visibleItemsInfo.none { it.index == ROUTE_ITEM }) scrollToItem(ROUTE_ITEM)
}

/** Scrolls until all of [start], the button for the route's start, is in view. */
private suspend fun LazyListState.showStart(start: Destination) {
    showRoute() // The list may not have the button, because it is shorter without the route.
    // Its top first, in case it is taller than the list.
    start.position.bringIntoView(Rect(0f, 0f, 1f, 1f))
    start.position.bringIntoView()
}

/** Scrolls to the item with the message, unless all of it is in view. */
private suspend fun LazyListState.showMessage() {
    withFrameNanos {} // Until the list has been laid out with it.
    val isInView = layoutInfo.run {
        visibleItemsInfo.any { it.index == RESULT_ITEM && it.offset >= 0 && it.offset + it.size <= viewportEndOffset }
    }
    if (!isInView) scrollToItem(RESULT_ITEM)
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
        if (route.canClear) {
            TextButton(
                { onSearch(search.routeCleared()) },
                Modifier.padding(start = 4.dp).testTag(ElementId.CLEAR_ROUTE),
            ) { Text(Wording.CLEAR_ROUTE) }
        }
    }
}

/** Why there is no route. */
@Composable
private fun RouteMessage(row: ListRow, result: RouteResult, modifier: Modifier) {
    Text(
        row.title,
        modifier
            .onGloballyPositioned { place -> result.messagePlace = place }
            .clearAndSetSemantics {
                testTag = row.id
                liveRegion = LiveRegionMode.Polite
                contentDescription = if (result.isHeld) "" else row.label
            }
            .padding(16.dp, 8.dp),
    )
}

/** A row about the route, which can be the button that updates it. */
@Composable
private fun RouteRowView(row: ListRow, onUpdate: () -> Unit) {
    if (row.id == ElementId.UPDATE_ROUTE) {
        TextButton(onUpdate, Modifier.padding(start = 4.dp).testTag(row.id)) { Text(row.title) }
    } else {
        ListRowView(row)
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

@Composable
internal fun Heading(text: String) {
    Text(
        text,
        Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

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
