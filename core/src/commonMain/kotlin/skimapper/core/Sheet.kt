package skimapper.core

/** The heights of the sheet that holds the list, lowest first. [words] are for a screen reader to say. */
enum class SheetHeight(val words: String) {
    /** Only the heading, and what must never be out of view on a route. */
    LOW(Wording.LOW_HEIGHT),
    MIDDLE(Wording.MIDDLE_HEIGHT),
    HIGH(Wording.HIGH_HEIGHT),
}

/** The sheet as it is now. To change its height, pass a new one to [SearchState.withSheet]. */
class Sheet internal constructor(
    val height: SheetHeight,
    /** The words that are always in view at its top. */
    val heading: String,
    /** Whether it can be at [SheetHeight.LOW], which would hide everything unless there is a route. */
    internal val hasLow: Boolean,
    /**
     * Whether the map's key is in place of the heading and everything below it, at [ScreenLayout.keyHeight]. [height] is
     * then the one that the sheet goes back to.
     */
    val isKeyOpen: Boolean = false,
) {
    /** The heading's words for screen readers, while it is a button. */
    val label: String get() = "$heading, ${height.words}"

    internal val heights: List<SheetHeight> get() = SheetHeight.entries.filter { hasLow || it != SheetHeight.LOW }

    /** Null if it can't be any taller. */
    val taller: SheetHeight? get() = heights.firstOrNull { it > height }

    /** Null if it can't be any shorter. */
    val shorter: SheetHeight? get() = heights.lastOrNull { it < height }

    /** What a tap on the heading changes the height to. */
    val next: SheetHeight get() = taller ?: heights.first()
}

/** The user or a route's answer opened or closed the map's key. Each is a new object, for which a screen reader moves once. */
class KeyMove internal constructor(
    /** The identifier of the element where a screen reader should go. */
    val elementId: String,
)

/** Somewhere to scroll the list to. Each is a new object, for which the list scrolls once. */
class ListMove internal constructor(
    val target: Target,
    /** Whether a screen reader should go there too. If not, it stays where it is. */
    val movesScreenReader: Boolean,
) {
    enum class Target {
        /** Puts what follows **Clear route** at the top. */
        ROUTE,

        /** Brings [RoutePlan.message] into view, if it isn't already. */
        MESSAGE,
    }
}
