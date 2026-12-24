// v2026.12.24
package art.kquinn.kuego

// London's live times and journeys from TfL's own open data (free; a free key from
// https://api-portal.tfl.gov.uk/ allows more asks a minute). Powered by TfL Open Data.

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** A stop or station near you. [kind] is "bus", "tube", "rail" or "tram". */
data class Stop(
    val id: String,
    val name: String,
    val kind: String,
    val letter: String,
    val towards: String,
    val lines: List<String>,
    val pt: Pt,
    val metres: Double,
)

/** One vehicle on its way to a stop. */
data class Arrival(
    val line: String,
    val lineId: String,
    val to: String,
    val seconds: Int,
    val platform: String,
    val mode: String,
)

/** One part of a journey. [path] is the line it takes on the map. */
data class Leg(
    val mode: String,
    val lineId: String,
    val line: String,
    val summary: String,
    val minutes: Int,
    val from: String,
    val to: String,
    val leaves: String,
    val arrives: String,
    val trouble: String,
    val stops: Int,
    val path: List<Pt>,
    val steps: List<String>,
)

data class Journey(val leaves: String, val arrives: String, val minutes: Int, val pence: Int?, val legs: List<Leg>)

/** A line's service now. [severity] 10 is good service; lower is worse. */
data class LineState(
    val id: String,
    val name: String,
    val mode: String,
    val severity: Int,
    val words: String,
    val reason: String,
) {
    /** TfL's 20 is "Service Closed": shut for the night or the day, not a fault. */
    val closed: Boolean
        get() = severity == 20

    /** Good service (10), or only notes (18, 19). */
    val good: Boolean
        get() = severity == 10 || severity == 18 || severity == 19

    /** Anything else is a problem: delays, closures, suspensions. */
    val problem: Boolean
        get() = !good && !closed
}

object Tfl {
    private const val BASE = "https://api.tfl.gov.uk"

    /** Asks TfL. Throws with plain words when TfL can't be reached or says no. Call off the main thread. */
    private fun ask(path: String, query: Map<String, String> = emptyMap()): JsonElement {
        val url =
            (BASE + path)
                .toHttpUrl()
                .newBuilder()
                .apply {
                    query.forEach { (k, v) -> addQueryParameter(k, v) }
                    if (Go.tflKey.isNotBlank()) addQueryParameter("app_key", Go.tflKey)
                }
                .build()
        val request = Request.Builder().url(url).header("User-Agent", "KueGo/" + BuildConfig.VERSION_NAME).build()
        Net.http.newCall(request).execute().use { r ->
            val body = r.body.string()
            if (r.code == 404 && body.contains("No journey found")) throw Problem("TfL found no journey for that.")
            if (r.code == 429)
                throw Problem(
                    "TfL is getting too many asks. Wait a minute, or add a free TfL key in Settings › Account."
                )
            if (!r.isSuccessful) throw Problem("TfL answered " + r.code + ".")
            return JsonParser.parseString(body)
        }
    }

    // Stops near you

    fun near(at: Pt, radius: Int = 600): List<Stop> =
        parseNear(
            ask(
                    "/StopPoint",
                    mapOf(
                        "lat" to at.lat.toString(),
                        "lon" to at.lon.toString(),
                        "radius" to radius.toString(),
                        "returnLines" to "true",
                        "stopTypes" to "NaptanMetroStation,NaptanRailStation,NaptanPublicBusCoachTram",
                    ),
                )
                .toString()
        )

    fun parseNear(text: String): List<Stop> {
        val root = JsonParser.parseString(text).asJsonObject
        return root
            .arr("stopPoints")
            .mapNotNull { e ->
                val s = e.asJsonObject
                val modes = s.arr("modes").map { it.asString }
                val type = s.str("stopType")
                val kind =
                    when {
                        type == "NaptanMetroStation" ->
                            if ("tube" in modes) "tube" else if ("dlr" in modes) "dlr" else "tube"
                        type == "NaptanRailStation" -> "rail"
                        "tram" in modes -> "tram"
                        else -> "bus"
                    }
                val towards =
                    s.arr("additionalProperties")
                        .map { it.asJsonObject }
                        .firstOrNull { it.str("key") == "Towards" }
                        ?.str("value")
                        .orEmpty()
                Stop(
                    s.str("naptanId").ifEmpty { s.str("id") },
                    tidy(s.str("commonName")),
                    kind,
                    s.str("stopLetter").let { if (it.startsWith("->")) "" else it },
                    towards,
                    s.arr("lines").map { it.asJsonObject.str("name") },
                    Pt(s.num("lat"), s.num("lon")),
                    s.num("distance"),
                )
            }
            .sortedBy { it.metres }
    }

    /** "Elephant & Castle Underground Station" reads as "Elephant & Castle". */
    fun tidy(name: String): String =
        name
            .replace(" (London) Rail Station", "")
            .replace(" Underground Station", "")
            .replace(" Rail Station", "")
            .replace(" DLR Station", "")
            .replace(" Tram Stop", "")
            .trim()

    // Live arrivals

    fun arrivals(stopId: String): List<Arrival> = parseArrivals(ask("/StopPoint/$stopId/Arrivals").toString())

    fun parseArrivals(text: String): List<Arrival> =
        JsonParser.parseString(text)
            .asJsonArray
            .map { e ->
                val a = e.asJsonObject
                Arrival(
                    a.str("lineName"),
                    a.str("lineId"),
                    tidy(a.str("destinationName")).ifEmpty { a.str("towards") },
                    a.num("timeToStation").toInt(),
                    a.str("platformName"),
                    a.str("modeName"),
                )
            }
            .sortedBy { it.seconds }

    /** Arrivals put together by line and where it is going: "234 to Archway" with its next few times. */
    fun grouped(all: List<Arrival>): List<Pair<Arrival, List<Int>>> =
        all.groupBy { it.line + "|" + it.to }
            .values
            .map { list -> list.first() to list.map { it.seconds }.sorted().take(3) }
            .sortedBy { it.second.first() }

    // Journeys

    /**
     * Journeys from [from] to [to] (each "lat,lon" or a TfL stop id). [date] "yyyyMMdd" and [time] "HHmm", with
     * [arrive] true for "arrive by". Empty date means now.
     */
    fun journeys(
        from: String,
        to: String,
        date: String = "",
        time: String = "",
        arrive: Boolean = false,
    ): List<Journey> {
        val q =
            mutableMapOf(
                "journeyPreference" to
                    listOf("leasttime", "leastinterchange", "leastwalking")[Go.prefer.coerceIn(0, 2)],
                "alternativeCycle" to "false",
                "alternativeWalking" to "true",
            )
        if (date.isNotEmpty()) {
            q["date"] = date
            q["time"] = time
            q["timeIs"] = if (arrive) "Arriving" else "Departing"
        }
        if (Go.stepFree) q["accessibilityPreference"] = "StepFreeToVehicle"
        return parseJourneys(ask("/Journey/JourneyResults/$from/to/$to", q).toString())
    }

    fun parseJourneys(text: String): List<Journey> {
        val root = JsonParser.parseString(text).asJsonObject
        return root.arr("journeys").map { e ->
            val j = e.asJsonObject
            val fare = j.obj("fare")?.get("totalCost")?.takeIf { !it.isJsonNull }?.asInt
            Journey(
                Maths.clock(j.str("startDateTime")),
                Maths.clock(j.str("arrivalDateTime")),
                j.num("duration").toInt(),
                fare?.takeIf { it > 0 },
                j.arr("legs").map { leg(it.asJsonObject) },
            )
        }
    }

    private fun leg(l: JsonObject): Leg {
        val mode = l.obj("mode")?.str("id").orEmpty()
        val option = l.arr("routeOptions").firstOrNull()?.asJsonObject
        val ident = option?.obj("lineIdentifier")
        val trouble =
            l.arr("disruptions")
                .map { it.asJsonObject }
                .filter { it.str("category") != "Information" }
                .map { it.str("description").trim() }
                .distinct()
                .joinToString("\n")
        val instruction = l.obj("instruction")
        val steps =
            instruction
                ?.arr("steps")
                ?.mapNotNull { s ->
                    val o = s.asJsonObject
                    val street = o.str("streetName").trim()
                    val turn = o.str("turnDirection")
                    val words = (turnWords(turn) + if (street.isNotEmpty()) " along $street" else "").trim()
                    val metres = o.num("distance")
                    if (metres <= 0) null else words + ", " + Maths.distance(metres)
                }
                .orEmpty()
        return Leg(
            mode = mode,
            lineId = ident?.str("id").orEmpty(),
            line = option?.str("name").orEmpty().ifEmpty { ident?.str("name").orEmpty() },
            summary = instruction?.str("summary").orEmpty(),
            minutes = l.num("duration").toInt(),
            from = tidy(l.obj("departurePoint")?.str("commonName").orEmpty()),
            to = tidy(l.obj("arrivalPoint")?.str("commonName").orEmpty()),
            leaves = Maths.clock(l.str("departureTime")),
            arrives = Maths.clock(l.str("arrivalTime")),
            trouble = if (l.get("isDisrupted")?.asBoolean == true) trouble else "",
            stops = l.obj("path")?.arr("stopPoints")?.size() ?: 0,
            path = line(l.obj("path")?.str("lineString").orEmpty()),
            steps = if (mode == "walking" || mode == "cycle") steps else emptyList(),
        )
    }

    /** TfL's path: a JSON list of [lat, lon] pairs, written as text. */
    fun line(text: String): List<Pt> = runCatching {
        JsonParser.parseString(text).asJsonArray.map {
            val p = it.asJsonArray
            Pt(p[0].asDouble, p[1].asDouble)
        }
    }
        .getOrDefault(emptyList())

    private fun turnWords(turn: String): String =
        when (turn.uppercase()) {
            "STRAIGHT" -> "Go straight on"
            "LEFT" -> "Turn left"
            "RIGHT" -> "Turn right"
            "SLIGHTLEFT" -> "Bear left"
            "SLIGHTRIGHT" -> "Bear right"
            "SHARPLEFT" -> "Turn sharp left"
            "SHARPRIGHT" -> "Turn sharp right"
            else -> "Carry on"
        }

    // Line status

    fun status(): List<LineState> =
        parseStatus(ask("/Line/Mode/tube,overground,dlr,elizabeth-line,tram/Status").toString())

    fun parseStatus(text: String): List<LineState> =
        JsonParser.parseString(text)
            .asJsonArray
            .map { e ->
                val l = e.asJsonObject
                val states = l.arr("lineStatuses").map { it.asJsonObject }
                // The worst state, with "Service Closed" (20) counted after any fault and before good service.
                val worst = states.minByOrNull {
                    val v = it.num("statusSeverity")
                    if (v == 20.0) 9.5 else v
                }
                LineState(
                    l.str("id"),
                    l.str("name"),
                    l.str("modeName"),
                    worst?.num("statusSeverity")?.toInt() ?: 10,
                    states
                        .map { it.str("statusSeverityDescription") }
                        .distinct()
                        .joinToString(", ")
                        .ifEmpty { "Good Service" },
                    states.map { it.str("reason").trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"),
                )
            }
            .sortedWith(compareBy({ !it.problem }, { it.name }))

    // Stations by name

    /** Stations whose name matches what is typed: Tube, Overground, Elizabeth line, DLR, tram and National Rail. */
    fun stations(typed: String): List<Place> =
        parseStations(
            ask(
                    "/StopPoint/Search/" + URLEncoder.encode(typed.trim(), "UTF-8").replace("+", "%20"),
                    mapOf("modes" to "tube,overground,elizabeth-line,dlr,tram,national-rail", "maxResults" to "6"),
                )
                .toString()
        )

    fun parseStations(text: String): List<Place> =
        JsonParser.parseString(text)
            .asJsonObject
            .arr("matches")
            .map { it.asJsonObject }
            .map { m ->
                val modes = m.arr("modes").map { it.asString }.filter { it != "bus" }
                Place(
                    tidy(m.str("name")),
                    "Station" +
                        (if (m.str("zone").isNotEmpty()) " · zone " + m.str("zone") else "") +
                        if (modes.isNotEmpty()) " · " + modes.joinToString(", ") { modeWord(it) } else "",
                    Pt(m.num("lat"), m.num("lon")),
                    m.str("icsId").ifEmpty { m.str("id") },
                )
            }

    /** A TfL mode in plain words. */
    fun modeWord(mode: String): String =
        when (mode) {
            "tube" -> "Tube"
            "bus" -> "Bus"
            "overground" -> "Overground"
            "elizabeth-line" -> "Elizabeth line"
            "dlr" -> "DLR"
            "tram" -> "Tram"
            "national-rail" -> "National Rail"
            "international-rail" -> "International"
            "river-bus" -> "River bus"
            "coach" -> "Coach"
            "cable-car" -> "Cable car"
            "walking" -> "Walk"
            "cycle" -> "Cycle"
            else -> mode.replaceFirstChar { it.uppercase() }
        }

    class Problem(message: String) : Exception(message)

    // Small readers that never throw on a missing field.
    private fun JsonObject.str(k: String): String = get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.num(k: String): Double = get(k)?.takeIf { it.isJsonPrimitive }?.asDouble ?: 0.0

    private fun JsonObject.arr(k: String): JsonArray = get(k)?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray()

    private fun JsonObject.obj(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
}
