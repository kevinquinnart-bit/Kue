// v2026.12.31
package art.kquinn.kuetools

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The calculator's sums, exact to 16 figures (no 0.1 + 0.2 = 0.30000000000000004). */
object Calc {
    class Problem(message: String) : Exception(message)

    private val mc = MathContext.DECIMAL64

    /**
     * Works out a sum typed as "12 + 3 × (4 − 1)". × and ÷ before + and −. A percent after a number is a hundredth,
     * except straight after + or −, where it is that share of what came before ("200 + 10%" is 220), as on a phone's
     * own calculator.
     */
    fun evaluate(text: String): BigDecimal {
        val t = text.replace('×', '*').replace('÷', '/').replace('−', '-').replace(",", "").replace(" ", "")
        if (t.isEmpty()) throw Problem("Nothing to work out")
        var i = 0

        fun peek() = if (i < t.length) t[i] else '\u0000'

        lateinit var sum: () -> BigDecimal

        // A number, a bracket or a minus sign, and its percent if it has one. Returns the value and whether it was a
        // percent.
        fun factor(): Pair<BigDecimal, Boolean> {
            val c = peek()
            val v: BigDecimal =
                when {
                    c == '-' -> {
                        i++
                        factor().first.negate()
                    }
                    c == '+' -> {
                        i++
                        factor().first
                    }
                    c == '(' -> {
                        i++
                        val inside = sum()
                        if (peek() == ')') i++
                        inside
                    }
                    c.isDigit() || c == '.' -> {
                        val start = i
                        while (peek().isDigit() || peek() == '.') i++
                        t.substring(start, i).let {
                            if (it == ".") throw Problem("Not a number")
                            else it.toBigDecimalOrNull() ?: throw Problem("Not a number")
                        }
                    }
                    else -> throw Problem("Not finished")
                }
            if (peek() == '%') {
                i++
                return v to true
            }
            return v to false
        }

        fun term(): Pair<BigDecimal, Boolean> {
            var (v, pc) = factor()
            if (pc) v = v.divide(BigDecimal(100), mc)
            var percentOnly = pc
            while (peek() == '*' || peek() == '/') {
                val op = t[i++]
                val (r0, rp) = factor()
                val r = if (rp) r0.divide(BigDecimal(100), mc) else r0
                v =
                    if (op == '*') v.multiply(r, mc)
                    else {
                        if (r.signum() == 0) throw Problem("Can't divide by 0")
                        v.divide(r, mc)
                    }
                percentOnly = false
            }
            return v to percentOnly
        }

        sum = {
            var (v, _) = term()
            while (peek() == '+' || peek() == '-') {
                val op = t[i++]
                val (r, pc) = term()
                // "a + b%": b per cent of a.
                val add = if (pc) v.multiply(r, mc) else r
                v = if (op == '+') v.add(add, mc) else v.subtract(add, mc)
            }
            v
        }

        val result = sum()
        if (i != t.length) throw Problem("Not finished")
        return result
    }

    /** A result as words on screen: thousands with commas, no trailing noughts, very big or small as "1.2e15". */
    fun show(v: BigDecimal): String {
        val r = v.round(mc).stripTrailingZeros()
        if (r.signum() == 0) return "0"
        val a = r.abs()
        if (a >= BigDecimal("1e15") || a < BigDecimal("1e-9")) {
            val s = "%.10e".format(r).replace(Regex("0+e"), "e").replace(".e", "e").replace("e+", "e")
            return s.replace(Regex("e0*(\\d)"), "e$1").replace(Regex("e-0*(\\d)"), "e-$1")
        }
        val plain = r.setScale(maxOf(r.scale(), 0), RoundingMode.HALF_UP).toPlainString()
        val whole = plain.substringBefore('.')
        val part = plain.substringAfter('.', "")
        val neg = whole.startsWith("-")
        val digits = whole.removePrefix("-").reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + digits + if (part.isNotEmpty()) ".$part" else ""
    }

    /** The answer so far, while typing, or "" when the sum isn't finished. */
    fun soFar(text: String): String = runCatching { show(evaluate(text)) }.getOrDefault("")

    /** Turns the last number's sign over: "12 + 5" to "12 + (−5)", and back. */
    fun flipSign(text: String): String {
        val m = Regex("\\(−([0-9.]+%?)\\)$").find(text)
        if (m != null) return text.substring(0, m.range.first) + m.groupValues[1]
        val n = Regex("([0-9.]+%?)$").find(text) ?: return text
        return text.substring(0, n.range.first) + "(−" + n.groupValues[1] + ")"
    }
}

/** The spirit level's angles, from the phone's sense of which way is down (metres a second a second). */
object Level {
    fun deg(r: Double) = Math.toDegrees(r)

    /** Lying flat: whether it is face up on a surface. */
    fun flat(z: Float): Boolean = abs(z) > 7f

    /** Lying flat: the tilt left-right and front-back, in degrees. */
    fun tilt(x: Float, y: Float, z: Float): Pair<Double, Double> =
        deg(atan2(x.toDouble(), z.toDouble())) to deg(atan2(y.toDouble(), z.toDouble()))

    /** Standing on an edge: how far off level or upright, in degrees (between −45 and 45). */
    fun edge(x: Float, y: Float): Double {
        val a = deg(atan2(x.toDouble(), y.toDouble()))
        return a - (a / 90).roundToInt() * 90
    }

    /** "0.4°" (to a tenth). */
    fun words(d: Double): String = "%.1f°".format(abs(d)).let { if (it == "-0.0°") "0.0°" else it }
}

/** The sound meter's level. */
object Sound {
    /** Loudness of a stretch of sound against the loudest the microphone can take (0 at full, below 0 quieter). */
    fun dbfs(samples: ShortArray, count: Int): Double {
        if (count <= 0) return -120.0
        var sum = 0.0
        for (k in 0 until count) {
            val s = samples[k].toDouble()
            sum += s * s
        }
        val rms = sqrt(sum / count)
        return if (rms < 1) -120.0 else 20 * log10(rms / 32768.0)
    }

    /** Roughly the level in the room: phones' microphones differ, so Settings can move it up or down. */
    fun db(dbfs: Double, adjust: Int): Int = (dbfs + 90 + adjust).roundToInt().coerceIn(0, 140)

    /** What a level is like. */
    fun what(db: Int): String =
        when {
            db < 30 -> "Whisper quiet"
            db < 45 -> "Quiet room"
            db < 60 -> "Normal talking"
            db < 75 -> "Busy street"
            db < 85 -> "Loud"
            else -> "Too loud for long: protect your hearing"
        }
}

/** The compass's words. */
object Heading {
    private val names = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    fun of(deg: Double): String = names[(((deg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]

    /** Turning the shortest way: the step from [from] to [to], for smooth movement. */
    fun towards(from: Double, to: Double, share: Double): Double {
        var d = (to - from) % 360
        if (d > 180) d -= 360
        if (d < -180) d += 360
        return ((from + d * share) % 360 + 360) % 360
    }
}

/** The converter: each unit as how many of the first unit in its group, or its own rule for temperature. */
object Convert {
    data class Unit(val name: String, val short: String, val inBase: Double)

    data class Group(val name: String, val units: List<Unit>)

    val groups =
        listOf(
            Group(
                "Length",
                listOf(
                    Unit("Millimetres", "mm", 0.001),
                    Unit("Centimetres", "cm", 0.01),
                    Unit("Metres", "m", 1.0),
                    Unit("Kilometres", "km", 1000.0),
                    Unit("Inches", "in", 0.0254),
                    Unit("Feet", "ft", 0.3048),
                    Unit("Yards", "yd", 0.9144),
                    Unit("Miles", "mi", 1609.344),
                ),
            ),
            Group(
                "Weight",
                listOf(
                    Unit("Grams", "g", 0.001),
                    Unit("Kilograms", "kg", 1.0),
                    Unit("Ounces", "oz", 0.028349523125),
                    Unit("Pounds", "lb", 0.45359237),
                    Unit("Stone", "st", 6.35029318),
                ),
            ),
            Group(
                "Temperature",
                listOf(Unit("Celsius", "°C", 0.0), Unit("Fahrenheit", "°F", 0.0), Unit("Kelvin", "K", 0.0)),
            ),
            Group(
                "Volume",
                listOf(
                    Unit("Millilitres", "ml", 0.001),
                    Unit("Litres", "l", 1.0),
                    Unit("Teaspoons", "tsp", 0.005),
                    Unit("Tablespoons", "tbsp", 0.015),
                    Unit("Cups", "cup", 0.25),
                    Unit("Pints", "pt", 0.56826125),
                    Unit("Gallons", "gal", 4.54609),
                    Unit("US gallons", "US gal", 3.785411784),
                ),
            ),
            Group(
                "Speed",
                listOf(
                    Unit("Miles an hour", "mph", 0.44704),
                    Unit("Kilometres an hour", "km/h", 1 / 3.6),
                    Unit("Metres a second", "m/s", 1.0),
                    Unit("Knots", "kn", 0.514444),
                ),
            ),
            Group(
                "Area",
                listOf(
                    Unit("Square metres", "m²", 1.0),
                    Unit("Square feet", "ft²", 0.09290304),
                    Unit("Acres", "ac", 4046.8564224),
                    Unit("Hectares", "ha", 10000.0),
                    Unit("Square miles", "mi²", 2589988.110336),
                    Unit("Square kilometres", "km²", 1000000.0),
                ),
            ),
            Group(
                "Time",
                listOf(
                    Unit("Seconds", "s", 1.0),
                    Unit("Minutes", "min", 60.0),
                    Unit("Hours", "h", 3600.0),
                    Unit("Days", "days", 86400.0),
                    Unit("Weeks", "weeks", 604800.0),
                    Unit("Years", "years", 31557600.0),
                ),
            ),
            Group(
                "Data",
                listOf(
                    Unit("Megabits", "Mb", 125000.0),
                    Unit("Megabytes", "MB", 1000000.0),
                    Unit("Gigabytes", "GB", 1e9),
                    Unit("Terabytes", "TB", 1e12),
                    Unit("Mebibytes", "MiB", 1048576.0),
                    Unit("Gibibytes", "GiB", 1073741824.0),
                ),
            ),
            Group(
                "Energy",
                listOf(
                    Unit("Kilojoules", "kJ", 1000.0),
                    Unit("Kilocalories", "kcal", 4184.0),
                    Unit("Kilowatt hours", "kWh", 3600000.0),
                    Unit("Megajoules", "MJ", 1000000.0),
                    Unit("British thermal units", "BTU", 1055.05585262),
                ),
            ),
            Group(
                "Power",
                listOf(
                    Unit("Watts", "W", 1.0),
                    Unit("Kilowatts", "kW", 1000.0),
                    Unit("Horsepower", "bhp", 745.69987158227),
                    Unit("Metric horsepower", "PS", 735.49875),
                    Unit("BTU an hour", "BTU/h", 0.29307107017),
                ),
            ),
            Group(
                "Pressure",
                listOf(
                    Unit("Pounds a square inch", "psi", 6894.757293168),
                    Unit("Bar", "bar", 100000.0),
                    Unit("Kilopascals", "kPa", 1000.0),
                    Unit("Millibars", "mbar", 100.0),
                    Unit("Atmospheres", "atm", 101325.0),
                    Unit("Millimetres of mercury", "mmHg", 133.322387415),
                ),
            ),
        )

    fun toAll(group: Group, from: Unit, value: Double): List<Pair<Unit, Double>> =
        if (group.name == "Temperature") {
            val c =
                when (from.short) {
                    "°F" -> (value - 32) * 5 / 9
                    "K" -> value - 273.15
                    else -> value
                }
            listOf(group.units[0] to c, group.units[1] to c * 9 / 5 + 32, group.units[2] to c + 273.15)
        } else {
            val base = value * from.inBase
            group.units.map { it to base / it.inBase }
        }

    /** A converted number shown to a sensible number of figures. */
    fun show(v: Double): String {
        if (v == 0.0) return "0"
        val a = abs(v)
        val s =
            when {
                a >= 1e9 || a < 1e-6 -> "%.4g".format(v)
                a >= 1000 -> "%,.1f".format(v)
                a >= 1 -> "%,.3f".format(v)
                else -> "%.6f".format(v)
            }
        return if (s.contains('e')) s else s.trimEnd('0').trimEnd('.')
    }
}
