// v2026.12.31
package art.kquinn.kuetools

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tan

/** The sums people do every day: splitting a bill, VAT, the better buy, what a trip costs. Pure Kotlin, tested. */
object Sums {
    /** A bill of [total] with [tip] per cent on it, between [people]: the tip, the whole, and each one's share. */
    fun split(total: Double, tip: Double, people: Int): Triple<Double, Double, Double> {
        val t = total * tip / 100
        return Triple(t, total + t, (total + t) / max(1, people))
    }

    /** What [rate] per cent VAT makes of [price]: the price without it, the VAT, and the price with it. */
    fun vat(price: Double, rate: Double, included: Boolean): Triple<Double, Double, Double> {
        val without = if (included) price / (1 + rate / 100) else price
        val with = without * (1 + rate / 100)
        return Triple(without, with - without, with)
    }

    /** One thing on the shelf: its price, and how much is in it. */
    data class Buy(val price: Double, val amount: Double) {
        val each: Double
            get() = price / amount
    }

    /** Which of [list] is cheapest for what is in it, and how much less than the dearest, in per cent. */
    fun best(list: List<Buy?>): Pair<Int, Int>? {
        val good = list.withIndex().filter { (_, b) -> b != null && b.price > 0 && b.amount > 0 }
        if (good.size < 2) return null
        val low = good.minBy { it.value!!.each }
        val high = good.maxOf { it.value!!.each }
        return low.index to ((1 - low.value!!.each / high) * 100).roundToInt()
    }

    /** What [miles] cost in fuel at [mpg] and [pence] a litre: the litres, and the pounds. */
    fun trip(miles: Double, mpg: Double, pence: Double): Pair<Double, Double> {
        val litres = miles / mpg * LITRES
        return litres to litres * pence / 100
    }

    /** Litres in a gallon, the British one. */
    const val LITRES = 4.54609

    /**
     * Where to put the nails to hang [count] pictures [wide] across evenly on a wall [wall] across: how far from the
     * left each one's middle is, and the gap between them. Null when they don't fit.
     */
    fun hang(wall: Double, count: Int, wide: Double): Pair<List<Double>, Double>? {
        if (count < 1 || wide <= 0 || wall < count * wide) return null
        val gap = (wall - count * wide) / (count + 1)
        return (0 until count).map { gap + wide / 2 + it * (wide + gap) } to gap
    }

    /** Litres of paint for walls [around] metres round and [high] metres high, less [openings] doors and windows. */
    fun paint(around: Double, high: Double, openings: Int, coats: Int): Double =
        max(0.0, around * high - openings * 1.8) * coats / 12.0

    /** What a tap dripping [perMinute] times wastes: litres a day. A drip is about a quarter of a millilitre. */
    fun drip(perMinute: Double): Double = perMinute * 60 * 24 * 0.25 / 1000

    /** An amount of money: "£1,234.50". */
    fun money(v: Double, sign: String = "£"): String = (if (v < 0) "-" else "") + sign + "%,.2f".format(abs(v))

    // Dates

    /** From [a] to [b] as years, months and days; the order doesn't matter. */
    fun between(a: LocalDate, b: LocalDate): Period = Period.between(minOf(a, b), maxOf(a, b))

    /** The Mondays to Fridays from [a] up to but not counting [b]. */
    fun weekdays(a: LocalDate, b: LocalDate): Long {
        val from = minOf(a, b)
        val days = ChronoUnit.DAYS.between(from, maxOf(a, b))
        val whole = days / 7 * 5
        return whole + (0 until days % 7).count { from.plusDays(it).dayOfWeek !in WEEKEND }
    }

    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /** "2 years, 3 months and 5 days", leaving out what is nothing. */
    fun say(p: Period): String {
        fun of(n: Int, what: String) = if (n == 0) null else "$n $what" + if (n == 1) "" else "s"
        val parts = listOfNotNull(of(p.years, "year"), of(p.months, "month"), of(p.days, "day"))
        return when (parts.size) {
            0 -> "The same day"
            1 -> parts[0]
            else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        }
    }

    // How tall something is

    /**
     * How tall something is from where a phone held at [eye] metres was pointed: [down] degrees below level at its foot,
     * and [up] degrees above level at its top (less than nothing when that is lower than the eye). The distance to it
     * comes with it. Null when the foot wasn't below the eye.
     */
    fun tall(eye: Double, down: Double, up: Double): Pair<Double, Double>? {
        if (down < 1.0 || down > 89.0 || up > 88.0) return null
        val far = eye / tan(Math.toRadians(down))
        return (eye + far * tan(Math.toRadians(up))).coerceAtLeast(0.0) to far
    }

    // Cooking

    /** What an American cup of each weighs, in grams. */
    val CUPS =
        listOf(
            "Plain flour" to 120,
            "Self-raising flour" to 120,
            "Bread flour" to 120,
            "Caster or granulated sugar" to 200,
            "Brown sugar, packed" to 213,
            "Icing sugar" to 113,
            "Butter" to 227,
            "Cocoa powder" to 84,
            "Rolled oats" to 90,
            "Rice, uncooked" to 190,
            "Honey or syrup" to 340,
            "Milk or water" to 237,
            "Vegetable oil" to 200,
            "Chocolate chips" to 170,
            "Ground almonds" to 96,
            "Grated cheddar" to 113,
        )

    /** Oven heats: gas mark, and the same in Celsius, for a fan oven, and in Fahrenheit. */
    val OVENS =
        listOf(
            listOf("1", "140", "120", "275"),
            listOf("2", "150", "130", "300"),
            listOf("3", "160", "140", "325"),
            listOf("4", "180", "160", "350"),
            listOf("5", "190", "170", "375"),
            listOf("6", "200", "180", "400"),
            listOf("7", "220", "200", "425"),
            listOf("8", "230", "210", "450"),
            listOf("9", "240", "220", "475"),
        )

    // Fuel used

    /** The other ways of saying [v] of one: miles to a gallon, litres for 100 km, and miles to an American gallon. */
    fun fuel(v: Double, from: Int): List<Double> {
        val mpg =
            when (from) {
                1 -> 282.4809363 / v
                2 -> v * LITRES / 3.785411784
                else -> v
            }
        return listOf(mpg, 282.4809363 / mpg, mpg * 3.785411784 / LITRES)
    }

    // Money of other countries

    /** The European Central Bank's list as how many of each make a euro; the day it is for comes first. */
    fun rates(xml: String): Pair<String, Map<String, Double>> {
        val day = Regex("time=['\"]([\\d-]+)['\"]").find(xml)?.groupValues?.get(1).orEmpty()
        val out = LinkedHashMap<String, Double>()
        out["EUR"] = 1.0
        for (m in Regex("currency=['\"]([A-Z]{3})['\"] rate=['\"]([\\d.]+)['\"]").findAll(xml))
            out[m.groupValues[1]] = m.groupValues[2].toDouble()
        return day to out
    }

    fun exchange(v: Double, from: String, to: String, rates: Map<String, Double>): Double? {
        val a = rates[from] ?: return null
        val b = rates[to] ?: return null
        return v / a * b
    }

    // Deciding

    /** [names] shared out between [teams] as evenly as they go, in the order [mixed] puts them. */
    fun teams(names: List<String>, teams: Int, mixed: (List<String>) -> List<String> = { it.shuffled() }): List<List<String>> {
        val n = teams.coerceIn(1, max(1, names.size))
        val each = mixed(names)
        return (0 until n).map { t -> each.filterIndexed { i, _ -> i % n == t } }
    }

    /** Tins of [size] litres that hold [litres]. */
    fun tins(litres: Double, size: Double): Int = ceil(litres / size - 1e-9).toInt()
}

/** What a scanned code holds, and whether a web address in it is worth a second look. Pure Kotlin, tested. */
object Scanned {
    sealed class What {
        data class Web(val address: String, val host: String, val worry: String?) : What()

        data class Wifi(val name: String, val password: String, val hidden: Boolean) : What()

        data class Contact(val text: String, val name: String) : What()

        data class Event(val text: String, val name: String) : What()

        data class Words(val text: String) : What()
    }

    /** "WIFI:T:WPA;S:name;P:password;;" and the like, with \\ before a sign that is part of the words. */
    private fun part(text: String, key: String): String {
        val m = Regex("(?:^|;)$key:((?:\\\\.|[^;\\\\])*)").find(text.substringAfter(":")) ?: return ""
        return m.groupValues[1].replace(Regex("\\\\(.)"), "$1")
    }

    fun read(text: String): What {
        val t = text.trim()
        return when {
            t.startsWith("WIFI:", true) -> What.Wifi(part(t, "S"), part(t, "P"), part(t, "H").equals("true", true))
            t.startsWith("BEGIN:VCARD", true) || t.startsWith("MECARD:", true) ->
                What.Contact(t, line(t, "FN").ifEmpty { part(t, "N") }.ifEmpty { "Contact" })
            t.contains("BEGIN:VEVENT", true) -> What.Event(t, line(t, "SUMMARY").ifEmpty { "Something for the diary" })
            t.startsWith("http://", true) || t.startsWith("https://", true) -> host(t).let { What.Web(t, it, worry(t, it)) }
            Regex("^(?:www\\.)?[\\w-]+(?:\\.[\\w-]+)*\\.[a-z]{2,}(?:/\\S*)?$", RegexOption.IGNORE_CASE).matches(t) ->
                host("https://$t").let { What.Web("https://$t", it, worry("https://$t", it)) }
            else -> What.Words(t)
        }
    }

    private fun line(t: String, name: String) =
        t.lines().firstOrNull { it.startsWith("$name:", true) || it.startsWith("$name;", true) }?.substringAfter(':')?.trim().orEmpty()

    /** The site an address really goes to: what is after any "name@", up to the first "/". */
    fun host(address: String): String =
        address.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').substringBefore(':').lowercase()

    private val SHORT = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "ow.ly", "cutt.ly", "rb.gy", "tiny.cc", "shorturl.at", "qrco.de", "s.id")
    private val KNOWN = listOf("paypal", "amazon", "apple", "google", "microsoft", "netflix", "royalmail", "hmrc", "dvla", "barclays", "lloyds", "natwest", "santander", "hsbc", "ebay", "facebook", "instagram", "whatsapp")

    /** What is odd about where [address] goes, in a sentence, or null when nothing is. */
    fun worry(address: String, host: String): String? {
        val main = host.split('.').let { p -> if (p.size > 2 && p[p.size - 2].length <= 3 && p.last().length == 2) p[p.size - 3] else p.getOrElse(p.size - 2) { host } }
        val name = KNOWN.firstOrNull { it in host.replace("-", "").replace("0", "o").replace("1", "l") }
        return when {
            '@' in address.substringAfter("://").substringBefore('/') -> "The address is dressed up to look like another site. It really goes to $host."
            Regex("^[\\d.]+$").matches(host) -> "This goes to a bare number, not a named site. Real companies don't do that."
            host.startsWith("xn--") || ".xn--" in host -> "The site's name uses letters that look like others. Someone may be pretending."
            name != null && main != name && !(name == "google" && main == "goo") -> "It mentions " + name.replaceFirstChar { it.uppercase() } + ", but the site is really $main."
            host in SHORT -> "This is a shortened link, so where it really goes is hidden."
            address.startsWith("http://", true) -> "The connection isn't private. Don't type a password or card into it."
            else -> null
        }
    }

    /** What goes in a code to join a Wi-Fi. */
    fun wifi(name: String, password: String): String {
        fun safe(s: String) = s.replace(Regex("([\\\\;,:\"])"), "\\\\$1")
        return if (password.isEmpty()) "WIFI:T:nopass;S:" + safe(name) + ";;" else "WIFI:T:WPA;S:" + safe(name) + ";P:" + safe(password) + ";;"
    }

    /** What goes in a code to add a contact. */
    fun contact(name: String, phone: String, email: String): String =
        listOfNotNull(
                "BEGIN:VCARD",
                "VERSION:3.0",
                "FN:$name",
                phone.takeIf { it.isNotBlank() }?.let { "TEL:$it" },
                email.takeIf { it.isNotBlank() }?.let { "EMAIL:$it" },
                "END:VCARD",
            )
            .joinToString("\n")
}
