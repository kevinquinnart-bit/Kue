// v2026.12.29
package art.kquinn.kuego

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import okhttp3.Request

object MapStyle {
    const val DARK_URL = "https://tiles.openfreemap.org/styles/dark"

    /** The Kue dark map once it has been made; null until then. */
    var dark by mutableStateOf<String?>(null)
        private set

    /** True when the dark map couldn't be fetched at all: the plain dark map is used instead. */
    var failed by mutableStateOf(false)
        private set

    // Ground, land and water.
    private const val GROUND = "#16233A"
    private const val HOMES = "#1A2842"
    private const val PARK = "#1B3A2E"
    private const val WATER = "#1F4F7D"
    private const val BUILDING = "#24365A"
    private const val BUILDING_EDGE = "#30446C"
    // Roads, lighter as they get bigger.
    private const val PATH = "#5F7192"
    private const val MINOR = "#7C8CAA"
    private const val MAJOR = "#B7C3D6"
    private const val MAJOR_EDGE = "#2A3B5E"
    private const val MOTORWAY = "#D9C27A"
    private const val RAIL = "#9A84C9"
    // Words.
    private const val NAME = "#E8EDF5"
    private const val NAME_SOFT = "#B9C2D3"
    private const val HALO = "#0E1626"

    /** Which colours go on which layer of OpenFreeMap's dark map, by the layer's name. */
    private fun colours(id: String): Map<String, String> =
        when {
            id == "background" ||
                id == "landcover_ice_shelf" ||
                id == "landcover_glacier" ||
                id == "road_area_pier" ||
                id == "road_pier" -> mapOf("background-color" to GROUND, "fill-color" to GROUND, "line-color" to GROUND)
            id == "landuse_residential" -> mapOf("fill-color" to HOMES)
            id == "landcover_wood" || id == "landuse_park" -> mapOf("fill-color" to PARK)
            id == "water" || id == "waterway" -> mapOf("fill-color" to WATER, "line-color" to WATER)
            id == "water_name" -> mapOf("text-color" to "#9CCBF2", "text-halo-color" to HALO)
            id == "building" -> mapOf("fill-color" to BUILDING, "fill-outline-color" to BUILDING_EDGE)
            id.startsWith("aeroway") -> mapOf("fill-color" to HOMES, "line-color" to MINOR)
            id == "highway_path" -> mapOf("line-color" to PATH)
            id == "highway_minor" -> mapOf("line-color" to MINOR)
            id == "highway_major_casing" || id == "highway_motorway_casing" -> mapOf("line-color" to MAJOR_EDGE)
            id == "highway_major_inner" || id == "highway_major_subtle" -> mapOf("line-color" to MAJOR)
            id == "highway_motorway_inner" || id == "highway_motorway_subtle" -> mapOf("line-color" to MOTORWAY)
            id.startsWith("railway") && id.endsWith("dashline") -> mapOf("line-color" to GROUND)
            id.startsWith("railway") -> mapOf("line-color" to RAIL)
            id.startsWith("highway_name") -> mapOf("text-color" to NAME, "text-halo-color" to HALO)
            id.startsWith("boundary") -> mapOf("line-color" to "#53648A")
            id.startsWith("place_") -> mapOf("text-color" to NAME, "text-halo-color" to HALO)
            id.startsWith("road_oneway") -> mapOf("icon-color" to NAME_SOFT)
            else -> emptyMap()
        }

    /** OpenFreeMap's dark map, drawn in the Kue colours. Layers it doesn't know are left as they were. */
    fun recolour(styleJson: String): String {
        val root = JsonParser.parseString(styleJson).asJsonObject
        for (e in root.getAsJsonArray("layers") ?: return styleJson) {
            val layer = e.asJsonObject
            val id = layer.get("id")?.asString ?: continue
            val want = colours(id)
            if (want.isEmpty()) continue
            val paint = layer.getAsJsonObject("paint") ?: JsonObject().also { layer.add("paint", it) }
            for ((k, v) in want) {
                // Only colours the layer already draws (a fill layer gets no line colour); the background is set
                // always.
                if (
                    paint.has(k) ||
                        (k == "background-color" && layer.get("type")?.asString == "background") ||
                        k == "text-halo-color" && paint.has("text-color")
                ) {
                    paint.addProperty(k, v)
                }
            }
            if (id.startsWith("place_") || id.startsWith("highway_name") || id == "water_name")
                paint.addProperty("text-halo-width", 1.6)
        }
        root.add("layers", namesLast(root.getAsJsonArray("layers")))
        return root.toString()
    }

    /** Names after everything that is drawn, in the order they had: a road or a building never covers one. */
    private fun namesLast(layers: JsonArray): JsonArray {
        val (names, rest) = layers.partition { it.asJsonObject.get("type")?.asString == "symbol" }
        return JsonArray().apply { (rest + names).forEach(::add) }
    }

    private var asked = false

    /** [load], once each time KueGo runs. */
    fun loadOnce(context: Context) {
        if (asked) return
        asked = true
        load(context)
    }

    /** Makes the Kue dark map: from the phone if made before, then fresh from OpenFreeMap. Call off the main thread. */
    fun load(context: Context) {
        val kept = File(context.filesDir, "map-dark.json")
        if (dark == null) runCatching { kept.readText().takeIf { it.length > 1000 }?.let { dark = it } }
        runCatching {
            val request =
                Request.Builder().url(DARK_URL).header("User-Agent", "KueGo/" + BuildConfig.VERSION_NAME).build()
            Net.http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw IOException("the map answered " + r.code)
                val made = recolour(r.body.string())
                if (made != dark) {
                    dark = made
                    kept.writeText(made)
                }
            }
        }
            .onFailure {
                Report.note("dark map: " + it.message)
                if (dark == null) failed = true
            }
    }
}
