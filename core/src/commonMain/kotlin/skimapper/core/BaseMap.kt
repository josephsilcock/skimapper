package skimapper.core

/** How far the packaged base map goes. Both apps keep the camera within this, because there is nothing beyond it. */
object BaseMap {
    /**
     * Zooming out further would show places far away, whose names can need characters that aren't in the packaged font.
     */
    const val MIN_ZOOM = 11.0

    /** A run or lift that has been chosen is shown no closer than this, so that a short one keeps some surroundings. */
    const val CLOSEST_FOCUS_ZOOM = 16.0

    /** Close enough to see which run someone is on. */
    internal const val LOCATION_ZOOM = 15.0

    /** The area that was cut from Protomaps' map. */
    val AREA = MapArea(west = 7.190, south = 46.064, east = 7.282, north = 46.122)
}
