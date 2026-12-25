package skimapper.job

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val JSON_NUMBER = Regex("""-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""")
private val PACKAGE_ADDRESS = Regex("""(pmtiles://)?file://\{package\}/(.+)""")

/** What MapLibre asks for when a layer shows text without naming a font. */
private const val DEFAULT_FONT = "Open Sans Regular,Arial Unicode MS Regular"

/** What a map style uses to show text: the folder in `fonts/` of each font, and the text that it takes from the base map. */
internal class StyleText(val fonts: Set<String>, val fromBaseMap: Set<MapText>)

/** Checks that everything the map style asks for is one of the package's [files]. */
internal fun checkStyle(bytes: ByteArray, files: Set<String>): StyleText {
    val style = parse(bytes)

    fun checkIsInPackage(address: String) {
        val path = PACKAGE_ADDRESS.matchEntire(address)?.groupValues?.get(2)
            ?: throw JobException("The style has an address outside the package: ${address.printable()}")
        if (path !in files) throw JobException("${path.printable()} is missing. The style asks for it")
    }

    // Any text that looks like an address, and anything in a place where MapLibre expects one.
    val sources = (style["sources"] as? JsonObject)?.values.orEmpty().filterIsInstance<JsonObject>()
    val inSources = sources.flatMap { source -> listOf("url", "urls", "tiles", "data").mapNotNull { source[it] } }
        .filter { it !is JsonObject }.flatMap(::strings)
    val elsewhere = strings(JsonObject(style - "glyphs" - "sprite")).filter { "://" in it }
    (inSources + elsewhere).distinct().forEach(::checkIsInPackage)

    style["sprite"]?.let { sprite ->
        val address = text(sprite) ?: throw JobException("The style's sprite isn't a single address")
        for (ending in listOf(".json", ".png", "@2x.json", "@2x.png")) checkIsInPackage(address + ending)
    }

    val fonts = fonts(style)
    val glyphs = style["glyphs"]?.let { text(it) ?: throw JobException("The style's glyphs isn't an address") }
    if (glyphs == null && fonts.isNotEmpty()) throw JobException("The style shows text, but has no address for fonts")
    if (glyphs != null) {
        if (glyphs != "file://{package}/fonts/{fontstack}/{range}.pbf") {
            throw JobException("The style's address for fonts isn't the package's fonts folder: ${glyphs.printable()}")
        }
        for (font in fonts) checkIsInPackage(glyphs.replace("{fontstack}", font).replace("{range}", "0-255"))
    }
    return StyleText(fonts, textFromBaseMap(style))
}

/** The base map is the only vector source that a package can have. */
private fun textFromBaseMap(style: JsonObject): Set<MapText> {
    val baseMaps = (style["sources"] as? JsonObject).orEmpty().filterValues { source ->
        (source as? JsonObject)?.get("type")?.let(::text) == "vector"
    }.keys
    return (style["layers"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        .filter { layer -> layer["source"]?.let(::text) in baseMaps }
        .mapNotNull { layer ->
            val shown = (layer["layout"] as? JsonObject)?.get("text-field") ?: return@mapNotNull null
            val get = (shown as? JsonArray)?.map(::text)
            val field = get?.getOrNull(1)
            val sourceLayer = layer["source-layer"]?.let(::text)
            if (sourceLayer == null || field == null || get.size != 2 || get[0] != "get") {
                throw JobException(
                    "The job can't tell what the style's layer ${layer["id"].toString().printable()} shows from the base map. " +
                        "It needs a source-layer, and a text-field like [\"get\", \"name\"], not ${"$shown".printable()}",
                )
            }
            MapText(sourceLayer, field)
        }.toSet()
}

private fun parse(bytes: ByteArray): JsonObject {
    val style = try {
        Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true))
    } catch (error: SerializationException) {
        throw JobException("The style isn't valid JSON", error)
    } catch (error: CharacterCodingException) {
        throw JobException("The style isn't valid JSON, because it isn't text", error)
    }
    // The parser lets through words without quotes, which MapLibre refuses.
    val odd = primitives(style).find {
        !it.isString && it !is JsonNull && it.content !in listOf("true", "false") && !JSON_NUMBER.matches(it.content)
    }
    if (odd != null) throw JobException("The style isn't valid JSON, at ${odd.content.printable()}")
    return style as? JsonObject ?: throw JobException("The style isn't a JSON object")
}

/** Fonts listed together are one folder, whose name has a comma between them. */
private fun fonts(style: JsonObject): Set<String> {
    val layers = (style["layers"] as? JsonArray).orEmpty()
    val named = layers.flatMap { valuesOf("text-font", it) }.map { value ->
        val names = (value as? JsonArray)?.map(::text)
        if (names.isNullOrEmpty() || null in names) {
            throw JobException("The job can't tell which font this is, because it isn't a list of names: ${"$value".printable()}")
        }
        names.joinToString(",")
    }
    val hasDefault = layers.map { (it as? JsonObject)?.get("layout") }.filterIsInstance<JsonObject>()
        .any { "text-field" in it && "text-font" !in it }
    return (if (hasDefault) named + DEFAULT_FONT else named).toSet()
}

private fun valuesOf(key: String, element: JsonElement): List<JsonElement> = when (element) {
    is JsonObject -> listOfNotNull(element[key]) + element.values.flatMap { valuesOf(key, it) }
    is JsonArray -> element.flatMap { valuesOf(key, it) }
    is JsonPrimitive -> emptyList()
}

private fun primitives(element: JsonElement): List<JsonPrimitive> = when (element) {
    is JsonObject -> element.values.flatMap(::primitives)
    is JsonArray -> element.flatMap(::primitives)
    is JsonPrimitive -> listOf(element)
}

private fun strings(element: JsonElement): List<String> = primitives(element).filter { it.isString }.map { it.content }

private fun text(element: JsonElement): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
