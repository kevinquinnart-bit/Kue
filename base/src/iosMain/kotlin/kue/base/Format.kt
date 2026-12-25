// v2026.12.25
package kue.base

import java.lang.Character
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

/** A number's own digits and where its point is: 12.5 is "125" and 2. */
internal class Digits(val negative: Boolean, val digits: String, val point: Int) {
    /** These digits with [places] after the point, halves rounded away from nothing, as Java's do. */
    fun fixed(places: Int): String {
        val whole = if (point <= 0) "0" else digits.padEnd(point, '0').substring(0, point)
        val after = if (point >= digits.length) "" else "0".repeat(maxOf(0, -point)) + digits.substring(maxOf(0, point))
        if (after.length <= places) return whole + if (places > 0) "." + after.padEnd(places, '0') else ""
        val kept = (whole + after.substring(0, places)).toCharArray()
        val up = after[places] >= '5'
        val out = if (up) addOne(kept) else kept.concatToString()
        val cut = out.length - places
        return out.substring(0, cut) + if (places > 0) "." + out.substring(cut) else ""
    }

    /** One digit, the point, then [places] more, and the power of ten. */
    fun powered(places: Int): String {
        val d = digits.trimStart('0')
        if (d.isEmpty()) return "0" + (if (places > 0) "." + "0".repeat(places) else "") + "e+00"
        var power = point - 1 - (digits.length - d.length)
        var shown = Digits(false, d, 1).fixed(places)
        if (shown.startsWith("10")) {
            shown = Digits(false, "1", 1).fixed(places)
            power++
        }
        return shown + "e" + (if (power < 0) "-" else "+") + abs(power).toString().padStart(2, '0')
    }

    private fun addOne(d: CharArray): String {
        var i = d.size - 1
        while (i >= 0) {
            if (d[i] == '9') d[i--] = '0'
            else {
                d[i]++
                return d.concatToString()
            }
        }
        return "1" + d.concatToString()
    }

    companion object {
        fun of(x: Double): Digits = of(x.toString())

        fun of(text: String): Digits {
            val neg = text.startsWith("-")
            val t = text.trimStart('-', '+')
            val e = t.indexOfFirst { it == 'e' || it == 'E' }
            val power = if (e < 0) 0 else t.substring(e + 1).toInt()
            val body = if (e < 0) t else t.substring(0, e)
            val dot = body.indexOf('.')
            val digits = body.replace(".", "")
            return Digits(neg, digits, (if (dot < 0) body.length else dot) + power)
        }
    }
}

internal fun grouped(whole: String): String {
    val out = StringBuilder()
    whole.forEachIndexed { i, c ->
        if (i > 0 && (whole.length - i) % 3 == 0) out.append(',')
        out.append(c)
    }
    return out.toString()
}

private val hole = Regex("%(\\d+\\$)?([-#+ 0,(<]*)?(\\d+)?(\\.\\d+)?([tT])?([a-zA-Z%])")

/** Words with values put in, by the rules of Java's String.format. */
internal fun formatText(locale: Locale?, pattern: String, args: Array<out Any?>): String {
    var next = 0
    return hole.replace(pattern) { m ->
        val (which, flags, wide, exact, _, kind) = m.destructured
        if (kind == "%") return@replace "%"
        if (kind == "n") return@replace "\n"
        val arg =
            if (which.isNotEmpty()) args[which.dropLast(1).toInt() - 1]
            else if (next < args.size) args[next++] else throw IllegalArgumentException("Format specifier '${m.value}'")
        val places = if (exact.isEmpty()) -1 else exact.substring(1).toInt()
        var text = one(arg, kind[0], flags, places)
        val width = wide.toIntOrNull() ?: 0
        if (text.length < width) {
            text =
                if ('-' in flags) text.padEnd(width)
                else if ('0' in flags && kind[0] in "dfeEgGxXo") {
                    val sign = text.takeWhile { it == '-' || it == '+' || it == ' ' }
                    sign + text.substring(sign.length).padStart(width - sign.length, '0')
                } else text.padStart(width)
        }
        text
    }
}

private fun signed(negative: Boolean, body: String, flags: String): String =
    if (negative) if ('(' in flags) "($body)" else "-$body"
    else if ('+' in flags) "+$body" else if (' ' in flags) " $body" else body

private fun one(arg: Any?, kind: Char, flags: String, places: Int): String {
    if (arg == null) return "null"
    return when (kind) {
        's',
        'S' -> {
            val t = if (places >= 0) arg.toString().take(places) else arg.toString()
            if (kind == 'S') t.uppercase() else t
        }
        'd' -> {
            val t = arg.toString()
            val neg = t.startsWith("-")
            val body = t.trimStart('-')
            if (body.any { !it.isDigit() }) throw IllegalArgumentException("d != " + arg::class.simpleName)
            signed(neg, if (',' in flags) grouped(body) else body, flags)
        }
        'x',
        'X' -> {
            val t =
                when (arg) {
                    is Byte -> (arg.toInt() and 0xFF).toString(16)
                    is Short -> (arg.toInt() and 0xFFFF).toString(16)
                    is Int -> arg.toUInt().toString(16)
                    is Long -> arg.toULong().toString(16)
                    else -> throw IllegalArgumentException("x != " + arg::class.simpleName)
                }
            val all = if ('#' in flags) "0x$t" else t
            if (kind == 'X') all.uppercase() else all
        }
        'o' -> (arg as Number).toLong().toString(8)
        'c',
        'C' -> if (arg is Int) Character.toChars(arg).concatToString() else arg.toString()
        'b',
        'B' -> (arg as? Boolean ?: true).toString()
        'f',
        'e',
        'E',
        'g',
        'G' -> number(arg, kind, flags, if (places < 0) 6 else places)
        else -> throw IllegalArgumentException("Conversion = '$kind'")
    }
}

private fun number(arg: Any, kind: Char, flags: String, places: Int): String {
    if (arg is Double || arg is Float) {
        val x = (arg as Number).toDouble()
        if (x.isNaN()) return "NaN"
        if (x.isInfinite()) return signed(x < 0, "Infinity", flags)
    }
    val d =
        when (arg) {
            is Double -> Digits.of(arg)
            is Float -> Digits.of(arg.toString())
            is BigDecimal -> Digits.of(arg.toPlainString())
            else -> throw IllegalArgumentException(kind + " != " + arg::class.simpleName)
        }
    val body =
        when (kind) {
            'f' -> d.fixed(places)
            'e' -> d.powered(places)
            'E' -> d.powered(places).uppercase()
            else -> {
                val p = places.coerceAtLeast(1)
                val start = d.digits.indexOfFirst { it != '0' }
                val power = if (start < 0) 0 else d.point - 1 - start
                if (power >= -4 && power < p) d.fixed((p - 1 - power).coerceAtLeast(0)) else d.powered(p - 1)
            }
        }
    val shown =
        if (',' in flags && 'e' !in body) {
            val dot = body.indexOf('.')
            if (dot < 0) grouped(body) else grouped(body.substring(0, dot)) + body.substring(dot)
        } else body
    return signed(d.negative, shown, flags)
}
