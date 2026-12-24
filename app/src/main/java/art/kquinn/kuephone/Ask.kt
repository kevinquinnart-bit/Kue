// v2026.12.24
package art.kquinn.kuephone

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale
import kotlin.math.abs

/**
 * Action Search. What is typed into search read as something to do: call or text someone, set a timer or an alarm, add
 * a to do, find a place on the map, or open one of the phone's settings pages. Pure Kotlin, so it is tested without a
 * phone; All apps does the doing.
 */
object Ask {
    sealed class Act {
        data class Call(val who: String) : Act()

        data class Text(val who: String) : Act()

        data class Timer(val seconds: Int, val label: String) : Act()

        data class Alarm(val hour: Int, val minute: Int, val label: String) : Act()

        data class Todo(val text: String) : Act()

        data class Place(val place: String) : Act()
    }

    /** One of the phone's settings pages: the words that find it, its name, and the Android page it opens. */
    data class Setting(val words: List<String>, val name: String, val action: String)

    /** The settings pages search can open (Android's own page names, so no permission is needed). */
    val SETTINGS =
        listOf(
            Setting(listOf("wifi", "wi-fi", "wireless"), "Wi-Fi", "android.settings.WIFI_SETTINGS"),
            Setting(listOf("bluetooth"), "Bluetooth", "android.settings.BLUETOOTH_SETTINGS"),
            Setting(listOf("battery", "power"), "Battery", "android.intent.action.POWER_USAGE_SUMMARY"),
            Setting(
                listOf("display", "brightness", "screen"),
                "Display and brightness",
                "android.settings.DISPLAY_SETTINGS",
            ),
            Setting(
                listOf("sound", "volume", "ringtone", "vibrate"),
                "Sound and volume",
                "android.settings.SOUND_SETTINGS",
            ),
            Setting(listOf("location", "gps"), "Location", "android.settings.LOCATION_SOURCE_SETTINGS"),
            Setting(listOf("apps", "applications"), "Apps", "android.settings.MANAGE_APPLICATIONS_SETTINGS"),
            Setting(listOf("default apps"), "Default apps", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"),
            Setting(listOf("storage", "space"), "Storage", "android.settings.INTERNAL_STORAGE_SETTINGS"),
            Setting(listOf("accessibility"), "Accessibility", "android.settings.ACCESSIBILITY_SETTINGS"),
            Setting(
                listOf("mobile data", "data", "roaming", "sim"),
                "Mobile data",
                "android.settings.DATA_ROAMING_SETTINGS",
            ),
            Setting(
                listOf("airplane", "aeroplane", "flight mode"),
                "Aeroplane mode",
                "android.settings.AIRPLANE_MODE_SETTINGS",
            ),
            Setting(
                listOf("hotspot", "network", "internet"),
                "Network and internet",
                "android.settings.WIRELESS_SETTINGS",
            ),
            Setting(listOf("date", "time", "clock"), "Date and time", "android.settings.DATE_SETTINGS"),
            Setting(
                listOf("security", "lock screen", "fingerprint", "password"),
                "Security",
                "android.settings.SECURITY_SETTINGS",
            ),
            Setting(listOf("nfc", "tap to pay", "contactless"), "NFC and contactless", "android.settings.NFC_SETTINGS"),
            Setting(listOf("language"), "Language", "android.settings.LOCALE_SETTINGS"),
            Setting(listOf("keyboard"), "Keyboard", "android.settings.INPUT_METHOD_SETTINGS"),
            Setting(
                listOf("about phone", "phone info", "android version"),
                "About phone",
                "android.settings.DEVICE_INFO_SETTINGS",
            ),
            Setting(listOf("developer"), "Developer options", "android.settings.APPLICATION_DEVELOPMENT_SETTINGS"),
            Setting(listOf("settings", "phone settings"), "Phone settings", "android.settings.SETTINGS"),
        )

    /**
     * Settings pages matching what was typed (one of their words starting with it, or it holding one of their words
     * whole).
     */
    fun settings(typed: String): List<Setting> {
        val t = typed.trim().lowercase(Locale.UK)
        if (t.length < 3) return emptyList()
        return SETTINGS.filter { s -> s.words.any { w -> w.startsWith(t) || " $t ".contains(" $w ") } }.take(3)
    }

    private val TIMER_PART =
        Regex("(\\d+)\\s*(hours|hour|hrs|hr|h|minutes|minute|mins|min|m|seconds|second|secs|sec|s)\\b")
    private val CLOCK = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?")

    /** What was typed as something to do, or null. */
    fun parse(typed: String): Act? {
        val t = typed.trim().replace(Regex("\\s+"), " ")
        val low = t.lowercase(Locale.UK)
        fun after(vararg starts: String): String? =
            starts
                .firstOrNull { low.startsWith("$it ") }
                ?.let { t.substring(it.length + 1).trim() }
                ?.takeIf { it.isNotEmpty() }

        after("call", "ring", "dial")?.let {
            return Act.Call(it)
        }
        after("text", "message", "sms")?.let {
            return Act.Text(it)
        }
        if ("timer" in low) {
            val secs =
                TIMER_PART.findAll(low).sumOf { m ->
                    val n = m.groupValues[1].toInt()
                    when (m.groupValues[2].first()) {
                        'h' -> n * 3600
                        'm' -> n * 60
                        else -> n
                    }
                }
            if (secs in 1..(24 * 3600)) return Act.Timer(secs, "")
        }
        if ("alarm" in low || low.startsWith("wake me")) {
            val m = CLOCK.find(low.substringAfter(" at ", low.replace("alarm", " ").replace("wake me", " ")))
            if (m != null) {
                var h = m.groupValues[1].toInt()
                val min = m.groupValues[2].ifEmpty { "0" }.toInt()
                when (m.groupValues[3]) {
                    "pm" -> if (h < 12) h += 12
                    "am" -> if (h == 12) h = 0
                }
                if (h in 0..23 && min in 0..59) return Act.Alarm(h, min, "")
            }
        }
        after("remind me to", "remind me", "todo", "to do", "add to do")?.let {
            return Act.Todo(it)
        }
        after("map", "directions to", "navigate to", "where is", "take me to")?.let {
            return Act.Place(it)
        }
        return null
    }

    /** The words on the "do it" row. */
    fun describe(a: Act): String =
        when (a) {
            is Act.Call -> "Call " + a.who
            is Act.Text -> "Text " + a.who
            is Act.Timer -> "Set a timer for " + length(a.seconds)
            is Act.Alarm -> "Set an alarm for " + String.format(Locale.UK, "%d:%02d", a.hour, a.minute)
            is Act.Todo -> "Add to your to do: " + a.text
            is Act.Place -> "Find on the map: " + a.place
        }

    fun length(seconds: Int): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return listOfNotNull(
                if (h > 0) "$h h" else null,
                if (m > 0) "$m min" else null,
                if (s > 0) "$s s" else null,
            )
            .joinToString(" ")
    }
}

/**
 * Unit conversion typed into search: "5 miles in km", "100 f to c", "10 kg in lb", "2 pints in ml". Null when it isn't
 * one.
 */
object Units {
    private class U(val kind: String, val toBase: Double)

    private val UNITS: Map<String, U> = buildMap {
        fun add(kind: String, factor: Double, vararg names: String) {
            for (n in names) put(n, U(kind, factor))
        }
        add("length", 1000.0, "km", "kms", "kilometre", "kilometres", "kilometer", "kilometers")
        add("length", 1.0, "m", "metre", "metres", "meter", "meters")
        add("length", 0.01, "cm", "centimetre", "centimetres")
        add("length", 0.001, "mm", "millimetre", "millimetres")
        add("length", 1609.344, "mi", "mile", "miles")
        add("length", 0.9144, "yd", "yard", "yards")
        add("length", 0.3048, "ft", "foot", "feet")
        add("length", 0.0254, "in", "inch", "inches")
        add("mass", 1.0, "kg", "kilo", "kilos", "kilogram", "kilograms")
        add("mass", 0.001, "g", "gram", "grams")
        add("mass", 0.45359237, "lb", "lbs", "pound", "pounds")
        add("mass", 0.028349523125, "oz", "ounce", "ounces")
        add("mass", 6.35029318, "st", "stone", "stones")
        add("volume", 1.0, "l", "litre", "litres", "liter", "liters")
        add("volume", 0.001, "ml", "millilitre", "millilitres")
        add("volume", 0.56826125, "pint", "pints")
        add("volume", 4.54609, "gal", "gallon", "gallons")
        add("speed", 0.44704, "mph")
        add("speed", 1 / 3.6, "kph", "kmh", "km/h")
        add("speed", 1.0, "m/s")
        add("temp", 0.0, "c", "°c", "celsius", "centigrade")
        add("temp", 0.0, "f", "°f", "fahrenheit")
        add("temp", 0.0, "k", "kelvin")
    }

    private val PATTERN = Regex("^(-?\\d+(?:[.,]\\d+)?)\\s*([a-z°/]+)\\s+(?:in|to|into|as)\\s+([a-z°/]+)$")

    fun convert(typed: String): String? {
        val m = PATTERN.find(typed.trim().lowercase(Locale.UK)) ?: return null
        val value = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val fromName = m.groupValues[2]
        val toName = m.groupValues[3]
        val from = UNITS[fromName] ?: return null
        val to = UNITS[toName] ?: return null
        if (from.kind != to.kind) return null
        val out =
            if (from.kind == "temp") {
                val celsius =
                    when {
                        fromName == "k" || fromName == "kelvin" -> value - 273.15
                        fromName == "f" || fromName == "°f" || fromName == "fahrenheit" -> (value - 32) * 5 / 9
                        else -> value
                    }
                when {
                    toName == "k" || toName == "kelvin" -> celsius + 273.15
                    toName == "f" || toName == "°f" || toName == "fahrenheit" -> celsius * 9 / 5 + 32
                    else -> celsius
                }
            } else value * from.toBase / to.toBase
        return show(out) + " " + toName
    }

    /** Up to six significant figures, no trailing zeros. */
    fun show(v: Double): String {
        if (v == Math.rint(v) && abs(v) < 1e12) return v.toLong().toString()
        return BigDecimal(v).round(MathContext(6)).stripTrailingZeros().toPlainString()
    }
}
