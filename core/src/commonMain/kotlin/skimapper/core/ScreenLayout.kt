package skimapper.core

import kotlin.math.abs

/** The whole screen, in points on iPhone and dp on Android, as is everything in this file. */
data class ScreenSize(val width: Double, val height: Double) {
    /** Whether the sheet is a panel down the left side, with one height. */
    val hasPanel: Boolean get() = width > height

    /** Includes the room for a camera cut-out. */
    val panelWidth: Double get() = (width * 0.45).coerceIn(296.0, 400.0)
}

/** What the app has measured, apart from the sheet. A new shape means that the map has to fit its surroundings again. */
data class ScreenShape(
    val size: ScreenSize,
    /** What the system covers on each side, such as with the status bar. */
    val system: Edges,
    /** The height of the search control with the gaps around it. */
    val search: Double,
    /** The height of the credit. With a panel, this includes what the system covers below it. */
    val credit: Double,
)

/** A distance from each side of the screen. */
data class Edges(val left: Double, val top: Double, val right: Double, val bottom: Double)

/** A part of the screen, by its distances from the left and the top. */
data class ScreenArea(val left: Double, val top: Double, val right: Double, val bottom: Double)

/** Where everything goes. [lowContent] is the height of all that the sheet shows at [SheetHeight.LOW]. */
class ScreenLayout(val shape: ScreenShape, private val lowContent: Double) {
    /** From the bottom of the search control to the bottom of the screen, without the credit. */
    private val belowSearch = shape.run { size.height - system.top - search - credit }

    /** The height of the sheet, with what the system covers at the bottom. With a panel, it is always the full screen. */
    fun sheetHeight(height: SheetHeight): Double {
        if (shape.size.hasPanel) return shape.size.height
        val middle = minOf(shape.size.height * 0.46, belowSearch - LEAST_UNCOVERED).coerceAtLeast(0.0)
        return when (height) {
            SheetHeight.LOW -> minOf(lowContent, middle)
            SheetHeight.MIDDLE -> middle
            SheetHeight.HIGH -> maxOf(belowSearch - STRIP_AT_HIGH, middle)
        }
    }

    /**
     * The height of the sheet while it shows the map's key. [content] is the height of all of that, with what the system
     * covers at the bottom. What doesn't fit scrolls.
     */
    fun keyHeight(content: Double): Double =
        if (shape.size.hasPanel) {
            shape.size.height
        } else {
            minOf(content, shape.size.height * 0.55, belowSearch - LEAST_UNCOVERED).coerceAtLeast(0.0)
        }

    /** How much of the map is covered on each side while the sheet shows the key. The map itself takes no notice of it. */
    fun coveredWithKey(content: Double): Edges = coveredBelow(keyHeight(content))

    /** The part of the map that is in view above the key. */
    fun areaAboveKey(content: Double): ScreenArea = areaInside(coveredWithKey(content))

    /** Keeps a height that the sheet is being dragged to between its lowest and highest. */
    fun dragged(height: Double, sheet: Sheet): Double =
        height.coerceIn(sheetHeight(sheet.heights.first()), sheetHeight(sheet.heights.last()))

    /** Where the sheet settles when it is let go at this height. */
    fun nearest(height: Double, sheet: Sheet): SheetHeight =
        // Backwards, so that the taller wins if two are the same size, as low and middle can be.
        sheet.heights.asReversed().minBy { abs(sheetHeight(it) - height) }

    /**
     * How much of the map is covered on each side. At [SheetHeight.HIGH] it is what [SheetHeight.MIDDLE] would cover,
     * because almost none of the map is left to aim at.
     */
    fun covered(height: SheetHeight): Edges = reallyCovered(minOf(height, SheetHeight.MIDDLE))

    /** The part of the map that nothing covers, with the same rule for [SheetHeight.HIGH] as [covered]. */
    fun uncoveredArea(height: SheetHeight): ScreenArea = areaInside(covered(height))

    /** The part of the map that is really in view, which at [SheetHeight.HIGH] is only a strip. */
    fun areaInView(height: SheetHeight): ScreenArea = areaInside(reallyCovered(height))

    /** Whether there is room on the map for the location button. */
    fun hasLocationButton(sheet: Sheet): Boolean =
        shape.size.hasPanel || sheet.isKeyOpen || sheet.height != SheetHeight.HIGH

    private fun reallyCovered(height: SheetHeight): Edges = coveredBelow(sheetHeight(height))

    private fun coveredBelow(sheetHeight: Double): Edges {
        val system = shape.system
        if (shape.size.hasPanel) return Edges(shape.size.panelWidth, system.top, system.right, shape.credit)
        return Edges(system.left, system.top + shape.search, system.right, sheetHeight + shape.credit)
    }

    private fun areaInside(edges: Edges): ScreenArea =
        shape.size.run { ScreenArea(edges.left, edges.top, width - edges.right, height - edges.bottom) }

    /** The space to leave above and below what the map fits in view. */
    fun endMargin(height: SheetHeight): Double {
        val uncovered = uncoveredArea(height).run { bottom - top }
        return if (uncovered < SHORT_MAP) uncovered / 5 else END_MARGIN
    }

    /** Everything outside [uncoveredArea], and the corner of it that the location button and its gap take up. */
    fun areasToKeepRouteOut(height: SheetHeight, buttonCorner: Double): List<ScreenArea> {
        val (left, top, right, bottom) = uncoveredArea(height)
        val (width, screenHeight) = shape.size
        return listOf(
            ScreenArea(0.0, 0.0, width, top),
            ScreenArea(0.0, bottom, width, screenHeight),
            ScreenArea(0.0, top, left, bottom),
            ScreenArea(right, top, width, bottom),
            ScreenArea(right - buttonCorner, bottom - buttonCorner, right, bottom),
        ).filter { it.right > it.left && it.bottom > it.top }
    }

    private companion object {
        /** How much of the map is uncovered at the low and middle heights, at the least. */
        const val LEAST_UNCOVERED = 120.0
        const val STRIP_AT_HIGH = 64.0
        const val END_MARGIN = 32.0
        const val SHORT_MAP = 160.0
    }
}
