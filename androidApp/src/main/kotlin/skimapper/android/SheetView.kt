package skimapper.android

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import skimapper.core.ElementId
import skimapper.core.ScreenLayout
import skimapper.core.Sheet
import skimapper.core.SheetHeight
import skimapper.core.Wording

/** The order in which TalkBack goes through the screen. */
object ReadingOrder {
    const val SEARCH = 0f
    const val MAP = 1f
    const val LOCATION_BUTTON = 2f
    const val CREDIT = 3f
    const val KEY_BUTTON = 4f
    const val HEADING = 5f
    const val LIST = 6f
}

/** The sheet's height on the screen, in dp, while it is dragged or slides from one height to another. */
class SheetMotion(initial: Float) {
    internal val height = Animatable(initial)
    internal var isDragged by mutableStateOf(false)

    /** To be read only during layout or in a derived state, because it changes with each frame. */
    val current: Float get() = height.value
}

/** Moves the sheet to its height each time that changes. [keyContent] is null until the key has been measured. */
@Composable
fun rememberSheetMotion(layout: ScreenLayout, sheet: Sheet, keyContent: Double?): SheetMotion {
    val keyHeight = keyContent?.takeIf { sheet.isKeyOpen }?.let(layout::keyHeight)
    val target = (keyHeight ?: layout.sheetHeight(sheet.height)).toFloat()
    val motion = remember { SheetMotion(target) }
    var size by remember { mutableStateOf(layout.shape.size) }
    LaunchedEffect(target, motion.isDragged) {
        if (motion.isDragged) return@LaunchedEffect
        if (layout.shape.size == size) motion.height.animateTo(target) else motion.height.snapTo(target)
        size = layout.shape.size
    }
    return motion
}

/**
 * The heading and what is below it: [low] at the low height, or [list]. While the key is open, [key] replaces them all.
 * [onLowContent] says how high the sheet has to be to show all of [low], once that has been measured.
 */
@Composable
fun SheetView(
    sheet: Sheet,
    layout: ScreenLayout,
    motion: SheetMotion,
    onHeight: (SheetHeight) -> Unit,
    onLowContent: (Double) -> Unit,
    headingModifier: Modifier,
    low: @Composable () -> Unit,
    list: @Composable () -> Unit,
    key: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var headingHeight by remember { mutableStateOf(0) }
    var rowsHeight by remember { mutableStateOf(0) }
    LaunchedEffect(headingHeight, rowsHeight, layout.shape.system.bottom, density) {
        if (headingHeight > 0) onLowContent((headingHeight + rowsHeight) / density.density + layout.shape.system.bottom)
    }
    // While it is dragged, it already shows what it would settle at.
    val shown by remember(layout, sheet) {
        derivedStateOf { if (motion.isDragged) layout.nearest(motion.current.toDouble(), sheet) else sheet.height }
    }
    val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)

    Surface(
        modifier.fillMaxWidth().layout { measurable, constraints ->
            val height = motion.current.dp.roundToPx()
            val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
            layout(placeable.width, height) { placeable.place(0, 0) }
        },
        shape = shape,
        shadowElevation = 8.dp,
    ) {
        Box {
            // Measured behind the key too, because the height of the low sheet depends on it, and the map on that.
            Column(if (sheet.isKeyOpen) Modifier.measuredOnly() else Modifier) {
                SheetHeading(
                    sheet,
                    layout,
                    motion,
                    onHeight,
                    // All of it is measured, even while the sheet has no height yet.
                    Modifier
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .then(if (sheet.isKeyOpen) Modifier else headingModifier)
                        .onSizeChanged { headingHeight = it.height },
                )
                Box(Modifier.weight(1f)) {
                    // Always measured, for the same reason.
                    val visibility = if (shown == SheetHeight.LOW) Modifier else Modifier.measuredOnly()
                    Column(
                        visibility
                            // On what scrolls, not on what is in it, because TalkBack takes that as a group with a place of its own.
                            .readInOrder(ReadingOrder.LIST)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = layout.shape.system.bottom.dp),
                    ) {
                        Box(Modifier.onSizeChanged { rowsHeight = it.height }) { low() }
                    }
                    if (shown != SheetHeight.LOW && !sheet.isKeyOpen) list()
                }
            }
            if (sheet.isKeyOpen) key()
        }
    }
}

/** In landscape, the search control, the heading and the list fill the left side. [key] can replace the last two. */
@Composable
fun SidePanel(
    sheet: Sheet,
    layout: ScreenLayout,
    headingModifier: Modifier,
    search: @Composable () -> Unit,
    list: @Composable () -> Unit,
    key: @Composable () -> Unit,
) {
    val system = layout.shape.system
    Surface(Modifier.size(layout.shape.size.panelWidth.dp, layout.shape.size.height.dp), shadowElevation = 8.dp) {
        Column(Modifier.padding(start = system.left.dp, top = system.top.dp)) {
            search()
            if (sheet.isKeyOpen) {
                key()
                return@Column
            }
            Text(
                sheet.heading,
                headingModifier
                    .fillMaxWidth()
                    .testTag(ElementId.SHEET_HEADING)
                    .semantics {
                        heading()
                        traversalIndex = ReadingOrder.HEADING
                    }
                    .padding(16.dp, 8.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            HorizontalDivider()
            Box(Modifier.weight(1f)) { list() }
        }
    }
}

/**
 * The map's key, in place of the heading and everything below it. [onContent] says how high the sheet has to be to show all
 * of [entries]. [diagnostics] come after them, and don't count.
 */
@Composable
fun KeyView(
    heading: String,
    headingModifier: Modifier,
    onClose: () -> Unit,
    onContent: (Double) -> Unit,
    bottom: Dp,
    entries: @Composable () -> Unit,
    diagnostics: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    var headingHeight by remember { mutableStateOf(0) }
    var entriesHeight by remember { mutableStateOf(0) }
    LaunchedEffect(headingHeight, entriesHeight, bottom, density) {
        // Until both have been measured, the sheet stays as high as it is.
        if (headingHeight > 0 && entriesHeight > 0) {
            onContent((headingHeight + entriesHeight) / density.density.toDouble() + bottom.value)
        }
    }
    Column {
        Column(Modifier.onSizeChanged { headingHeight = it.height }.readInOrder(ReadingOrder.HEADING)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    heading,
                    headingModifier
                        .weight(1f)
                        .testTag(ElementId.SHEET_HEADING)
                        .semantics { heading() }
                        .padding(16.dp, 8.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClose, Modifier.size(48.dp).testTag(ElementId.KEY_CLOSE)) {
                    Icon(painterResource(R.drawable.close), Wording.CLOSE)
                }
            }
            HorizontalDivider()
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .readInOrder(ReadingOrder.LIST)
                .verticalScroll(rememberScrollState())
                .padding(bottom = bottom),
        ) {
            Box(Modifier.onSizeChanged { entriesHeight = it.height }) { entries() }
            diagnostics()
        }
    }
}

@Composable
private fun ColumnScope.SheetHeading(
    sheet: Sheet,
    layout: ScreenLayout,
    motion: SheetMotion,
    onHeight: (SheetHeight) -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current.density
    val currentSheet by rememberUpdatedState(sheet)
    val currentLayout by rememberUpdatedState(layout)
    val change = { height: SheetHeight ->
        onHeight(height)
        @Suppress("DEPRECATION") // A live region would also say changes that the user didn't ask for.
        view.announceForAccessibility(height.words)
    }
    Column(
        modifier
            .fillMaxWidth()
            .draggable(
                rememberDraggableState { pixels ->
                    val height = currentLayout.dragged(motion.current - pixels / density.toDouble(), currentSheet)
                    scope.launch { motion.height.snapTo(height.toFloat()) }
                },
                Orientation.Vertical,
                onDragStarted = { motion.isDragged = true },
                onDragStopped = {
                    onHeight(currentLayout.nearest(motion.current.toDouble(), currentSheet))
                    motion.isDragged = false
                },
            )
            .clickable(role = Role.Button) { change(sheet.next) }
            .clearAndSetSemantics {
                testTag = ElementId.SHEET_HEADING
                contentDescription = sheet.label
                traversalIndex = ReadingOrder.HEADING
                customActions = listOf(Wording.MAKE_TALLER to sheet.taller, Wording.MAKE_SHORTER to sheet.shorter)
                    .mapNotNull { (words, height) ->
                        height?.let {
                            CustomAccessibilityAction(words) {
                                change(it)
                                true
                            }
                        }
                    }
            }
            .heightIn(min = 48.dp)
            .padding(16.dp, 8.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(32.dp, 4.dp)
                .background(MaterialTheme.colorScheme.outline, CircleShape),
        )
        Text(sheet.heading, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider()
}

/** Finds out the size of something without showing it, to TalkBack either. */
private fun Modifier.measuredOnly() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {}
}

/** Stops text growing at [LARGEST_MAP_TEXT_SCALE]. What is over the map would otherwise leave no room for it. */
@Composable
fun MapText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val limited = Density(density.density, minOf(density.fontScale, LARGEST_MAP_TEXT_SCALE))
    CompositionLocalProvider(LocalDensity provides limited, content)
}

const val LARGEST_MAP_TEXT_SCALE = 1.3f
