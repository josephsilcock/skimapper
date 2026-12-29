package skimapper.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The data for the map style's `resort` source. The style's layers use its properties. */
internal fun resortGeoJson(resort: ResortFile, peaks: List<Peak> = emptyList()): String = featureCollection(
    resort.runs.map { run ->
        feature(lineString(run.line), "run", run.name, signFor(run.difficulty, resort.country).colour)
    } + resort.lifts.flatMap { lift ->
        listOf(
            feature(lineString(lift.line), "lift", lift.name),
            feature(geometry("Point", middle(lift.line).toJson()), "lift-icon", lift.name),
        )
    } + mainPeaks(peaks, resort).let { main ->
        peaks.map { peak ->
            val kind = if (peak in main) "main-peak" else "peak"
            feature(geometry("Point", peak.point.toJson()), kind, name = null, label = peak.label, height = peak.height)
        }
    },
)

/** The data for the map style's `route` source: one unbroken line, or nothing if there is no route. */
internal fun routeGeoJson(steps: List<RouteStep>): String = featureCollection(
    if (steps.isEmpty()) emptyList() else listOf(feature(lineString(routeLine(steps)), "route", name = null)),
)

/** The data for the map style's `route-ends` source: a labelled point at each end of the route, if there is one. */
internal fun routeEndsGeoJson(steps: List<RouteStep>): String {
    val line = routeLine(steps)
    if (line.isEmpty()) return featureCollection(emptyList())
    // The words go on opposite sides, so that each is clearly next to its own marker when the ends are close together.
    // An anchor is the side of the text that touches the marker.
    val above = "bottom"
    val below = "top"
    val isStartHigher = line.first().latitude >= line.last().latitude
    fun end(point: Point, name: String, isHigher: Boolean) =
        feature(geometry("Point", point.toJson()), "route-end", name, textAnchor = if (isHigher) above else below)
    return featureCollection(
        listOf(end(line.first(), Wording.START, isStartHigher), end(line.last(), Wording.END, !isStartHigher)),
    )
}

/** The data for the map style's `highlight` source: a line for each piece of what is selected. */
internal fun highlightGeoJson(lines: List<List<Point>>): String =
    featureCollection(lines.map { feature(lineString(it), "highlight", name = null) })

/**
 * The data for the map style's `location` source: a circle as big as the position's accuracy, and a dot at the
 * position if [hasDot]. Nothing if there is no position.
 */
internal fun locationGeoJson(position: Position?, hasDot: Boolean, isStale: Boolean): String = featureCollection(
    if (position == null) emptyList() else buildList {
        add(feature(polygon(circle(position)), "accuracy", name = null))
        if (hasDot) add(feature(position.toPoint(), if (isStale) "old-dot" else "dot", name = null))
    },
)

private fun Position.toPoint() = geometry("Point", Point(longitude, latitude).toJson())

/** A closed line around the position. */
private fun circle(position: Position): List<Point> {
    val metresPerDegree = metresBetween(Point(0.0, 0.0), Point(0.0, 1.0))
    val north = position.accuracyMetres / metresPerDegree
    val east = north / cos(position.latitude * PI / 180)
    val corners = (0 until CIRCLE_CORNERS).map {
        val angle = 2 * PI * it / CIRCLE_CORNERS
        Point(position.longitude + east * cos(angle), position.latitude + north * sin(angle))
    }
    return corners + corners.first()
}

private const val CIRCLE_CORNERS = 64

internal fun routeLine(steps: List<RouteStep>): List<Point> =
    steps.flatMapIndexed { index, step -> if (index == 0) step.line else step.line.drop(1) }

/** The point halfway along a line. */
internal fun middle(line: List<Point>): Point {
    var remaining = lengthInMetres(line) / 2
    for ((from, to) in line.zipWithNext()) {
        val length = metresBetween(from, to)
        if (length > 0 && remaining <= length) {
            val part = remaining / length
            return Point(
                from.longitude + (to.longitude - from.longitude) * part,
                from.latitude + (to.latitude - from.latitude) * part,
            )
        }
        remaining -= length
    }
    return line.last()
}

private fun featureCollection(features: List<JsonObject>): String = buildJsonObject {
    put("type", "FeatureCollection")
    put("features", JsonArray(features))
}.toString()

private fun feature(
    geometry: JsonObject,
    kind: String,
    name: String?,
    colour: RunColour? = null,
    textAnchor: String? = null,
    label: String? = null,
    height: Int? = null,
) =
    buildJsonObject {
        put("type", "Feature")
        put("geometry", geometry)
        put("properties", buildJsonObject {
            put("kind", kind)
            name?.let { put("name", it) }
            colour?.let { put("colour", "#" + it.rgb.toString(16).padStart(6, '0')) }
            textAnchor?.let { put("text-anchor", it) }
            label?.let { put("label", it) }
            height?.let { put("height", it) }
        })
    }

private fun lineString(line: List<Point>) = geometry("LineString", JsonArray(line.map(Point::toJson)))

private fun polygon(outline: List<Point>) =
    geometry("Polygon", JsonArray(listOf(JsonArray(outline.map(Point::toJson)))))

private fun geometry(type: String, coordinates: JsonArray) = buildJsonObject {
    put("type", type)
    put("coordinates", coordinates)
}

private fun Point.toJson() = JsonArray(listOf(JsonPrimitive(longitude), JsonPrimitive(latitude)))
