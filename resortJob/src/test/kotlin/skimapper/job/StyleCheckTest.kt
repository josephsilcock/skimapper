package skimapper.job

import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StyleCheckTest {
    private val style = Workspace().shared.resolve("style.json").readText()
    private val files = setOf(
        "basemap.pmtiles", "fonts/NotoSansRegular/0-255.pbf",
        "sprites/sprite.json", "sprites/sprite.png", "sprites/sprite@2x.json", "sprites/sprite@2x.png",
    )

    private fun check(style: String) = checkStyle(style.encodeToByteArray(), files)

    private fun assertRefused(message: String, old: String, new: String) {
        assertContains(style, old)
        assertContains(assertFailsWith<JobException>(new) { check(style.replace(old, new)) }.message.orEmpty(), message)
    }

    @Test
    fun acceptsTheAppsStyle() {
        assertEquals(setOf("NotoSansRegular"), check(style).fonts)
        assertEquals(setOf(MapText("places", "name")), check(style).fromBaseMap)
    }

    @Test
    fun findsNoTextInAStyleThatShowsNoneFromTheBaseMap() {
        val layer = """"type": "symbol", "source": "basemap""""
        assertContains(style, layer)
        assertEquals(emptySet(), check(style.replace(layer, """"type": "symbol", "source": "resort"""")).fromBaseMap)
    }

    @Test
    fun refusesTextFromTheBaseMapThatItCannotFollow() {
        val layer = """"filter": ["==", ["get", "kind"], "locality"],
      "layout": { "text-field": """
        for (field in listOf(
            """["get", "name:en", ["properties"]]""", """["coalesce", ["get", "name:en"], ["get", "name"]]""", """["upcase", "name"]""",
            """["get", ["get", "name"]]""", """["get"]""", "[]", "\"{name}\"", """{ "stops": [[11, "{name}"]] }""", "null",
        )) {
            assertRefused("can't tell what the style's layer \"basemap-places\" shows", "$layer[\"get\", \"name\"]", layer + field)
        }
        assertRefused("It needs a source-layer", """"source-layer": "places", """, "")
    }

    @Test
    fun refusesWhatIsNotJson() {
        for (text in listOf("", "{", "[]", style.dropLast(3), style.replace("\"version\": 8", "\"version\": oops"))) {
            assertContains(assertFailsWith<JobException>(text) { check(text) }.message.orEmpty(), "JSON")
        }
        assertFailsWith<JobException> { checkStyle(byteArrayOf(0x22, 0xff.toByte(), 0x22), files) }
    }

    @Test
    fun refusesAddressesOutsideThePackage() {
        val outside = "outside the package"
        val data = """"data": { "type": "FeatureCollection", "features": [] }"""
        assertRefused(outside, data, """"data": "https://example.invalid/resort.geojson"""")
        assertRefused(outside, data, """"data": "//example.invalid/resort.geojson"""")
        assertRefused(outside, "\"url\": \"pmtiles://file://{package}/basemap.pmtiles\"", """"tiles": ["/{z}/{x}/{y}.mvt"]""")
        assertRefused(outside, "file://{package}/sprites/sprite", "mapbox://sprites/x")
        assertRefused(outside, "\"version\": 8", """"version": 8, "metadata": { "from": "http://example.invalid" }""")
        assertRefused("isn't the package's fonts folder", "file://{package}/fonts/", "https://example.invalid/fonts/")
    }

    @Test
    fun refusesFilesThatAreNotInThePackage() {
        assertRefused("other.pmtiles is missing", "{package}/basemap.pmtiles", "{package}/other.pmtiles")
        assertRefused("is missing", "{package}/basemap.pmtiles", "{package}/../basemap.pmtiles")
        assertRefused("fonts/Other/0-255.pbf is missing", """["NotoSansRegular"], "text-size": 11""", """["Other"], "text-size": 11""")
    }

    @Test
    fun refusesFontsItCannotFollow() {
        val font = """"text-font": ["NotoSansRegular"], "text-size": 11"""
        assertRefused("fonts/NotoSansRegular,Other/0-255.pbf is missing", font, """"text-font": ["NotoSansRegular", "Other"]""")
        assertRefused("Open Sans Regular", font, """"text-size": 11""")
        assertRefused("can't tell which font", font, """"text-font": ["literal", ["NotoSansRegular"]]""")
        assertRefused("no address for fonts", """"glyphs": "file://{package}/fonts/{fontstack}/{range}.pbf",""", "")
    }
}
