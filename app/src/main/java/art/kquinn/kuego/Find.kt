package art.kquinn.kuego

// v0.1 (13 December 2026): the first KueGo. Finding places by name (Photon, built on OpenStreetMap, free, no key) and
// routes on foot, by car and by bike (OpenStreetMap's own routing servers, run by FOSSGIS, free, no key).

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** A way by road or path: how long, how far, the line on the map, and each turn in words. */
data class Road(val seconds: Double, val metres: Double, val path: List<Pt>, val steps: List<String>)

object Find {
    /** London's middle, for when where you are isn't known. */
    val London = Pt(51.5072, -0.1276)

    private fun get(url: okhttp3.HttpUrl): String {
        val request = Request.Builder().url(url).header("User-Agent", "KueGo/" + BuildConfig.VERSION_NAME + " (personal travel app)").build()
        Net.http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw Tfl.Problem("The map service answered " + r.code + ".")
            return r.body.string()
        }
    }

    // ---- Places by name ------------------------------------------------------------------------------------------

    /** Places matching [typed], nearest [near] first among equals, places in Britain and Ireland before the rest. */
    fun places(typed: String, near: Pt?): List<Place> {
        val at = near ?: London
        val url = "https://photon.komoot.io/api/".toHttpUrl().newBuilder()
            .addQueryParameter("q", typed.trim()).addQueryParameter("limit", "10").addQueryParameter("lang", "en")
            .addQueryParameter("lat", at.lat.toString()).addQueryParameter("lon", at.lon.toString()).build()
        return parsePlaces(get(url))
    }

    fun parsePlaces(text: String): List<Place> {
        val features = JsonParser.parseString(text).asJsonObject.getAsJsonArray("features") ?: return emptyList()
        val all = features.mapNotNull { f ->
            val o = f.asJsonObject
            val p = o.getAsJsonObject("properties") ?: return@mapNotNull null
            val c = o.getAsJsonObject("geometry")?.getAsJsonArray("coordinates") ?: return@mapNotNull null
            val pt = Pt(c[1].asDouble, c[0].asDouble)
            val home = p.s("countrycode") in setOf("GB", "IE")
            val street = listOf(p.s("housenumber"), p.s("street")).filter { it.isNotEmpty() }.joinToString(" ")
            val name = p.s("name").ifEmpty { street }.ifEmpty { p.s("city") }
            if (name.isEmpty()) return@mapNotNull null
            val line = listOf(if (street != name) street else "", p.s("district"), p.s("city").takeIf { it != name }.orEmpty(), p.s("postcode"))
                .filter { it.isNotEmpty() }.distinct().joinToString(", ")
                .ifEmpty { listOf(p.s("county"), p.s("state"), p.s("country")).filter { it.isNotEmpty() }.joinToString(", ") }
            Triple(home, Place(name, line, pt), p.s("osm_value"))
        }
        // Bus stops come from TfL's own list instead; one of each name and line.
        return all.filter { it.third != "bus_stop" }.sortedBy { !it.first }.map { it.second }
            .distinctBy { it.name + "|" + it.line }
    }

    /** A short name for a point, such as "12 St Margarets Avenue". Empty when none is found. */
    fun nameOf(at: Pt): String = runCatching {
        val url = "https://photon.komoot.io/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("lat", at.lat.toString()).addQueryParameter("lon", at.lon.toString()).addQueryParameter("lang", "en").build()
        parsePlaces(get(url)).firstOrNull()?.let { listOf(it.name, it.line.substringBefore(',')).filter { s -> s.isNotEmpty() }.distinct().joinToString(", ") }.orEmpty()
    }.getOrDefault("")

    // ---- Roads and paths -----------------------------------------------------------------------------------------

    /** A way from [a] to [b]: [how] is WALK, DRIVE or CYCLE. */
    fun road(a: Pt, b: Pt, how: How): Road {
        val profile = when (how) { How.DRIVE -> "routed-car"; How.CYCLE -> "routed-bike"; else -> "routed-foot" }
        val url = ("https://routing.openstreetmap.de/$profile/route/v1/driving/" + a.lon + "," + a.lat + ";" + b.lon + "," + b.lat).toHttpUrl()
            .newBuilder().addQueryParameter("overview", "full").addQueryParameter("geometries", "geojson").addQueryParameter("steps", "true").build()
        return parseRoad(get(url)) ?: throw Tfl.Problem("No way found between those two places.")
    }

    fun parseRoad(text: String): Road? {
        val root = JsonParser.parseString(text).asJsonObject
        if (root.s("code") != "Ok") return null
        val r = root.getAsJsonArray("routes")?.firstOrNull()?.asJsonObject ?: return null
        val path = r.getAsJsonObject("geometry")?.getAsJsonArray("coordinates")?.map { val c = it.asJsonArray; Pt(c[1].asDouble, c[0].asDouble) }.orEmpty()
        val steps = r.getAsJsonArray("legs")?.flatMap { leg -> leg.asJsonObject.getAsJsonArray("steps")?.map { it.asJsonObject }.orEmpty() }.orEmpty()
        val words = ArrayList<String>()
        for (s in steps) {
            val m = s.getAsJsonObject("maneuver") ?: continue
            val line = step(m.s("type"), m.s("modifier"), m.get("exit")?.takeIf { !it.isJsonNull }?.asInt ?: 0, roadName(s.s("name"), s.s("ref")))
            val metres = s.get("distance")?.asDouble ?: 0.0
            words += if (metres >= 1 && m.s("type") != "arrive") line + ", then " + Maths.distance(metres) else line
        }
        return Road(r.get("duration").asDouble, r.get("distance").asDouble, path, words)
    }

    /** "High Road (A1000)", "A406", or empty. */
    fun roadName(name: String, ref: String): String = when {
        name.isNotEmpty() && ref.isNotEmpty() -> "$name ($ref)"
        name.isNotEmpty() -> name
        else -> ref
    }

    /** One turn in plain words. */
    fun step(type: String, modifier: String, exit: Int, road: String): String {
        val onto = if (road.isNotEmpty()) " onto $road" else ""
        val along = if (road.isNotEmpty()) " along $road" else ""
        val way = when (modifier) {
            "left" -> "turn left"
            "right" -> "turn right"
            "slight left" -> "bear left"
            "slight right" -> "bear right"
            "sharp left" -> "turn sharp left"
            "sharp right" -> "turn sharp right"
            "uturn" -> "make a U-turn"
            "straight" -> "go straight on"
            else -> "carry on"
        }
        val text = when (type) {
            "depart" -> "Set off$along"
            "arrive" -> "You have arrived"
            "turn" -> way + onto
            "new name", "continue" -> if (modifier == "straight" || modifier.isEmpty()) "Carry on$onto" else way + onto
            "merge" -> "Merge$onto"
            "on ramp" -> "Take the slip road$onto"
            "off ramp" -> "Take the exit$onto"
            "fork" -> (if (modifier.contains("left")) "Keep left" else if (modifier.contains("right")) "Keep right" else "Carry on") + onto
            "end of road" -> "At the end of the road, $way$onto"
            "roundabout", "rotary" -> "At the roundabout, take " + (if (exit > 0) ordinal(exit) + " exit" else "the exit") + onto
            "exit roundabout", "exit rotary" -> "Leave the roundabout$onto"
            "roundabout turn" -> "At the small roundabout, $way$onto"
            else -> way + onto
        }
        return text.replaceFirstChar { it.uppercase() }
    }

    private fun ordinal(n: Int): String = when (n) {
        1 -> "the 1st"; 2 -> "the 2nd"; 3 -> "the 3rd"; else -> "the ${n}th"
    }

    private fun JsonObject.s(k: String): String = get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
}
