// v2026.12.31
package art.kquinn.kuecar

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where the car was left: the place, when, what was noted ("Level 3, bay 41"), and when the ticket runs out (0: never). */
data class Parked(val lat: Double, val lon: Double, val at: Long, val note: String = "", val until: Long = 0L)

/** A journey for work. [miles] in tenths, so sums come out exact. */
data class Trip(val id: String, val date: String, val tenths: Int, val what: String = "", val carId: String = "")

/** Something else the car cost: tax, insurance, tyres, parking, a wash. */
data class Cost(val id: String, val carId: String, val date: String, val kind: String, val pence: Long, val note: String = "")

/** What is kept in the glovebox: numbers to ring and to quote, what goes in the tyres and the engine, and photos. */
data class Papers(
    val carId: String,
    val insurer: String = "",
    val insurerPhone: String = "",
    val policy: String = "",
    val breakdown: String = "",
    val breakdownPhone: String = "",
    val breakdownNumber: String = "",
    val tyresFront: String = "",
    val tyresRear: String = "",
    val tyreSize: String = "",
    val oil: String = "",
    val files: List<String> = emptyList(),
)

/** What was written down after a crash. */
data class Crash(
    val id: String,
    val at: Long,
    val place: String = "",
    val carId: String = "",
    val name: String = "",
    val phone: String = "",
    val plate: String = "",
    val car: String = "",
    val insurer: String = "",
    val witness: String = "",
    val police: String = "",
    val happened: String = "",
    val photos: List<String> = emptyList(),
)

/** What an old MOT says about the next: a part it warned of, in its own words, and how many times. */
data class Watch(val part: String, val text: String, val times: Int, val last: String, val done: Boolean)

/** The sums behind the car's other pages. Plain Kotlin, so the tests can check them. */
object KitMaths {
    /** HMRC's miles for the lower rate, and pence a mile up to it and past it, for a tax year from 6 April. */
    fun rates(taxYear: Int): Pair<Int, Int> = if (taxYear >= 2026) 55 to 25 else 45 to 25

    /** The tax year a day is in, by the year it began. */
    fun taxYear(d: LocalDate): Int = if (d < LocalDate.of(d.year, 4, 6)) d.year - 1 else d.year

    /** What can be claimed for [trips] in a tax year, in pence: the higher rate for the first 10,000 miles. */
    fun claim(trips: List<Trip>, taxYear: Int, first: Int = rates(taxYear).first, after: Int = rates(taxYear).second): Pair<Int, Long> {
        val tenths = trips.filter { t -> day(t.date)?.let { taxYear(it) == taxYear } == true }.sumOf { it.tenths }
        val high = minOf(tenths, 100_000)
        return tenths to (high.toLong() * first + (tenths - high).toLong() * after) / 10
    }

    private fun day(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    /** Every time the miles were read: at an MOT, a service or the pump. The oldest first. */
    fun readings(c: Car): List<Pair<LocalDate, Int>> =
        (c.tests.map { it.date to it.miles } + c.services.map { it.date to it.miles } + c.fills.map { it.date to it.miles })
            .mapNotNull { (d, m) -> if (m == null || m <= 0) null else day(d.take(10))?.let { it to m } }
            .distinct()
            .sortedWith(compareBy({ it.first }, { it.second }))

    /** Miles a day over about the last two years, or null with nothing to go by. */
    fun aDay(c: Car): Double? {
        val r = readings(c)
        val last = r.lastOrNull() ?: return null
        val from = r.firstOrNull { it.first >= last.first.minusYears(2) && it.first < last.first.minusDays(60) } ?: r.lastOrNull { it.first < last.first.minusDays(60) } ?: return null
        val days = ChronoUnit.DAYS.between(from.first, last.first)
        val miles = last.second - from.second
        return if (days <= 0 || miles < 0) null else miles.toDouble() / days
    }

    /** What is most likely on the clock on [today]. */
    fun clock(c: Car, today: LocalDate): Int? {
        val last = readings(c).lastOrNull() ?: return null
        val each = aDay(c) ?: return null
        return last.second + (each * ChronoUnit.DAYS.between(last.first, today).coerceAtLeast(0)).roundToInt()
    }

    /** What everything has cost over the year up to [today], by kind, the most first. */
    fun year(c: Car, costs: List<Cost>, today: LocalDate): List<Pair<String, Long>> {
        val from = today.minusYears(1)
        fun inIt(d: String) = day(d.take(10))?.let { it > from && it <= today } == true
        val out = LinkedHashMap<String, Long>()
        fun add(kind: String, pence: Long) {
            if (pence > 0) out[kind] = (out[kind] ?: 0L) + pence
        }
        add("Fuel", c.fills.filter { inIt(it.date) }.sumOf { it.pence })
        add("Services and repairs", c.services.filter { inIt(it.date) }.sumOf { it.pence })
        for (x in costs) if (x.carId == c.id && inIt(x.date)) add(x.kind, x.pence)
        return out.toList().sortedByDescending { it.second }
    }

    /** Pence for each mile over the last year, when the miles can be told. */
    fun aMile(pence: Long, c: Car): Double? {
        val miles = (aDay(c) ?: return null) * 365
        return if (miles < 100) null else pence / miles
    }

    private val PARTS =
        listOf(
            "Tyres" to listOf("tyre", "tread"),
            "Brakes" to listOf("brake", "disc", "pad", "drum", "handbrake"),
            "Suspension" to listOf("suspension", "spring", "damper", "shock absorber", "arm", "bush", "anti-roll", "ball joint"),
            "Steering" to listOf("steering", "track rod", "rack"),
            "Lights" to listOf("lamp", "light", "headlamp", "indicator", "bulb", "reflector"),
            "Exhaust and engine" to listOf("exhaust", "emission", "oil leak", "engine", "catalytic"),
            "Rust" to listOf("corros", "rust", "sill", "subframe"),
            "Windscreen and wipers" to listOf("windscreen", "wiper", "washer", "glass", "mirror"),
            "Seats and belts" to listOf("seat", "belt"),
            "Bearings and shafts" to listOf("bearing", "driveshaft", "gaiter", "cv boot", "constant velocity"),
        )

    /** Which part of the car a tester's words are about. */
    fun part(text: String): String {
        val t = text.lowercase()
        return PARTS.firstOrNull { (_, w) -> w.any { Regex("\\b" + Regex.escape(it)).containsMatchIn(t) } }?.first ?: "Other"
    }

    /** A tester's words without the numbers in brackets at their end. */
    fun plain(text: String): String = text.replace(Regex("\\s*[\\[(][\\d.()a-z ]+[\\])]\\s*$"), "").trim()

    /**
     * What the last MOT passed but warned of, which is what the next one is most likely to fail: each with how many
     * MOTs running have said so, and whether a service since then sounds as if it was put right. The worst first.
     */
    fun watch(c: Car): List<Watch> {
        val tests = c.tests.filter { it.date.isNotEmpty() }.sortedByDescending { it.date }
        val last = tests.firstOrNull { it.passed } ?: return emptyList()
        val out = ArrayList<Watch>()
        for ((part, list) in last.defects.filter { it.type == "ADVISORY" || it.type == "MINOR" }.groupBy { part(it.text) }) {
            // MOTs before it, one after another, that warned of the same part.
            var times = 1
            for (t in tests.filter { it.date < last.date && it.passed }) {
                if (t.defects.any { part(it.text) == part }) times++ else break
            }
            val words = PARTS.firstOrNull { it.first == part }?.second.orEmpty()
            val done = c.services.any { s -> s.date > last.date.take(10) && words.any { it in s.jobs.lowercase() } }
            out += Watch(part, list.map { plain(it.text) }.distinct().joinToString("\n"), times, last.date.take(10), done)
        }
        return out.sortedWith(compareBy({ it.done }, { it.part == "Other" }, { -it.times }))
    }

    /** Whether a car most likely meets the clean air rule: petrol from 2006, diesel from September 2015. */
    fun clean(fuel: String, firstUsed: String): Boolean? {
        val f = fuel.lowercase()
        if (f.startsWith("electric") || "hydrogen" in f) return true
        val d = day(firstUsed.take(10)) ?: return null
        return when {
            "diesel" in f || "heavy oil" in f -> d >= LocalDate.of(2015, 9, 1)
            "petrol" in f || "hybrid" in f -> d >= LocalDate.of(2006, 1, 1)
            else -> null
        }
    }

    /** From one place to another: how far in metres, and which way in degrees from north. */
    fun way(lat: Double, lon: Double, toLat: Double, toLon: Double): Pair<Double, Double> {
        val metres = FuelMaths.miles(Pt(lat, lon), Pt(toLat, toLon)) * 1609.344
        val a = Math.toRadians(lat)
        val b = Math.toRadians(toLat)
        val d = Math.toRadians(toLon - lon)
        val turn = Math.toDegrees(atan2(sin(d) * cos(b), cos(a) * sin(b) - sin(a) * cos(b) * cos(d)))
        return metres to (turn + 360) % 360
    }

    /** "80 m", "1.2 miles"; and how long it takes to walk. */
    fun walk(metres: Double): String =
        (if (metres < 400) "${(metres / 10).roundToInt() * 10} m" else "%.1f miles".format(metres / 1609.344)) +
            ", " + (metres / 80).roundToInt().coerceAtLeast(1) + " min walk"

    /** The journeys as a table any spreadsheet opens. */
    fun table(trips: List<Trip>, first: (Trip) -> String): String =
        "Date,Miles,What for,Car\n" +
            trips.sortedBy { it.date }.joinToString("\n") { t ->
                listOf(t.date, "%.1f".format(t.tenths / 10.0), t.what, first(t)).joinToString(",") { w ->
                    if (w.any { it in ",\"\n" }) "\"" + w.replace("\"", "\"\"") + "\"" else w
                }
            } + "\n"

    /** Everything known about a car, to show whoever is buying it. */
    fun story(c: Car, costs: List<Cost>, today: LocalDate): String {
        val out = ArrayList<String>()
        out += Mot.shown(c.plate) + "  " + listOf(c.make, c.model).filter { it.isNotBlank() }.joinToString(" ")
        out += listOf(c.colour, c.fuel, c.firstUsed.takeIf { it.isNotBlank() }?.let { "first used " + Mot.nice(it) }.orEmpty()).filter { it.isNotBlank() }.joinToString(", ")
        readings(c).lastOrNull()?.let { out += "%,d miles on %s".format(it.second, Mot.nice(it.first.toString())) }
        if (c.motDue.isNotEmpty()) out += "MOT until " + Mot.nice(c.motDue)
        out += if (Mot.drops(c.tests).isEmpty()) "Mileage has only ever gone up" else "The mileage went down between MOTs"
        Sums.mpg(c.fills)?.let { out += "%.1f miles a gallon, measured at the pump".format(it) }
        if (c.tests.isNotEmpty()) {
            out += "\nMOTs"
            for (t in c.tests) out += Mot.nice(t.date.take(10)) + ": " + (if (t.passed) "passed" else "failed") + (t.miles?.let { ", %,d miles".format(it) } ?: "") + (if (t.defects.isEmpty()) ", nothing noted" else t.defects.joinToString("") { "\n  " + plain(it.text) })
        }
        if (c.services.isNotEmpty()) {
            out += "\nServices"
            for (s in c.services.sortedByDescending { it.date }) out += Mot.nice(s.date) + listOf(s.garage, s.miles?.let { "%,d miles".format(it) }.orEmpty(), s.jobs).filter { it.isNotBlank() }.joinToString("") { ", $it" }
        }
        return out.filter { it.isNotBlank() }.joinToString("\n") + "\n\nPut together by KueCar on " + Mot.nice(today.toString())
    }
}

/** What the car's other pages keep, on this phone. */
object Kit {
    var parked by mutableStateOf<Parked?>(null)
        private set

    var trips by mutableStateOf<List<Trip>>(emptyList())
        private set

    var costs by mutableStateOf<List<Cost>>(emptyList())
        private set

    var papers by mutableStateOf<List<Papers>>(emptyList())
        private set

    var crashes by mutableStateOf<List<Crash>>(emptyList())
        private set

    /** Pence a mile, when the employer pays something other than HMRC's rate; 0 for HMRC's. */
    var rate by mutableStateOf(0)
        private set

    /** The car's own Bluetooth, by its address: when the phone leaves it, the car has most likely been parked. */
    var radio by mutableStateOf("")
        private set

    private class Kept(
        val parked: Parked?,
        val trips: List<Trip>?,
        val costs: List<Cost>?,
        val papers: List<Papers>?,
        val crashes: List<Crash>?,
        val rate: Int?,
        val radio: String?,
    )

    private val gson = Gson()
    private lateinit var app: Context

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val k =
            runCatching { gson.fromJson(prefs().getString("kept", "{}"), Kept::class.java) }
                .onFailure { Report.note("couldn't read the glovebox: " + it.message) }
                .getOrNull() ?: return
        parked = k.parked
        trips = k.trips.orEmpty()
        costs = k.costs.orEmpty()
        papers = k.papers.orEmpty()
        crashes = k.crashes.orEmpty()
        rate = k.rate ?: 0
        radio = k.radio.orEmpty()
    }

    private fun prefs() = app.getSharedPreferences("kit", Context.MODE_PRIVATE)

    private fun save() = prefs().edit().putString("kept", gson.toJson(Kept(parked, trips, costs, papers, crashes, rate, radio))).apply()

    fun park(to: Parked?) {
        parked = to
        save()
        ParkAlarm.set(app, to)
    }

    fun putTrip(t: Trip) {
        trips = trips.filter { it.id != t.id } + t
        save()
    }

    fun dropTrip(id: String) {
        trips = trips.filter { it.id != id }
        save()
    }

    fun chooseRate(p: Int) {
        rate = p
        save()
    }

    fun chooseRadio(address: String) {
        radio = address
        save()
    }

    fun putCost(c: Cost) {
        costs = costs.filter { it.id != c.id } + c
        save()
    }

    fun dropCost(id: String) {
        costs = costs.filter { it.id != id }
        save()
    }

    fun papersOf(carId: String) = papers.firstOrNull { it.carId == carId } ?: Papers(carId)

    fun putPapers(p: Papers) {
        papers = papers.filter { it.carId != p.carId } + p
        save()
    }

    fun putCrash(c: Crash) {
        crashes = crashes.filter { it.id != c.id } + c
        save()
    }

    fun dropCrash(id: String) {
        crashes.firstOrNull { it.id == id }?.photos?.forEach { file(it).delete() }
        crashes = crashes.filter { it.id != id }
        save()
    }

    /** A photo or file kept with the car's things, by its name. */
    fun file(name: String): File = File(File(app.filesDir, "kept").apply { mkdirs() }, name)
}
