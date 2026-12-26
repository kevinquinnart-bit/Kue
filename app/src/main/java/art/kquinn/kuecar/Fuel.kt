// v2026.12.25
package art.kquinn.kuecar

// Fuel prices from the government's Fuel Finder, which every UK filling station has to report to. The whole list comes
// down and is searched here, so where the phone is never leaves it. Without keys it is the file anyone may download,
// made twice a day; with a person's own free Fuel Finder keys, the live changes since.

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.Reader
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A point on the map. */
data class Pt(val lat: Double, val lon: Double)

/** A kind of fuel: its name here, and what Fuel Finder's file and its live service each call it. */
enum class FuelKind(val word: String, val file: String, val live: String) {
    PETROL("Petrol", "E10", "E10"),
    DIESEL("Diesel", "B7S", "B7_STANDARD"),
    SUPER_PETROL("Super petrol", "E5", "E5"),
    SUPER_DIESEL("Super diesel", "B7P", "B7_PREMIUM");

    val diesel: Boolean
        get() = this == DIESEL || this == SUPER_DIESEL

    val isSuper: Boolean
        get() = this == SUPER_PETROL || this == SUPER_DIESEL

    companion object {
        fun of(diesel: Boolean, isSuper: Boolean) = entries.first { it.diesel == diesel && it.isSuper == isSuper }
    }
}

/** A price in tenths of a penny a litre, and when the station set it (0 when not known). */
data class Price(val tenths: Int, val set: Long)

/** A filling station and its prices. */
data class Station(
    val id: String,
    val brand: String,
    val street: String,
    val town: String,
    val postcode: String,
    val at: Pt,
    val prices: Map<FuelKind, Price>,
) {
    /** "Boucher Road, Belfast". */
    val line: String
        get() = listOf(street, town).filter { it.isNotEmpty() }.distinct().joinToString(", ").ifEmpty { postcode }
}

/** A station that sells the fuel asked for, how far off it is and its price. */
data class Near(val station: Station, val miles: Double, val price: Price)

/** A fill-up started from a station's price. */
data class Pump(val where: String, val tenths: Int)

/** Reading Fuel Finder's answers, and the sums on them. Plain Kotlin, so the tests can check it. */
object FuelMaths {
    // Reading

    /** Goes through comma-separated text a row at a time; quoted parts may hold commas, quotes and line ends. */
    fun rows(text: Reader, onRow: (List<String>) -> Unit) {
        val row = ArrayList<String>()
        val part = StringBuilder()
        var quoted = false
        var c = text.read()
        fun endRow() {
            row += part.toString()
            part.clear()
            if (row.size > 1 || row[0].isNotBlank()) onRow(row.toList())
            row.clear()
        }
        while (c != -1) {
            val ch = c.toChar()
            c = text.read()
            when {
                quoted && ch == '"' && c == '"'.code -> {
                    part.append('"')
                    c = text.read()
                }
                ch == '"' -> quoted = !quoted
                quoted -> part.append(ch)
                ch == ',' -> {
                    row += part.toString()
                    part.clear()
                }
                ch == '\n' -> endRow()
                ch != '\r' -> part.append(ch)
            }
        }
        if (part.isNotEmpty() || row.isNotEmpty()) endRow()
    }

    /** Every open station in Fuel Finder's file. Null when it isn't that file (a changed shape, or a web page). */
    fun parseFile(text: Reader): List<Station>? {
        var at: Map<String, Int>? = null
        var wrong = false
        val found = LinkedHashMap<String, Station>()
        rows(text) { row ->
            val names = at
            if (names == null) {
                val read = row.withIndex().associate { (i, n) -> n.removePrefix("\uFEFF").trim() to i }
                at = read
                wrong = "forecourts.node_id" !in read || "forecourts.location.latitude" !in read
                return@rows
            }
            if (wrong) return@rows
            fun v(name: String) = names["forecourts.$name"]?.let { row.getOrNull(it) }.orEmpty().trim()
            if (v("temporary_closure") == "true" || v("permanent_closure") == "true") return@rows
            val set = time(names["latest_update_timestamp"]?.let { row.getOrNull(it) })
            val prices = HashMap<FuelKind, Price>()
            for (k in FuelKind.entries) tenths(v("fuel_price." + k.file))?.let { prices[k] = Price(it, set) }
            station(
                v("node_id"),
                v("brand_name"),
                v("trading_name"),
                v("location.address_line_1"),
                v("location.city"),
                v("location.postcode"),
                v("location.latitude").toDoubleOrNull(),
                v("location.longitude").toDoubleOrNull(),
                prices,
            )
                ?.let { found[it.id] = it }
        }
        return if (at == null || wrong) null else found.values.toList()
    }

    private fun station(
        id: String,
        brand: String,
        name: String,
        street: String,
        town: String,
        postcode: String,
        lat: Double?,
        lon: Double?,
        prices: Map<FuelKind, Price>,
    ): Station? {
        if (id.isEmpty() || lat == null || lon == null) return null
        val at = placed(lat, lon) ?: return null
        return Station(
            id,
            tidy(brand.ifBlank { name }).ifEmpty { "Filling station" },
            street(tidy(street), tidy(town), postcode),
            tidy(town),
            postcode.uppercase(),
            at,
            prices,
        )
    }

    /** The street without the town and postcode some stations put after it, as those are shown beside it. */
    private fun street(sent: String, town: String, postcode: String): String {
        var s = sent
        for (end in listOf(postcode, town)) if (end.isNotBlank()) {
            if (s.endsWith(end, ignoreCase = true)) s = s.dropLast(end.length).trim(' ', ',')
        }
        return s
    }

    /** A page of the live service's answer: a plain list, or a list under "data". */
    fun list(json: String): JsonArray {
        val e = JsonParser.parseString(json)
        return when {
            e.isJsonArray -> e.asJsonArray
            e.isJsonObject && e.asJsonObject.get("data")?.isJsonArray == true -> e.asJsonObject.getAsJsonArray("data")
            else -> JsonArray()
        }
    }

    private fun JsonObject.str(name: String): String =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().trim()

    /**
     * [had] with the live service's stations put in: new ones added, changed ones brought up to date with their prices
     * kept, closed ones taken out.
     */
    fun withStations(had: List<Station>, page: JsonArray): List<Station> {
        val all = LinkedHashMap<String, Station>()
        had.associateByTo(all) { it.id }
        for (e in page) {
            val o = e.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val id = o.str("node_id")
            if (o.str("temporary_closure") == "true" || o.str("permanent_closure") == "true") {
                all.remove(id)
                continue
            }
            val l = o.get("location")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            station(
                id,
                o.str("brand_name"),
                o.str("trading_name"),
                l.str("address_line_1"),
                l.str("city"),
                l.str("postcode"),
                l.str("latitude").toDoubleOrNull(),
                l.str("longitude").toDoubleOrNull(),
                all[id]?.prices ?: emptyMap(),
            )
                ?.let { all[id] = it }
        }
        return all.values.toList()
    }

    /** [had] with the live service's prices put in, each over the last one for that station and fuel. */
    fun withPrices(had: List<Station>, page: JsonArray): List<Station> {
        val new = HashMap<String, Map<FuelKind, Price>>()
        for (e in page) {
            val o = e.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val list = o.get("fuel_prices")?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
            val prices = HashMap<FuelKind, Price>()
            for (p in list) {
                val f = p.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val kind = FuelKind.entries.firstOrNull { it.live == f.str("fuel_type").uppercase() } ?: continue
                val tenths = tenths(f.str("price")) ?: continue
                prices[kind] = Price(tenths, time(f.str("price_last_updated")))
            }
            new[o.str("node_id")] = prices
        }
        return had.map { s -> new[s.id]?.let { s.copy(prices = s.prices + it) } ?: s }
    }

    /**
     * A price as sent, in tenths of a penny a litre. Stations send pence ("0139.9000"), pounds ("1.399") and tenths
     * ("1399"); anything that can't be a price a litre is left out.
     */
    fun tenths(sent: String): Int? {
        val v = sent.trim().trimStart('\'', '£').trimEnd('p', 'P').trim().toDoubleOrNull() ?: return null
        val pence =
            when {
                v < 10 -> v * 100
                v >= 1000 -> v / 10
                else -> v
            }
        return if (pence in 80.0..400.0) (pence * 10).roundToInt() else null
    }

    private val worded = Regex("""(\w{3}) (\d{1,2}) (\d{4}) (\d\d:\d\d:\d\d) GMT([+-]\d{4})""")
    private val wordedAs = DateTimeFormatter.ofPattern("MMM d yyyy HH:mm:ss Z", Locale.UK)
    private val wordedUs = DateTimeFormatter.ofPattern("MMM d yyyy HH:mm:ss Z", Locale.US)

    /** A time as sent ("Thu Jan 29 2026 16:04:28 GMT+0000 (...)" or "2026-01-29T16:04:28.000Z"), or 0. */
    fun time(sent: String?): Long {
        val t = sent.orEmpty().trim()
        if (t.isEmpty()) return 0
        worded.find(t)?.let { m ->
            val (month, day, year, clock, zone) = m.destructured
            val plain = "$month $day $year $clock $zone"
            for (f in listOf(wordedUs, wordedAs)) runCatching {
                return OffsetDateTime.parse(plain, f).toInstant().toEpochMilli()
            }
            return 0
        }
        runCatching {
            return Instant.parse(t).toEpochMilli()
        }
        runCatching {
            return OffsetDateTime.parse(t).toInstant().toEpochMilli()
        }
        return runCatching { LocalDateTime.parse(t.replace(' ', 'T')).toInstant(ZoneOffset.UTC).toEpochMilli() }
            .getOrDefault(0)
    }

    /** How the live service wants "since": UTC, with no T or Z. */
    fun since(at: Long): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(at))

    private fun inUk(lat: Double, lon: Double) = lat in 49.8..61.0 && lon in -8.7..1.9

    /**
     * The point sent, put right when its halves are swapped or its longitude has lost its minus. Null when it isn't in
     * the UK.
     */
    fun placed(lat: Double, lon: Double): Pt? =
        when {
            inUk(lat, lon) -> Pt(lat, lon)
            inUk(lon, lat) -> Pt(lon, lat)
            inUk(lat, -lon) -> Pt(lat, -lon)
            else -> null
        }

    private val initials = setOf("BP", "JET", "EG", "MFG", "UK", "SGN", "HKS", "MPK", "LPG", "PFS", "UPM", "RAF", "WH")
    private val small = setOf("and", "the", "of", "on", "upon", "under", "by", "in", "le", "la", "y")

    /** "SAINSBURY'S" as "Sainsbury's", "STOKE-ON-TRENT" as "Stoke-on-Trent"; "BP" stays. */
    fun tidy(sent: String): String {
        val words = sent.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun one(w: String, first: Boolean): String =
            when {
                w.uppercase() in initials -> w.uppercase()
                !first && w.lowercase() in small -> w.lowercase()
                w.any { it.isDigit() } -> w.uppercase()
                else -> w.lowercase().replaceFirstChar(Char::uppercase)
            }
        return words
            .mapIndexed { i, w ->
                w.split('-').mapIndexed { j, p -> one(p, i == 0 && j == 0) }.joinToString("-")
            }
            .joinToString(" ")
            .trim(',', ' ')
    }

    // Keeping: one station a line, parts between tabs

    fun write(stations: List<Station>): String = buildString {
        for (s in stations) {
            fun t(v: String) = append(v.replace('\t', ' ').replace('\n', ' ')).append('\t')
            t(s.id)
            t(s.brand)
            t(s.street)
            t(s.town)
            t(s.postcode)
            append(s.at.lat).append('\t').append(s.at.lon)
            for (k in FuelKind.entries) {
                append('\t')
                s.prices[k]?.let { append(it.tenths).append(':').append(it.set) }
            }
            append('\n')
        }
    }

    fun read(lines: Sequence<String>): List<Station> =
        lines
            .mapNotNull { line ->
                val p = line.split('\t')
                if (p.size < 7) return@mapNotNull null
                val prices = HashMap<FuelKind, Price>()
                FuelKind.entries.forEachIndexed { i, k ->
                    val (a, b) = p.getOrNull(7 + i)?.split(':')?.takeIf { it.size == 2 } ?: return@forEachIndexed
                    prices[k] = Price(a.toIntOrNull() ?: return@forEachIndexed, b.toLongOrNull() ?: 0)
                }
                Station(
                    p[0],
                    p[1],
                    p[2],
                    p[3],
                    p[4],
                    Pt(
                        p[5].toDoubleOrNull() ?: return@mapNotNull null,
                        p[6].toDoubleOrNull() ?: return@mapNotNull null,
                    ),
                    prices,
                )
            }
            .toList()

    // Finding

    /** Miles between two points in a straight line. */
    fun miles(a: Pt, b: Pt): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h =
            sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * 3958.76 * asin(sqrt(h))
    }

    /** The stations selling [kind] within [within] miles of [at]: cheapest first, or [nearest] first. */
    fun near(all: List<Station>, at: Pt, kind: FuelKind, within: Int, nearest: Boolean = false): List<Near> {
        // A degree of latitude is 69 miles: a quick look leaves out most of the country before the exact sum.
        val room = within / 69.0 + 0.01
        val found = all.mapNotNull { s ->
            val p = s.prices[kind] ?: return@mapNotNull null
            if (s.at.lat < at.lat - room || s.at.lat > at.lat + room) return@mapNotNull null
            val m = miles(at, s.at)
            if (m <= within) Near(s, m, p) else null
        }
        return if (nearest) found.sortedWith(compareBy({ it.miles }, { it.price.tenths }))
        else found.sortedWith(compareBy({ it.price.tenths }, { it.miles }))
    }

    /** What [litres] cost at a price, in pence. */
    fun cost(tenths: Int, litres: Double): Long = Math.round(tenths * litres / 10)

    /** What filling up at the cheapest saves over the nearest, in pence. 0 when they are the same one. */
    fun saves(list: List<Near>, litres: Double): Long {
        val low = list.minWithOrNull(compareBy({ it.price.tenths }, { it.miles })) ?: return 0
        val close = list.minByOrNull { it.miles } ?: return 0
        return cost(close.price.tenths - low.price.tenths, litres)
    }

    /** A usual fill for these cars: the middle one of their full fill-ups, or 40 litres. */
    fun usualFill(cars: List<Car>): Double {
        val full = cars.flatMap { it.fills }.filter { it.full && it.litres > 5 }.map { it.litres }.sorted()
        return if (full.isEmpty()) 40.0 else full[full.size / 2]
    }

    /** The fuel a car takes, from DVSA's word for it. Null when it is electric only; petrol when not known. */
    fun kindFor(car: Car): FuelKind? {
        val f = car.fuel.lowercase()
        return when {
            "diesel" in f -> FuelKind.DIESEL
            f == "electric" || f == "electricity" -> null
            else -> FuelKind.PETROL
        }
    }

    /** A full postcode typed any way ("bt7 1nn"), set out properly, or null. */
    fun postcode(typed: String): String? {
        val t = typed.uppercase().filter { it.isLetterOrDigit() }
        return if (Regex("[A-Z]{1,2}[0-9][A-Z0-9]?[0-9][A-Z]{2}").matches(t)) t.dropLast(3) + " " + t.takeLast(3)
        else null
    }

    /** The middle of the stations in a town, or in the first half of a postcode ("BT7"), as typed. */
    fun around(typed: String, all: List<Station>): Pair<String, Pt>? {
        val t = typed.trim()
        if (t.length < 2) return null
        val half = (postcode(t)?.substringBefore(' ') ?: t.uppercase()).trim()
        val byCode = all.filter { it.postcode.dropLast(3).trim() == half }
        val byTown = if (byCode.isEmpty()) all.filter { it.town.equals(t, ignoreCase = true) } else emptyList()
        val found = byCode.ifEmpty { byTown }
        if (found.isEmpty()) return null
        fun middle(v: List<Double>) = v.sorted()[v.size / 2]
        return (if (byCode.isNotEmpty()) half else byTown.first().town) to
            Pt(middle(found.map { it.at.lat }), middle(found.map { it.at.lon }))
    }

    // Words

    /** "131.9p". */
    fun shown(tenths: Int): String = (tenths / 10).toString() + "." + (tenths % 10) + "p"

    /** "0.4 miles", "12 miles". */
    fun shownMiles(m: Double): String =
        if (m < 9.95) "%.1f".format(Locale.UK, m) + " miles" else m.roundToInt().toString() + " miles"

    /** When a price was set: "today", "yesterday", "3 days ago", then the date (its year too when not this one). */
    fun setWords(set: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (set <= 0) return ""
        val day = Instant.ofEpochMilli(set).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(day, today)
        return when {
            days <= 0 -> "today"
            days == 1L -> "yesterday"
            days <= 6 -> "$days days ago"
            day.year == today.year -> Mot.nice(day.toString()).substringBeforeLast(' ')
            else -> Mot.nice(day.toString())
        }
    }

    /** When the prices were read: "18:05", "yesterday 18:05", or the date. */
    fun readWords(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(Instant.ofEpochMilli(at))
        return when (val day = setWords(at, now, zone)) {
            "today" -> clock
            "yesterday" -> "yesterday $clock"
            else -> day
        }
    }
}

/** The prices kept on the phone, bringing them up to date, and what was last asked for. */
object Fuel {
    private const val SITE = "https://www.fuel-finder.service.gov.uk"
    private const val OPEN_FILE = "$SITE/internal/v1.0.2/csv/get-latest-fuel-prices-csv"
    const val ABOUT =
        "https://www.gov.uk/guidance/access-the-latest-fuel-prices-and-forecourt-data-via-api-or-email"
    const val WRONG_PRICE = "https://www.gov.uk/guidance/report-an-error-in-fuel-prices-or-forecourt-details"

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    val REACH = listOf(5, 10, 20)

    var stations by mutableStateOf<List<Station>>(emptyList())
        private set

    /** When the prices were last read. 0 before the first time. */
    var readAt by mutableLongStateOf(0L)
        private set

    var busy by mutableStateOf(false)
        private set

    /** Why the prices couldn't be read, in words for the page. */
    var problem by mutableStateOf("")
        private set

    private var chosen by mutableStateOf<FuelKind?>(null)

    /** The fuel last chosen; until one is, what the first car takes. */
    val kind: FuelKind
        get() = chosen ?: Garage.cars.firstNotNullOfOrNull { FuelMaths.kindFor(it) } ?: FuelKind.PETROL

    var within by mutableIntStateOf(5)
        private set

    var nearest by mutableStateOf(false)
        private set

    /** Where to look: the phone's own place, or one typed. Empty name: the phone's own. */
    var spot by mutableStateOf<Pt?>(null)
        private set

    var spotName by mutableStateOf("")
        private set

    var keyed by mutableStateOf(false)
        private set

    private lateinit var app: Context
    private val one = Mutex()
    private var loaded = false
    private var triedAt = 0L

    /** Keys just put in: tried at once, however new the prices are. */
    private var untried = false

    // The file is a few megabytes: longer to answer than DVSA is given.
    private val http =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()

    private fun prefs() = app.getSharedPreferences("fuel", Context.MODE_PRIVATE)

    private fun file() = File(app.filesDir, "fuel.tsv")

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val p = prefs()
        val saved = p.getString("kind", null)
        chosen = FuelKind.entries.firstOrNull { it.name == saved }
        within = p.getInt("within", 5)
        nearest = p.getBoolean("nearest", false)
        spotName = p.getString("spotName", "").orEmpty()
        spot =
            p.getString("spot", null)
                ?.split(',')
                ?.mapNotNull { it.toDoubleOrNull() }
                ?.takeIf { it.size == 2 }
                ?.let { Pt(it[0], it[1]) }
        readAt = p.getLong("readAt", 0)
        keyed = hasKeys()
    }

    fun chooseKind(k: FuelKind) {
        chosen = k
        prefs().edit().putString("kind", k.name).apply()
    }

    fun chooseWithin(miles: Int) {
        within = miles
        prefs().edit().putInt("within", miles).apply()
    }

    fun chooseNearest(on: Boolean) {
        nearest = on
        prefs().edit().putBoolean("nearest", on).apply()
    }

    /** [name] empty: where the phone is. Kept on this phone, for the front page and KuePhone's panel. */
    fun lookFrom(name: String, at: Pt) {
        spotName = name
        spot = at
        prefs().edit().putString("spotName", name).putString("spot", "${at.lat},${at.lon}").apply()
    }

    /** What is near, as last asked. */
    fun near(): List<Near> = spot?.let { FuelMaths.near(stations, it, kind, within, nearest) } ?: emptyList()

    /** The cheapest near, for the front page and the panel. */
    fun best(): Near? = spot?.let { FuelMaths.near(stations, it, kind, within).firstOrNull() }

    // Keys

    fun hasKeys() = listOf("fuel:id", "fuel:secret").all { !Secrets.read(app, it).isNullOrEmpty() }

    fun keepKeys(id: String, secret: String) {
        Secrets.keep(app, "fuel:id", id.trim())
        Secrets.keep(app, "fuel:secret", secret.trim())
        token = null
        untried = true
        keyed = true
    }

    fun forgetKeys() {
        listOf("fuel:id", "fuel:secret").forEach { Secrets.forget(app, it) }
        token = null
        untried = false
        problem = ""
        keyed = false
    }

    // Reading

    class Problem(message: String, val code: Int = 0) : Exception(message)

    /** The prices kept from last time, put in place. */
    suspend fun load() =
        one.withLock {
            withContext(Dispatchers.IO) { loadNow() }
        }

    private fun loadNow() {
        if (loaded) return
        loaded = true
        val had = runCatching { file().bufferedReader().useLines { FuelMaths.read(it) } }.getOrDefault(emptyList())
        if (had.isEmpty()) readAt = 0
        stations = had
    }

    /**
     * Brings the prices up to date when they are due: every six hours from the file, every quarter of an hour with
     * keys. [byHand] asks again sooner, but never within five minutes, as Fuel Finder's fair use rules ask.
     */
    suspend fun refresh(byHand: Boolean = false) =
        one.withLock {
            withContext(Dispatchers.IO) {
                loadNow()
                val now = System.currentTimeMillis()
                val due = if (byHand) 5 * MINUTE else if (keyed) 15 * MINUTE else 6 * HOUR
                if (!untried && stations.isNotEmpty() && now - readAt in 0 until due) return@withContext
                if (!byHand && now - triedAt in 0 until 5 * MINUTE) return@withContext
                triedAt = now
                busy = true
                problem = ""
                try {
                    val fresh = if (keyed) live(now) else fromFile()
                    val priced = fresh.count { it.prices.isNotEmpty() }
                    if (priced < 500) throw Problem("Fuel Finder's list came back nearly empty. Try again later.")
                    file().also { f ->
                        val part = File(f.path + ".part")
                        part.writeText(FuelMaths.write(fresh))
                        if (!part.renameTo(f)) throw Problem("The prices couldn't be kept on this phone.")
                    }
                    stations = fresh
                    readAt = now
                    untried = false
                    prefs().edit().putLong("readAt", now).putBoolean("live", keyed).apply()
                    Report.note("fuel: $priced stations" + if (keyed) ", live" else "")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Problem) {
                    problem = e.message.orEmpty()
                    Report.note("fuel: $problem")
                } catch (e: Exception) {
                    problem = "Fuel Finder couldn't be reached."
                    Report.note("fuel: " + e.javaClass.simpleName + " " + e.message)
                } finally {
                    busy = false
                }
            }
        }

    private fun ask(url: String) =
        Request.Builder().url(url).header("User-Agent", "KueCar/" + BuildConfig.VERSION_NAME + " (Android)")

    private fun refused(code: Int): Problem =
        Problem(
            when (code) {
                401 -> "Fuel Finder turned the keys down. Check them in Settings › Account."
                403 -> "Fuel Finder said no. It answers the UK only, so turn off any VPN and try again."
                429 -> "Fuel Finder is busy. Try again in a few minutes."
                else -> "Fuel Finder answered $code. Try again later."
            },
            code,
        )

    /** The file anyone may download, with every station's prices, made twice a day. */
    private fun fromFile(): List<Station> =
        http.newCall(ask(OPEN_FILE).header("Accept", "text/csv, */*").build()).execute().use { r ->
            Report.note("Fuel Finder's file: " + r.code)
            if (!r.isSuccessful) throw refused(r.code)
            FuelMaths.parseFile(r.body.charStream().buffered())
                ?: throw Problem("Fuel Finder's list has changed, and this KueCar can't read it.")
        }

    private var token: Pair<String, Long>? = null

    private fun bearer(): String {
        token?.let { (t, until) -> if (System.currentTimeMillis() < until) return t }
        val body = JsonObject()
        body.addProperty("grant_type", "client_credentials")
        body.addProperty("client_id", Secrets.read(app, "fuel:id").orEmpty())
        body.addProperty("client_secret", Secrets.read(app, "fuel:secret").orEmpty())
        val req =
            ask("$SITE/api/v1/oauth/generate_access_token")
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        http.newCall(req).execute().use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) throw refused(if (r.code == 400) 401 else r.code)
            val o = JsonParser.parseString(text).asJsonObject
            val d = o.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: o
            val t = d.get("access_token")?.asString ?: throw Problem("Fuel Finder didn't answer as expected.")
            val life = d.get("expires_in")?.asLong ?: 3000
            token = t to (System.currentTimeMillis() + (life - 120) * 1000)
            return t
        }
    }

    /** Every page of a live list ([since]: only what changed after it), one at a time and no faster than allowed. */
    private suspend fun pages(what: String, since: Long?, onPage: (JsonArray) -> Unit) {
        for (n in 1..40) {
            if (n > 1) delay(PAUSE)
            val url =
                "$SITE/api/v1/$what"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("batch-number", n.toString())
                    .apply { if (since != null) addQueryParameter("effective-start-timestamp", FuelMaths.since(since)) }
                    .build()
                    .toString()
            val page = page(url, again = true) ?: return
            onPage(page)
            if (page.size() < PAGE) return
        }
    }

    /** One page, or null past the last one. A pass that ran out is asked for again, once. */
    private fun page(url: String, again: Boolean): JsonArray? {
        val req = ask(url).header("Authorization", "Bearer " + bearer()).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (r.isSuccessful) return FuelMaths.list(r.body.string())
            if (r.code !in setOf(401, 403) || !again) throw refused(r.code)
        }
        token = null
        return page(url, again = false)
    }

    /**
     * With keys: what is kept (or the file, or failing that the whole live list) with every change since put in. Older
     * than a week, it starts afresh.
     */
    private suspend fun live(now: Long): List<Station> {
        val kept = stations.takeIf { it.isNotEmpty() && now - readAt in 0 until 7 * 24 * HOUR }
        val file =
            if (kept != null) null
            else
                runCatching { fromFile() }
                    .onFailure { Report.note("fuel file: " + it.message) }
                    .getOrNull()
                    ?.takeIf { it.size > 500 }
        // The file may be half a day old when it comes down, so its changes are asked for from before then.
        val since =
            when {
                kept != null -> readAt - if (prefs().getBoolean("live", false)) MINUTE else FILE_AGE
                file != null -> now - FILE_AGE
                else -> null
            }
        var all = kept ?: file ?: emptyList()
        pages("pfs", since) { all = FuelMaths.withStations(all, it) }
        delay(PAUSE)
        pages("pfs/fuel-prices", since) { all = FuelMaths.withPrices(all, it) }
        return all
    }

    private const val FILE_AGE = 14 * HOUR

    private const val PAGE = 500

    /** Between one ask and the next: under Fuel Finder's 30 a minute. */
    private const val PAUSE = 2_100L

    /** Where a full postcode is (postcodes.io, free and open), or the middle of a town or half a postcode. */
    suspend fun find(typed: String): Pair<String, Pt>? =
        withContext(Dispatchers.IO) {
            val code = FuelMaths.postcode(typed)
            val exact = code?.let {
                runCatching {
                        val url = ("https://api.postcodes.io/postcodes/" + it.replace(" ", "")).toHttpUrl()
                        http.newCall(ask(url.toString()).build()).execute().use { r ->
                            if (!r.isSuccessful) return@use null
                            val o = JsonParser.parseString(r.body.string()).asJsonObject.getAsJsonObject("result")
                            Pt(o.get("latitude").asDouble, o.get("longitude").asDouble)
                        }
                    }
                    .getOrNull()
            }
            if (exact != null) code to exact else FuelMaths.around(typed, stations)
        }
}
