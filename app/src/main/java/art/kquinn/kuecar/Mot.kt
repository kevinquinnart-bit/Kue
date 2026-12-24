// v2026.12.24
package art.kquinn.kuecar

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * One MOT test, as DVSA records it. [miles] is null when the mileage wasn't read (or was in kilometres and unknown).
 */
data class MotTest(
    val date: String,
    val passed: Boolean,
    val expiry: String?,
    val miles: Int?,
    val number: String,
    val defects: List<Defect>,
)

/** A failure, advisory or other note on a test. [type]: ADVISORY, FAIL, MAJOR, MINOR, DANGEROUS, PRS and others. */
data class Defect(val text: String, val type: String, val dangerous: Boolean)

/** What DVSA knows about a vehicle. [firstMotDue] is set for a new vehicle that hasn't had its first MOT yet. */
data class Vehicle(
    val plate: String,
    val make: String,
    val model: String,
    val colour: String,
    val fuel: String,
    val engine: String,
    val firstUsed: String,
    val recall: Boolean,
    val firstMotDue: String?,
    val tests: List<MotTest>,
)

/**
 * DVSA's MOT history service (free; registered for at documentation.history.mot.api.gov.uk). Signing in is with the
 * client ID and secret DVSA sends (a token from Microsoft, good for about an hour), and every call also carries the API
 * key. The key is taken away by DVSA after 90 days unused.
 */
object Mot {
    const val BASE = "https://history.mot.api.gov.uk/v1/trade/vehicles/registration/"
    const val TOKEN_URL = "https://login.microsoftonline.com/a455b827-244f-4c97-b5b4-ce5d13b4d00c/oauth2/v2.0/token"
    const val SCOPE = "https://tapi.dvsa.gov.uk/.default"

    /** A number plate as DVSA wants it: capitals, no spaces. */
    fun plate(typed: String): String = typed.uppercase().filter { it.isLetterOrDigit() }

    /** A plate set out as it is on the car where the shape is a standard one ("AB12CDE" to "AB12 CDE"). */
    fun shown(plate: String): String {
        val p = plate(plate)
        return if (Regex("[A-Z]{2}[0-9]{2}[A-Z]{3}").matches(p)) p.substring(0, 4) + " " + p.substring(4) else p
    }

    private fun JsonObject.str(name: String): String =
        get(name)?.takeIf { !it.isJsonNull }?.let { if (it.isJsonPrimitive) it.asString else it.toString() }.orEmpty()

    private fun JsonObject.bool(name: String): Boolean =
        get(name)
            ?.takeIf { !it.isJsonNull }
            ?.let {
                if (it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) it.asBoolean
                else it.asString.equals("true", true) || it.asString.equals("yes", true)
            } ?: false

    /** DVSA's answer for one vehicle, read leniently: numbers sometimes come as words, dates with or without times. */
    fun parse(json: String): Vehicle {
        val o = JsonParser.parseString(json).asJsonObject
        val tests =
            (o.get("motTests")?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray())
                .mapNotNull { e: JsonElement ->
                    val t = e.asJsonObject
                    val unit = t.str("odometerUnit").lowercase()
                    val reading = t.str("odometerValue").filter { it.isDigit() }.toIntOrNull()
                    val miles =
                        when {
                            reading == null ||
                                t.str("odometerResultType").let { it.isNotEmpty() && !it.equals("READ", true) } -> null
                            unit.startsWith("k") -> (reading / 1.609344).toInt()
                            else -> reading
                        }
                    val defects =
                        (t.get("defects")?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray()).map { d ->
                            val dj = d.asJsonObject
                            Defect(dj.str("text"), dj.str("type").uppercase(), dj.bool("dangerous"))
                        }
                    MotTest(
                        date = day(t.str("completedDate")),
                        passed = t.str("testResult").uppercase().startsWith("PASS"),
                        expiry = day(t.str("expiryDate")).ifEmpty { null },
                        miles = miles,
                        number = t.str("motTestNumber"),
                        defects = defects,
                    )
                }
                .sortedByDescending { it.date }
        return Vehicle(
            plate = plate(o.str("registration")),
            make = o.str("make").lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) },
            model =
                o.str("model").split(' ').joinToString(" ") { w ->
                    if (w.any { it.isDigit() } || w.length <= 3) w else w.lowercase().replaceFirstChar(Char::uppercase)
                },
            colour = o.str("primaryColour").lowercase().replaceFirstChar(Char::uppercase),
            fuel = o.str("fuelType").lowercase().replaceFirstChar(Char::uppercase),
            engine = o.str("engineSize"),
            firstUsed = day(o.str("firstUsedDate").ifEmpty { o.str("registrationDate") }),
            recall = o.str("hasOutstandingRecall").equals("Yes", true) || o.bool("hasOutstandingRecall"),
            firstMotDue = day(o.str("motTestDueDate")).ifEmpty { null },
            tests = tests,
        )
    }

    /** "2024-05-20T11:28:34.000Z" or "2024.05.20 11:28:34" or "2024-05-20" to "2024-05-20". */
    fun day(text: String): String {
        val t = text.trim()
        if (t.length < 10) return ""
        val d = t.substring(0, 10).replace('.', '-')
        return runCatching { LocalDate.parse(d).toString() }.getOrDefault("")
    }

    /** When the MOT runs out: the newest pass's expiry, or the first MOT date for a new car. */
    fun due(v: Vehicle): String? =
        v.tests.filter { it.passed && it.expiry != null }.maxByOrNull { it.expiry!! }?.expiry ?: v.firstMotDue

    /** Mileage that went down from one test to the next (a clocked car, or a mistake at a test): (earlier, later). */
    fun drops(tests: List<MotTest>): List<Pair<MotTest, MotTest>> =
        tests.filter { it.miles != null }.sortedBy { it.date }.zipWithNext().filter { (a, b) -> b.miles!! < a.miles!! }

    /** Miles a year, from the first and last readings (null with under a year between them). */
    fun milesAYear(tests: List<MotTest>): Int? {
        val read = tests.filter { it.miles != null }.sortedBy { it.date }
        if (read.size < 2) return null
        val days =
            ChronoUnit.DAYS.between(
                LocalDate.parse(read.first().date),
                LocalDate.parse(read.last().date),
            )
        val miles = read.last().miles!! - read.first().miles!!
        if (days < 365 || miles < 0) return null
        return (miles * 365.0 / days).toInt()
    }

    private val nice = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

    fun nice(day: String?): String = day?.let { runCatching { LocalDate.parse(it).format(nice) }.getOrNull() } ?: ""

    /** Days from [today] to [day] (negative once it has passed). */
    fun daysTo(day: String?, today: LocalDate = LocalDate.now()): Long? = day?.let {
        runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(it)) }.getOrNull()
    }

    /** "in 80 days", "tomorrow", "today", "3 days ago". */
    fun inWords(days: Long?): String =
        when {
            days == null -> ""
            days == 0L -> "today"
            days == 1L -> "tomorrow"
            days > 1 -> "in $days days"
            days == -1L -> "yesterday"
            else -> "${-days} days ago"
        }
}
