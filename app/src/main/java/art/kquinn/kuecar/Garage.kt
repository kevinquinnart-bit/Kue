// v2026.12.25
package art.kquinn.kuecar

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.math.RoundingMode
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** A service or repair. Money in pence, so sums come out exact. */
data class Service(
    val id: String,
    val date: String,
    val garage: String = "",
    val miles: Int? = null,
    val pence: Long = 0,
    val jobs: String = "",
)

/**
 * A fill-up (or a charge). [full]: the tank filled to the top, so miles per gallon can be worked out from it. [where]:
 * the station, when it was started from its price (null on older ones).
 */
data class Fill(
    val id: String,
    val date: String,
    val litres: Double = 0.0,
    val pence: Long = 0,
    val miles: Int? = null,
    val full: Boolean = true,
    val where: String? = null,
)

/**
 * One car. [motDue] is DVSA's when known, else typed; [motTyped] marks a typed one, so a later DVSA answer replaces it.
 * Dates are "yyyy-mm-dd"; empty means not set.
 */
data class Car(
    val id: String,
    val plate: String,
    val name: String = "",
    val make: String = "",
    val model: String = "",
    val colour: String = "",
    val fuel: String = "",
    val engine: String = "",
    val firstUsed: String = "",
    val recall: Boolean = false,
    val motDue: String = "",
    val motTyped: Boolean = false,
    val taxDue: String = "",
    val insuranceDue: String = "",
    val serviceDue: String = "",
    val tests: List<MotTest> = emptyList(),
    val services: List<Service> = emptyList(),
    val fills: List<Fill> = emptyList(),
    val checked: Long = 0,
) {
    val title: String
        get() = name.ifBlank {
            listOf(make, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { Mot.shown(plate) }
        }
}

/** Something due on a car, for the front page and the reminders. */
data class Due(val carId: String, val what: String, val day: String)

/** Money and miles sums, plain Kotlin so the tests can check them. */
object Sums {
    /** "£1,234.50". */
    fun money(pence: Long): String = "£" + "%,.2f".format(pence / 100.0)

    /** Typed money ("45", "45.5", "£1,045.50") to pence. */
    fun pence(typed: String): Long? {
        val t = typed.replace("£", "").replace(",", "").trim()
        if (t.isEmpty()) return 0
        return t.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
    }

    /** UK gallons are 4.54609 litres. */
    const val LITRES_PER_GALLON = 4.54609

    /**
     * Miles per gallon from full fill to full fill: the miles between two full tanks over the litres put in after the
     * first (partial fills in between count towards the litres). Null until there are two full fills with mileages.
     */
    fun mpg(fills: List<Fill>): Double? {
        val sorted = fills.filter { it.miles != null }.sortedWith(compareBy({ it.date }, { it.miles }))
        val fulls = sorted.withIndex().filter { it.value.full }
        if (fulls.size < 2) return null
        val first = fulls.first()
        val last = fulls.last()
        val miles = last.value.miles!! - first.value.miles!!
        val litres = sorted.subList(first.index + 1, last.index + 1).sumOf { it.litres }
        if (miles <= 0 || litres <= 0) return null
        return miles / (litres / LITRES_PER_GALLON)
    }

    /** Everything spent on a car in [year] (or ever, when null), services and fuel. */
    fun spent(car: Car, year: Int? = null): Long {
        fun inYear(day: String) = year == null || day.startsWith(year.toString())
        return car.services.filter { inYear(it.date) }.sumOf { it.pence } +
            car.fills.filter { inYear(it.date) }.sumOf { it.pence }
    }

    /** What is due on each car, soonest first: MOT, tax, insurance, service. */
    fun dues(cars: List<Car>): List<Due> =
        cars
            .flatMap { c ->
                listOfNotNull(
                    c.motDue.takeIf { it.isNotEmpty() }?.let { Due(c.id, "MOT", it) },
                    c.taxDue.takeIf { it.isNotEmpty() }?.let { Due(c.id, "Tax", it) },
                    c.insuranceDue.takeIf { it.isNotEmpty() }?.let { Due(c.id, "Insurance", it) },
                    c.serviceDue.takeIf { it.isNotEmpty() }?.let { Due(c.id, "Service", it) },
                )
            }
            .sortedBy { it.day }

    /** The reminder days before a due date: a month, two weeks, the day before, and the day itself. */
    val remindAt = listOf(30L, 14L, 1L, 0L)

    /** What to remind about [today]: dues exactly one of [remindAt] days away. */
    fun remindToday(cars: List<Car>, today: LocalDate): List<Due> =
        dues(cars).filter { d -> Mot.daysTo(d.day, today) in remindAt }
}

/** The cars, kept on the phone, and DVSA. */
object Garage {
    val cars = mutableStateListOf<Car>()
    var told by mutableStateOf("")
    /** Whole-app switch, on to start: reminders before MOT, tax, insurance and service are due. */
    var remind by mutableStateOf(true)
        private set

    private val gson = Gson()
    private lateinit var app: Context
    private val http =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    fun ready() = ::app.isInitialized

    fun init(context: Context) {
        app = context.applicationContext
        remind = prefs().getBoolean("remind", true)
        if (cars.isEmpty()) cars.addAll(load(context))
    }

    private fun prefs() = app.getSharedPreferences("garage", Context.MODE_PRIVATE)

    fun load(context: Context): List<Car> = runCatching {
        val text =
            context.applicationContext.getSharedPreferences("garage", Context.MODE_PRIVATE).getString("cars", null)
                ?: return emptyList()
        val list: List<Car?> = gson.fromJson(text, object : TypeToken<List<Car>>() {}.type) ?: emptyList()
        // Anything missing from an older save comes back as its default.
        list.filterNotNull().map { c ->
            val t: List<MotTest>? = c.tests
            val s: List<Service>? = c.services
            val f: List<Fill>? = c.fills
            c.copy(tests = t ?: emptyList(), services = s ?: emptyList(), fills = f ?: emptyList())
        }
    }
        .getOrElse {
            Report.note("couldn't read the cars: " + it.message)
            emptyList()
        }

    fun save() = prefs().edit().putString("cars", gson.toJson(cars.toList())).apply()

    fun chooseRemind(on: Boolean) {
        remind = on
        prefs().edit().putBoolean("remind", on).apply()
    }

    fun car(id: String) = cars.firstOrNull { it.id == id }

    fun change(id: String, how: (Car) -> Car) {
        val i = cars.indexOfFirst { it.id == id }
        if (i >= 0) {
            cars[i] = how(cars[i])
            save()
        }
    }

    fun add(car: Car) {
        cars.add(car)
        save()
    }

    fun remove(id: String) {
        cars.removeAll { it.id == id }
        save()
    }

    fun newId(): String = UUID.randomUUID().toString()

    // DVSA

    fun hasKeys(): Boolean = listOf("dvsa:id", "dvsa:secret", "dvsa:key").all { !Secrets.read(app, it).isNullOrEmpty() }

    fun keepKeys(clientId: String, secret: String, key: String) {
        Secrets.keep(app, "dvsa:id", clientId.trim())
        Secrets.keep(app, "dvsa:secret", secret.trim())
        Secrets.keep(app, "dvsa:key", key.trim())
        token = null
    }

    fun forgetKeys() {
        listOf("dvsa:id", "dvsa:secret", "dvsa:key").forEach { Secrets.forget(app, it) }
        token = null
    }

    private var token: Pair<String, Long>? = null

    private fun bearer(): String {
        token?.let { (t, until) -> if (System.currentTimeMillis() < until) return t }
        val body =
            FormBody.Builder()
                .add("grant_type", "client_credentials")
                .add("client_id", Secrets.read(app, "dvsa:id").orEmpty())
                .add("client_secret", Secrets.read(app, "dvsa:secret").orEmpty())
                .add("scope", Mot.SCOPE)
                .build()
        http.newCall(Request.Builder().url(Mot.TOKEN_URL).post(body).build()).execute().use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) throw Problem("DVSA turned the client ID or secret down (" + r.code + ").")
            val o = JsonParser.parseString(text).asJsonObject
            val t = o.get("access_token").asString
            val life = o.get("expires_in")?.asLong ?: 3000
            token = t to (System.currentTimeMillis() + (life - 120) * 1000)
            return t
        }
    }

    class Problem(message: String) : Exception(message)

    /** Asks DVSA about a plate. Null when DVSA has no such vehicle. */
    suspend fun lookUp(plate: String): Vehicle? =
        withContext(Dispatchers.IO) {
            if (!hasKeys()) throw Problem("Add the DVSA keys in Settings › Account first.")
            val p = Mot.plate(plate)
            val req =
                Request.Builder()
                    .url(Mot.BASE + p)
                    .header("Authorization", "Bearer " + bearer())
                    .header("X-API-Key", Secrets.read(app, "dvsa:key").orEmpty())
                    .header("Accept", "application/json")
                    .build()
            http.newCall(req).execute().use { r ->
                val text = r.body.string()
                Report.note("DVSA $p: " + r.code)
                when {
                    r.code == 404 -> null
                    r.code == 401 || r.code == 403 -> {
                        token = null
                        throw Problem("DVSA turned the API key down. Check it in Settings › Account.")
                    }
                    r.code == 429 -> throw Problem("DVSA is busy. Try again in a minute.")
                    !r.isSuccessful -> throw Problem("DVSA answered " + r.code + ".")
                    else -> Mot.parse(text)
                }
            }
        }

    /** Fills a car in from DVSA: make, model, MOT history and the MOT due date (a typed one is replaced). */
    fun withVehicle(c: Car, v: Vehicle): Car =
        c.copy(
            make = v.make.ifBlank { c.make },
            model = v.model.ifBlank { c.model },
            colour = v.colour.ifBlank { c.colour },
            fuel = v.fuel.ifBlank { c.fuel },
            engine = v.engine.ifBlank { c.engine },
            firstUsed = v.firstUsed.ifBlank { c.firstUsed },
            recall = v.recall,
            tests = v.tests,
            motDue = Mot.due(v) ?: c.motDue,
            motTyped = Mot.due(v) == null && c.motTyped,
            checked = System.currentTimeMillis(),
        )

    /** Asks DVSA again about every car (opening KueCar, at most once a day each). */
    suspend fun refreshAll(force: Boolean = false) {
        if (!hasKeys()) return
        for (c in cars.toList()) {
            if (!force && System.currentTimeMillis() - c.checked < 20 * 3600_000L) continue
            runCatching { lookUp(c.plate) }
                .onSuccess { v -> if (v != null) withContext(Dispatchers.Main) { change(c.id) { withVehicle(it, v) } } }
                .onFailure { Report.note("refresh ${c.plate}: " + it.message) }
        }
    }
}
