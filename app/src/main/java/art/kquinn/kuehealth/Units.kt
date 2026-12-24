// v2026.12.24
package art.kquinn.kuehealth

// Miles or kilometres, stones, pounds or kilograms, and both ways of giving blood sugar, so KueHealth suits whoever
// is using it. Readings are always kept in kilometres, kilograms and mmol/L; only the showing changes.

import android.content.Context
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

object Units {
    const val LB = 2.2046226
    private const val MILE = 1609.344
    private const val MG = 18.016

    /** Where the phone's SIM is from, else the phone's own region. */
    var country by mutableStateOf("GB")
    var miles by mutableStateOf(false)
        private set

    /** "kg", "st" (stones and pounds) or "lb". */
    var weight by mutableStateOf("kg")
        private set

    var mg by mutableStateOf(false)
        private set

    val uk
        get() = country == "GB"

    private fun prefs(context: Context) = context.getSharedPreferences("units", Context.MODE_PRIVATE)

    /** What most people in [country] use: miles?, weight, mg/dL? */
    fun usual(country: String): Triple<Boolean, String, Boolean> =
        Triple(
            country in setOf("GB", "US"),
            when (country) {
                "GB",
                "IE" -> "st"
                "US" -> "lb"
                else -> "kg"
            },
            country in
                setOf(
                    "US",
                    "DE",
                    "FR",
                    "ES",
                    "IT",
                    "PT",
                    "AT",
                    "BE",
                    "PL",
                    "GR",
                    "IN",
                    "JP",
                    "BR",
                    "MX",
                    "AR",
                    "IL",
                    "EG",
                ),
        )

    fun init(context: Context) {
        val sim = runCatching {
            context.getSystemService(TelephonyManager::class.java)?.simCountryIso
        }
            .getOrNull()
            .orEmpty()
        country = sim.ifEmpty { Locale.getDefault().country }.uppercase(Locale.ROOT)
        val (m, w, g) = usual(country)
        val p = prefs(context)
        miles = p.getBoolean("miles", m)
        weight = p.getString("weight", null) ?: w
        mg = p.getBoolean("mg", g)
    }

    fun chooseMiles(context: Context, on: Boolean) {
        miles = on
        prefs(context).edit().putBoolean("miles", on).apply()
    }

    fun chooseWeight(context: Context, w: String) {
        weight = w
        prefs(context).edit().putString("weight", w).apply()
    }

    fun chooseMg(context: Context, on: Boolean) {
        mg = on
        prefs(context).edit().putBoolean("mg", on).apply()
    }

    /** "4.2 km", "850 m"; "2.6 miles", "0.53 miles". */
    fun distance(metres: Double): String =
        when {
            miles -> (if (metres < MILE) "%.2f miles" else "%.1f miles").format(Locale.UK, metres / MILE)
            metres < 1000 -> metres.toInt().toString() + " m"
            else -> "%.1f km".format(Locale.UK, metres / 1000)
        }

    /** "72.1 kg", "11 st 5 lb", "159 lb". */
    fun weightWords(kg: Double): String =
        when (weight) {
            "st" ->
                Math.round(kg * LB).let {
                    if (it < 14) "$it lb"
                    else (it / 14).toString() + " st" + if (it % 14 == 0L) "" else " " + it % 14 + " lb"
                }
            "lb" -> Math.round(kg * LB).toString() + " lb"
            else -> Records.number(Math.round(kg * 10) / 10.0) + " kg"
        }

    /** Kilograms from what was typed: [a] alone, or stones in [a] and pounds in [b]. */
    fun weightFrom(a: Double?, b: Double?): Double? =
        when (weight) {
            "st" -> if (a == null || b == null || b >= 14) null else (a * 14 + b) / LB
            "lb" -> a?.let { it / LB }
            else -> a
        }

    val weightLike
        get() =
            when (weight) {
                "st" -> "Use stones and pounds, like 12 and 5."
                "lb" -> "Use pounds, like 173."
                else -> "Use kilograms, like 78.5."
            }

    /** What to put back in the typed fields for a weight: one amount, or stones and pounds. */
    fun weightTyped(kg: Double): Pair<String, String> =
        when {
            kg <= 0 -> "" to ""
            weight == "st" -> Math.round(kg * LB).let { (it / 14).toString() to (it % 14).toString() }
            weight == "lb" -> Math.round(kg * LB).toString() to ""
            else -> Records.number(Math.round(kg * 10) / 10.0) to ""
        }

    /** Height goes with weight: centimetres beside kilograms, feet and inches beside the others. */
    val feet
        get() = weight != "kg"

    fun heightFrom(a: Double?, b: Double?): Double? =
        if (!feet) a else if (a == null || b == null || b >= 12) null else (a * 12 + b) * 2.54

    fun heightTyped(cm: Double): Pair<String, String> =
        when {
            cm <= 0 -> "" to ""
            feet -> Math.round(cm / 2.54).let { (it / 12).toString() to (it % 12).toString() }
            else -> Records.number(Math.round(cm * 10) / 10.0) to ""
        }

    val sugarUnit
        get() = if (mg) "mg/dL" else "mmol/L"

    fun sugarWords(mmol: Double): String =
        if (mg) Math.round(mmol * MG).toString() else Records.number(Math.round(mmol * 10) / 10.0)

    fun sugarFrom(a: Double?): Double? = if (mg) a?.let { it / MG } else a

    val sugarLike
        get() = if (mg) "Use mg/dL, like 97." else "Use mmol/L, like 5.4."
}
