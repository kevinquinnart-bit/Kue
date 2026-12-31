// v2026.12.31
package art.kquinn.kuetools

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** The sums people do every day, one at a time. */
object EverydayPage {
    private val WHAT = listOf("Split a bill", "Better buy", "Percent", "VAT", "Trip fuel", "Hang pictures", "Paint", "Dripping tap")

    @Composable
    fun Show(onBack: () -> Unit) {
        var at by rememberSaveable { mutableIntStateOf(0) }
        Page("Everyday sums", onBack) {
            Picks(WHAT, at) { at = it }
            when (at) {
                0 -> Split()
                1 -> Best()
                2 -> Percent()
                3 -> Vat()
                4 -> Trip()
                5 -> Hang()
                6 -> Paint()
                else -> Drip()
            }
        }
    }

    @Composable
    private fun Split() {
        var total by rememberSaveable { mutableStateOf("") }
        var tip by rememberSaveable { mutableStateOf("10") }
        var people by rememberSaveable { mutableIntStateOf(2) }
        Ask("The bill", total, "£") { total = it }
        Picks(listOf("No tip", "10%", "12.5%", "15%", "20%"), listOf("0", "10", "12.5", "15", "20").indexOf(tip)) {
            tip = listOf("0", "10", "12.5", "15", "20")[it]
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words("Between", 15, K.Soft, modifier = Modifier.weight(1f))
            IconButton(MINUS, "Fewer people") { people = (people - 1).coerceAtLeast(1) }
            Words(people.toString(), 20, bold = true)
            IconButton(KueSettings.Icons.PLUS, "More people") { people = (people + 1).coerceAtMost(99) }
        }
        val t = total.number() ?: return
        val (extra, all, each) = Sums.split(t, tip.toDouble(), people)
        Card {
            Line("Tip", Sums.money(extra))
            Line("Altogether", Sums.money(all))
            Line("Each", Sums.money(each), strong = true, colour = K.Accent)
        }
    }

    @Composable
    private fun Best() {
        var prices by rememberSaveable { mutableStateOf(listOf("", "", "")) }
        var amounts by rememberSaveable { mutableStateOf(listOf("", "", "")) }
        Words("Type each one's price and how much is in it, in the same measure: grams, millilitres, sheets, washes.", 13, K.Soft)
        val best =
            Sums.best(
                prices.indices.map { i ->
                    val p = prices[i].number()
                    val a = amounts[i].number()
                    if (p == null || a == null) null else Sums.Buy(p, a)
                }
            )
        for (i in prices.indices) {
            val won = best?.first == i
            Card {
                Words("ABC"[i].toString() + if (won) ": the better buy" else "", 15, if (won) KueSettings.Good else K.KueBlue, bold = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ask("£", prices[i], modifier = Modifier.weight(1f)) { v -> prices = prices.mapIndexed { n, x -> if (n == i) v else x } }
                    Ask("for", amounts[i], modifier = Modifier.weight(1f)) { v -> amounts = amounts.mapIndexed { n, x -> if (n == i) v else x } }
                }
                val p = prices[i].number()
                val a = amounts[i].number()
                if (p != null && a != null && a > 0) Words(Sums.money(p / a * 100) + " for 100", 13, K.Soft)
            }
        }
        if (best != null && best.second > 0) Words("${best.second}% cheaper than the dearest.", 15, KueSettings.Good, bold = true)
    }

    @Composable
    private fun Percent() {
        var a by rememberSaveable { mutableStateOf("") }
        var b by rememberSaveable { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ask("A", a, modifier = Modifier.weight(1f)) { a = it }
            Ask("B", b, modifier = Modifier.weight(1f)) { b = it }
        }
        val x = a.number() ?: return
        val y = b.number() ?: return
        fun say(v: Double) = Convert.show(Math.round(v * 100) / 100.0)
        Card {
            Line("$a% of $b", say(x * y / 100), strong = true)
            if (y != 0.0) Line("$a out of $b", say(x / y * 100) + "%", strong = true)
            if (x != 0.0) Line("From $a to $b", (if (y >= x) "+" else "") + say((y - x) / x * 100) + "%", strong = true)
            Line("$b with $a% on", say(y * (1 + x / 100)))
            Line("$b with $a% off", say(y * (1 - x / 100)))
        }
    }

    @Composable
    private fun Vat() {
        var price by rememberSaveable { mutableStateOf("") }
        var rate by rememberSaveable { mutableStateOf("20") }
        var inside by rememberSaveable { mutableIntStateOf(0) }
        Ask("Price", price, "£") { price = it }
        Ask("VAT", rate, "%") { rate = it }
        Picks(listOf("VAT is in it", "VAT goes on"), inside) { inside = it }
        val p = price.number() ?: return
        val r = rate.number() ?: return
        val (without, vat, with) = Sums.vat(p, r, inside == 0)
        Card {
            Line("Without VAT", Sums.money(without), strong = inside == 0)
            Line("VAT", Sums.money(vat))
            Line("With VAT", Sums.money(with), strong = inside == 1)
        }
    }

    @Composable
    private fun Trip() {
        var miles by rememberSaveable { mutableStateOf("") }
        var mpg by rememberSaveable { mutableStateOf(Tools.kept("mpg", "40")) }
        var pence by rememberSaveable { mutableStateOf(Tools.kept("pence", "140")) }
        var people by rememberSaveable { mutableIntStateOf(1) }
        Ask("How far", miles, "miles") { miles = it }
        Ask("The car does", mpg, "mpg") {
            mpg = it
            Tools.keep("mpg", it)
        }
        Ask("Fuel costs", pence, "p a litre") {
            pence = it
            Tools.keep("pence", it)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words("Shared by", 15, K.Soft, modifier = Modifier.weight(1f))
            IconButton(MINUS, "Fewer people") { people = (people - 1).coerceAtLeast(1) }
            Words(people.toString(), 20, bold = true)
            IconButton(KueSettings.Icons.PLUS, "More people") { people = (people + 1).coerceAtMost(9) }
        }
        val m = miles.number() ?: return
        val g = mpg.number()?.takeIf { it > 0 } ?: return
        val (litres, cost) = Sums.trip(m, g, pence.number() ?: return)
        Card {
            Line("Fuel", "%.1f litres".format(litres))
            Line("There", Sums.money(cost), strong = true)
            Line("There and back", Sums.money(cost * 2), strong = true)
            if (people > 1) Line("Each, both ways", Sums.money(cost * 2 / people), colour = K.Accent, strong = true)
        }
    }

    @Composable
    private fun Hang() {
        var wall by rememberSaveable { mutableStateOf("") }
        var wide by rememberSaveable { mutableStateOf("") }
        var count by rememberSaveable { mutableIntStateOf(3) }
        Words("Evenly spaced, with the same gap at both ends.", 13, K.Soft)
        Ask("The wall is", wall, "cm") { wall = it }
        Ask("Each picture is", wide, "cm") { wide = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words("Pictures", 15, K.Soft, modifier = Modifier.weight(1f))
            IconButton(MINUS, "Fewer") { count = (count - 1).coerceAtLeast(1) }
            Words(count.toString(), 20, bold = true)
            IconButton(KueSettings.Icons.PLUS, "More") { count = (count + 1).coerceAtMost(12) }
        }
        val got = Sums.hang(wall.number() ?: return, count, wide.number() ?: return)
        if (got == null) return Words("They don't fit on that wall.", 15, KueSettings.Warn)
        Card {
            for ((i, x) in got.first.withIndex()) Line("Nail ${i + 1}, from the left", "%.1f cm".format(x), strong = true)
            Line("Gap between", "%.1f cm".format(got.second))
        }
        Words("Hang them with their middles about 145 cm from the floor: eye height.", 13, K.Soft)
    }

    @Composable
    private fun Paint() {
        var around by rememberSaveable { mutableStateOf("") }
        var high by rememberSaveable { mutableStateOf("2.4") }
        var holes by rememberSaveable { mutableIntStateOf(2) }
        var coats by rememberSaveable { mutableIntStateOf(1) }
        Ask("All the walls, end to end", around, "m") { around = it }
        Ask("How high", high, "m") { high = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words("Doors and windows", 15, K.Soft, modifier = Modifier.weight(1f))
            IconButton(MINUS, "Fewer") { holes = (holes - 1).coerceAtLeast(0) }
            Words(holes.toString(), 20, bold = true)
            IconButton(KueSettings.Icons.PLUS, "More") { holes = (holes + 1).coerceAtMost(20) }
        }
        Picks(listOf("1 coat", "2 coats", "3 coats"), coats) { coats = it }
        val l = Sums.paint(around.number() ?: return, high.number() ?: return, holes, coats + 1)
        Card {
            Line("Paint", "%.1f litres".format(l), strong = true, colour = K.Accent)
            Line("2.5 litre tins", Sums.tins(l, 2.5).toString())
            Line("5 litre tins", Sums.tins(l, 5.0).toString())
        }
        Words("At 12 square metres a litre, as most emulsion does. The tin says for sure.", 13, K.Soft)
    }

    /** Tapped in time with the drips, or typed. */
    @Composable
    private fun Drip() {
        var taps by remember { mutableStateOf(emptyList<Long>()) }
        Words("Tap in time with the drips.", 15, K.Soft)
        Press("Drip", ToolIcons.DRIP, modifier = Modifier.fillMaxWidth()) {
            val now = System.currentTimeMillis()
            taps = (taps.takeIf { now - (it.lastOrNull() ?: now) < 15_000 } ?: emptyList()).takeLast(9) + now
        }
        if (taps.size < 3) return
        val each = (taps.last() - taps.first()).toDouble() / (taps.size - 1)
        val a = 60_000 / each
        val day = Sums.drip(a)
        Card {
            Line("Drips a minute", "%.0f".format(a))
            Line("Wasted a day", "%.1f litres".format(day), strong = true)
            Line("Wasted a year", "%,.0f litres".format(day * 365), strong = true, colour = K.Accent)
            Line("That's baths", "%,.0f".format(day * 365 / 80))
        }
        Words("A drip is about a quarter of a millilitre, and a bath about 80 litres.", 13, K.Soft)
    }

    internal const val MINUS = "M5 12h14"
}

/** Between two dates, or so long from one. */
object DatesPage {
    private val SAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

    private fun pick(context: Context, at: LocalDate, then: (LocalDate) -> Unit) =
        DatePickerDialog(
                context,
                if (KueSettings.light) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert else android.R.style.Theme_DeviceDefault_Dialog_Alert,
                { _, y, m, d -> then(LocalDate.of(y, m + 1, d)) },
                at.year,
                at.monthValue - 1,
                at.dayOfMonth,
            )
            .show()

    @Composable
    private fun Day(name: String, d: LocalDate, onPick: (LocalDate) -> Unit) {
        val context = LocalContext.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words(name, 15, K.Soft, modifier = Modifier.weight(1f))
            Button(d.format(SAY), main = true) { pick(context, d, onPick) }
        }
    }

    @Composable
    fun Show(onBack: () -> Unit) {
        var at by rememberSaveable { mutableIntStateOf(0) }
        var a by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
        var b by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
        var n by rememberSaveable { mutableStateOf("30") }
        var unit by rememberSaveable { mutableIntStateOf(0) }
        val from = LocalDate.parse(a)
        Page("Dates", onBack) {
            Picks(listOf("Between two", "So long from", "How old"), at) { at = it }
            when (at) {
                0 -> {
                    val to = LocalDate.parse(b)
                    Day("From", from) { a = it.toString() }
                    Day("To", to) { b = it.toString() }
                    val days = Math.abs(ChronoUnit.DAYS.between(from, to))
                    Card {
                        Line("Days", "%,d".format(days), strong = true, colour = K.Accent)
                        Line("Weeks", (days / 7).toString() + if (days % 7 == 0L) "" else " and ${days % 7} days")
                        Line("That is", Sums.say(Sums.between(from, to)))
                        Line("Mondays to Fridays", "%,d".format(Sums.weekdays(from, to)))
                    }
                }
                1 -> {
                    Day("From", from) { a = it.toString() }
                    Ask("How long", n) { n = it.filter { c -> c != '.' } }
                    Picks(listOf("Days", "Weeks", "Months", "Years"), unit) { unit = it }
                    val k = n.toLongOrNull()?.coerceIn(-100_000, 100_000)
                    if (k != null) {
                        fun go(k: Long) =
                            when (unit) {
                                0 -> from.plusDays(k)
                                1 -> from.plusWeeks(k)
                                2 -> from.plusMonths(k)
                                else -> from.plusYears(k.coerceIn(-900, 900))
                            }
                        Card {
                            Line("After", go(k).format(SAY), strong = true, colour = K.Accent)
                            Line("Before", go(-k).format(SAY), strong = true)
                        }
                    }
                }
                else -> {
                    val now = LocalDate.now()
                    Day("Born", from) { a = it.toString() }
                    if (from <= now) {
                        val p = Sums.between(from, now)
                        val next = from.plusYears(p.years + if (from.plusYears(p.years.toLong()) < now) 1L else 0L)
                        Card {
                            Line("Age", Sums.say(p), strong = true, colour = K.Accent)
                            Line("In days", "%,d".format(ChronoUnit.DAYS.between(from, now)))
                            Line("Next birthday", next.format(SAY) + ", " + ChronoUnit.DAYS.between(now, next) + " days")
                            val ten = 10_000L
                            val big = (ChronoUnit.DAYS.between(from, now) / ten + 1) * ten
                            Line("%,d days old on".format(big), from.plusDays(big).format(SAY))
                        }
                    }
                }
            }
        }
    }
}

/** The parts of the converter that aren't one unit times a number: cooking, fuel used, and other countries' money. */
object ConvertMore {
    @Composable
    fun Cooking() {
        var cups by rememberSaveable { mutableStateOf("1") }
        Ask("American cups", cups, "cups") { cups = it }
        val c = cups.number() ?: 1.0
        Card { for ((name, g) in Sums.CUPS) Line(name, "%,.0f g".format(g * c)) }
        Words("Oven", 17, bold = true)
        Card {
            Row(Modifier.fillMaxWidth()) {
                for (h in listOf("Gas", "°C", "Fan °C", "°F")) Words(h, 13, K.KueBlue, bold = true, modifier = Modifier.weight(1f))
            }
            for (o in Sums.OVENS) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                for (v in o) Words(v, 15, modifier = Modifier.weight(1f))
            }
        }
    }

    @Composable
    fun Fuel() {
        var v by rememberSaveable { mutableStateOf("40") }
        var from by rememberSaveable { mutableIntStateOf(0) }
        val names = listOf("Miles a gallon", "Litres for 100 km", "US miles a gallon")
        Ask(names[from], v) { v = it }
        Picks(names, from) { from = it }
        val n = v.number()?.takeIf { it > 0 } ?: return
        Card { Sums.fuel(n, from).forEachIndexed { i, r -> if (i != from) Line(names[i], "%.1f".format(r), strong = true) } }
    }

    private val NAMES =
        mapOf(
            "GBP" to "Pounds", "EUR" to "Euros", "USD" to "US dollars", "AUD" to "Australian dollars", "BGN" to "Bulgarian lev",
            "BRL" to "Brazilian reals", "CAD" to "Canadian dollars", "CHF" to "Swiss francs", "CNY" to "Chinese yuan",
            "CZK" to "Czech koruna", "DKK" to "Danish krone", "HKD" to "Hong Kong dollars", "HUF" to "Hungarian forint",
            "IDR" to "Indonesian rupiah", "ILS" to "Israeli shekels", "INR" to "Indian rupees", "ISK" to "Icelandic krona",
            "JPY" to "Japanese yen", "KRW" to "Korean won", "MXN" to "Mexican pesos", "MYR" to "Malaysian ringgit",
            "NOK" to "Norwegian krone", "NZD" to "New Zealand dollars", "PHP" to "Philippine pesos", "PLN" to "Polish zloty",
            "RON" to "Romanian leu", "SEK" to "Swedish krona", "SGD" to "Singapore dollars", "THB" to "Thai baht",
            "TRY" to "Turkish lira", "ZAR" to "South African rand",
        )

    @Composable
    fun Money() {
        var v by rememberSaveable { mutableStateOf("10") }
        var from by rememberSaveable { mutableStateOf(Tools.kept("money", "GBP")) }
        var xml by remember { mutableStateOf(Tools.kept("rates", "")) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (System.currentTimeMillis() - (Tools.kept("ratesAt", "0").toLongOrNull() ?: 0L) < 6 * 3_600_000L && xml.isNotEmpty()) return@LaunchedEffect
            val got =
                withContext(Dispatchers.IO) {
                    runCatching {
                        Net.http
                            .newCall(Request.Builder().url("https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml").build())
                            .execute()
                            .use { r -> if (r.isSuccessful) r.body.string() else null }
                    }
                        .getOrNull()
                }
            if (got != null && Sums.rates(got).second.size > 5) {
                xml = got
                Tools.keep("rates", got)
                Tools.keep("ratesAt", System.currentTimeMillis().toString())
            } else failed = true
        }
        if (xml.isEmpty()) return Words(if (failed) "The rates couldn't be fetched. They need the internet the first time." else "Fetching today's rates.", 15, K.Soft)
        val (day, rates) = remember(xml) { Sums.rates(xml) }
        val all = NAMES.keys.filter { it in rates }
        Ask(NAMES[from] ?: from, v) { v = it }
        KueSettings.Choices("From", all.map { NAMES[it]!! }, all.indexOf(from), K.look) {
            from = all[it]
            Tools.keep("money", from)
        }
        val n = v.number() ?: return
        Card { for (c in all) if (c != from) Line(NAMES[c]!!, "%,.2f".format(Sums.exchange(n, from, c, rates))) }
        Words("The European Central Bank's rates for " + runCatching { LocalDate.parse(day).format(DateTimeFormatter.ofPattern("d MMMM", Locale.UK)) }.getOrDefault(day) + ". A bank or card charges a little more.", 13, K.Soft)
    }
}
