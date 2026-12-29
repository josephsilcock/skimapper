package skimapper.core

/** How close the map can go. The area it covers is in each package's manifest. */
object BaseMap {
    /**
     * The whole of a large resort fits on a phone at this zoom. Zooming out further would show places far away, whose
     * names can need characters that aren't in the packaged font.
     */
    const val MIN_ZOOM = 9.0

    /** A run or lift that has been chosen is shown no closer than this, so that a short one keeps some surroundings. */
    const val CLOSEST_FOCUS_ZOOM = 16.0

    /** Close enough to see which run someone is on. */
    internal const val LOCATION_ZOOM = 15.0

    /** The style stretches the base map's tiles from this zoom to fill the screen past the edge of the detailed ones. */
    const val WIDE_ZOOM = 7

    /** The same, with more detail but less far past the edge. The style draws these tiles from zoom 10 to 12. */
    internal const val WIDE_MIDDLE_ZOOM = 9

    /** The same, from zoom 12. */
    internal const val WIDE_CLOSE_ZOOM = 11
}
