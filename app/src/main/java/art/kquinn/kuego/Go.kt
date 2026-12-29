// v2026.12.29
package art.kquinn.kuego

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLDecoder
import java.util.Locale

/** A point on the map. */
data class Pt(val lat: Double, val lon: Double) {
    /** As TfL and the links want it: "51.5072,-0.1276". */
    fun text(): String = "%.6f,%.6f".format(Locale.UK, lat, lon)
}

/**
 * A place a person picks: a name, a short line under it (street, area), where it is, and the TfL stop or station when
 * it is one. [here] is "Where you are", worked out at the moment it is used.
 */
data class Place(val name: String, val line: String, val pt: Pt?, val stop: String = "", val here: Boolean = false) {
    fun json(): JsonObject =
        JsonObject().apply {
            addProperty("name", name)
            addProperty("line", line)
            addProperty("stop", stop)
            pt?.let {
                addProperty("lat", it.lat)
                addProperty("lon", it.lon)
            }
        }

    companion object {
        val Here = Place("Where you are", "Your phone's location", null, here = true)

        fun from(o: JsonObject): Place? = runCatching {
            Place(
                o.get("name").asString,
                o.get("line")?.asString.orEmpty(),
                if (o.has("lat")) Pt(o.get("lat").asDouble, o.get("lon").asDouble) else null,
                o.get("stop")?.asString.orEmpty(),
            )
        }
            .getOrNull()
    }
}

/** A place sent by another app as a map link ("geo:54.59,-5.93?q=54.59,-5.93(Sainsbury's)"). */
object Link {
    private val point = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*(?:\((.*)\))?\s*$""")

    /**
     * The place in a link's part after "geo:", as sent. With no point in it, the words to look for are its name and the
     * point is null. Null when there is nothing to go on.
     */
    fun place(link: String): Place? {
        val q = link.substringAfter('?', "").split('&').firstOrNull { it.startsWith("q=") }?.drop(2).orEmpty()
        val words = runCatching { URLDecoder.decode(q, "UTF-8") }.getOrDefault(q).trim()
        val byWords = words.takeIf { it.isNotEmpty() }?.let { Place(it, "", null) }
        val sent = point.find(words)
        val (lat, lon, named) =
            (sent ?: point.find(link.substringBefore('?').substringBefore(';')))?.destructured ?: return byWords
        val at = Pt(lat.toDouble(), lon.toDouble())
        if (at.lat !in -90.0..90.0 || at.lon !in -180.0..180.0) return null
        // "0,0" is a link's way of saying it has no point of its own, only words.
        if (at.lat == 0.0 && at.lon == 0.0) return if (sent == null) byWords else null
        val name = named.ifBlank { if (sent == null) words else "" }
        return Place(
            name.substringBefore(',').trim().ifEmpty { "The place you chose" },
            name.substringAfter(',', "").trim(),
            at,
        )
    }
}

/** How a journey is made. */
enum class How(val word: String) {
    TRANSPORT("Transport"),
    WALK("Walk"),
    DRIVE("Drive"),
    CYCLE("Cycle"),
    CAB("Cab"),
}

/** What KueGo keeps on this phone: settings, home, saved places, recent places. */
object Go {
    /** A short line saying what was just done, shown for a few seconds. */
    var told by mutableStateOf("")

    /** A place another app has asked for directions to, until the planner has it. */
    var asked by mutableStateOf<Place?>(null)

    /** Whole-app switch, on to start: live times keep themselves up to date while they are on screen. */
    var fresh by mutableStateOf(true)
        private set

    /** Whole-app switch, on to start: a new journey starts from where you are. */
    var startHere by mutableStateOf(true)
        private set

    /**
     * Whole-app switch, on to start: London's map and the line maps kept on the phone for when there's no signal (Wi-Fi
     * only).
     */
    var offline by mutableStateOf(true)
        private set

    /** Close in, the map leans back and the buildings stand up. */
    var solid by mutableStateOf(true)
        private set

    /** Map look: 0 dark, 1 light, 2 plain; -1 until one is chosen. */
    private var mapLook by mutableStateOf(-1)

    /** The map look showing: the one chosen, or else the one that goes with the theme. */
    val mapShown: Int
        get() = if (mapLook in 0..2) mapLook else if (KueSettings.light) 1 else 0

    /** TfL's journey choice: 0 quickest, 1 fewest changes, 2 least walking. */
    var prefer by mutableStateOf(0)
        private set

    /** Step-free journeys only (TfL). */
    var stepFree by mutableStateOf(false)
        private set

    /** The person's own free TfL key (Settings › Account). Empty works too, with fewer asks a minute. */
    var tflKey by mutableStateOf("")
        private set

    var home by mutableStateOf<Place?>(null)
        private set

    var saved by mutableStateOf<List<Place>>(emptyList())
        private set

    var recent by mutableStateOf<List<Place>>(emptyList())
        private set

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
        val p = prefs()
        fresh = p.getBoolean("fresh", true)
        startHere = p.getBoolean("startHere", true)
        mapLook = p.getInt("mapLook", -1)
        offline = p.getBoolean("offline", true)
        solid = p.getBoolean("solid", true)
        prefer = p.getInt("prefer", 0)
        stepFree = p.getBoolean("stepFree", false)
        tflKey = keys().getString("tfl", "").orEmpty()
        home =
            p.getString("home", null)?.let {
                runCatching { Place.from(JsonParser.parseString(it).asJsonObject) }.getOrNull()
            }
        saved = list(p.getString("saved", null))
        recent = list(p.getString("recent", null))
    }

    fun prefs() = app.getSharedPreferences("go", Context.MODE_PRIVATE)

    /** Keys for outside services, kept apart and not backed up (as KueCar keeps its DVSA keys). */
    private fun keys() = app.getSharedPreferences("go-keys", Context.MODE_PRIVATE)

    private fun list(text: String?): List<Place> = runCatching {
        JsonParser.parseString(text ?: "[]").asJsonArray.mapNotNull { Place.from(it.asJsonObject) }
    }
        .getOrDefault(emptyList())

    private fun write(key: String, places: List<Place>) =
        prefs().edit().putString(key, JsonArray().apply { places.forEach { add(it.json()) } }.toString()).apply()

    fun chooseFresh(on: Boolean) {
        fresh = on
        prefs().edit().putBoolean("fresh", on).apply()
    }

    fun chooseStartHere(on: Boolean) {
        startHere = on
        prefs().edit().putBoolean("startHere", on).apply()
    }

    fun chooseSolid(on: Boolean) {
        solid = on
        prefs().edit().putBoolean("solid", on).apply()
    }

    fun chooseOffline(on: Boolean) {
        offline = on
        prefs().edit().putBoolean("offline", on).apply()
    }

    fun chooseMapLook(i: Int) {
        mapLook = i
        prefs().edit().putInt("mapLook", i).apply()
    }

    fun choosePrefer(i: Int) {
        prefer = i
        prefs().edit().putInt("prefer", i).apply()
    }

    fun chooseStepFree(on: Boolean) {
        stepFree = on
        prefs().edit().putBoolean("stepFree", on).apply()
    }

    fun chooseTflKey(key: String) {
        tflKey = key.trim()
        keys().edit().putString("tfl", tflKey).apply()
    }

    fun chooseHome(place: Place?) {
        home = place?.copy(here = false)
        if (place == null) prefs().edit().remove("home").apply()
        else prefs().edit().putString("home", place.json().toString()).apply()
    }

    fun isSaved(p: Place) = saved.any { same(it, p) }

    fun flipSaved(p: Place) {
        saved = if (isSaved(p)) saved.filterNot { same(it, p) } else listOf(p) + saved
        write("saved", saved)
    }

    /** A place gone to: kept at the top of the recent list, the last 12. */
    fun remember(p: Place) {
        if (p.here || p.pt == null) return
        recent = (listOf(p) + recent.filterNot { same(it, p) }).take(12)
        write("recent", recent)
    }

    fun forgetRecent() {
        recent = emptyList()
        prefs().edit().remove("recent").apply()
    }

    /** The same place: same name and within about 30 metres. */
    fun same(a: Place, b: Place): Boolean =
        a.name == b.name && a.pt != null && b.pt != null && Maths.metres(a.pt, b.pt) < 30.0
}
