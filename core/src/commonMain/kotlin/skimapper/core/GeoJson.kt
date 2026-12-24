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
internal fun resortGeoJson(resort: ResortFile): String = featureCollection(
    resort.runs.map { run ->
        feature(lineString(run.line), "run", run.name, signFor(run.difficulty, resort.country).colour)
    } + resort.lifts.flatMap { lift ->
        listOf(
            feature(lineString(lift.line), "lift", lift.name),
            feature(geometry("Point", middle(lift.line).toJson()), "lift-icon", lift.name),
        )
    },
)

/** The data for the map style's `route` source: one unbroken line, or nothing if there is no route. */
internal fun routeGeoJson(steps: List<RouteStep>): String = featureCollection(
    if (steps.isEmpty()) emptyList() else listOf(feature(lineString(routeLine(steps)), "route", name = null)),
)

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
    var remaining = line.zipWithNext(::metresBetween).sum() / 2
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

private fun feature(geometry: JsonObject, kind: String, name: String?, colour: RunColour? = null) =
    buildJsonObject {
        put("type", "Feature")
        put("geometry", geometry)
        put("properties", buildJsonObject {
            put("kind", kind)
            name?.let { put("name", it) }
            colour?.let { put("colour", "#" + it.rgb.toString(16).padStart(6, '0')) }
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
