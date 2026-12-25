// v2026.12.25
package kue.base

import java.io.InputStream
import java.io.PrintWriter
import java.io.Reader
import java.lang.Character
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.Charset
import java.util.Locale
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.create
import platform.Foundation.timeIntervalSince1970
import platform.posix.memcpy

/** What the apps call on for words and bytes that Kotlin has only on Android. */
object Charsets {
    val UTF_8 = Charset.forName("UTF-8")
    val ISO_8859_1 = Charset.forName("ISO-8859-1")
    val US_ASCII = Charset.forName("US-ASCII")
    val UTF_16 = Charset.forName("UTF-16")
    val UTF_16BE = Charset.forName("UTF-16BE")
    val UTF_16LE = Charset.forName("UTF-16LE")
}

/** Where an error came from, line by line. */
fun Throwable.printStackTrace(to: PrintWriter) = to.write(stackTraceToString())

fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }

fun NSData.toBytes(): ByteArray {
    val count = length.toInt()
    val out = ByteArray(count)
    if (count > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

fun String.toByteArray(charset: Charset = Charsets.UTF_8): ByteArray = charset.encode(this)

fun ByteArray.toString(charset: Charset): String = charset.decode(this)

fun String(bytes: ByteArray, charset: Charset = Charsets.UTF_8): String = charset.decode(bytes)

fun String(bytes: ByteArray, at: Int, count: Int, charset: Charset = Charsets.UTF_8): String =
    charset.decode(bytes.copyOfRange(at, at + count))

fun charset(name: String): Charset = Charset.forName(name)

fun String(letters: CharArray): String = letters.concatToString()

fun String(letters: CharArray, at: Int, count: Int): String = letters.concatToString(at, at + count)

fun String.lowercase(locale: Locale): String = lowercase()

fun String.uppercase(locale: Locale): String = uppercase()

fun Char.titlecase(locale: Locale): String = titlecase()

fun Char.uppercase(locale: Locale): String = uppercase()

fun Char.lowercase(locale: Locale): String = lowercase()

fun String.codePointAt(at: Int): Int {
    val a = this[at]
    if (a.isHighSurrogate() && at + 1 < length && this[at + 1].isLowSurrogate())
        return 0x10000 + ((a.code - 0xD800) shl 10) + (this[at + 1].code - 0xDC00)
    return a.code
}

fun String.codePointCount(from: Int, to: Int): Int {
    var n = 0
    var i = from
    while (i < to) {
        i += if (codePointAt(i) >= 0x10000) 2 else 1
        n++
    }
    return n
}

fun String.equalsIgnoreCase(other: String?): Boolean = equals(other, ignoreCase = true)

fun StringBuilder.deleteCharAt(at: Int): StringBuilder = deleteAt(at)

fun StringBuilder.delete(from: Int, to: Int): StringBuilder = deleteRange(from, minOf(to, length))

fun StringBuilder.appendCodePoint(code: Int): StringBuilder = append(Character.toChars(code).concatToString())

fun String.format(vararg args: Any?): String = formatText(Locale.getDefault(), this, args)

fun String.format(locale: Locale?, vararg args: Any?): String = formatText(locale, this, args)

fun String.Companion.format(pattern: String, vararg args: Any?): String = formatText(Locale.getDefault(), pattern, args)

fun String.Companion.format(locale: Locale?, pattern: String, vararg args: Any?): String =
    formatText(locale, pattern, args)

val Throwable.localizedMessage: String?
    get() = message

private val safe = ('a'..'z').toSet() + ('A'..'Z') + ('0'..'9') + "-_.~".toSet()

internal fun percent(text: String, keep: String): String {
    val out = StringBuilder()
    for (b in text.encodeToByteArray()) {
        val c = (b.toInt() and 0xFF).toChar()
        if (c.code < 128 && (c in safe || c in keep)) out.append(c)
        else out.append('%').append((b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0'))
    }
    return out.toString()
}

internal fun unpercent(text: String, plus: Boolean): String {
    if ('%' !in text && !(plus && '+' in text)) return text
    val raw = text.encodeToByteArray()
    val out = ByteArray(raw.size)
    var n = 0
    var i = 0
    while (i < raw.size) {
        val c = raw[i].toInt().toChar()
        val hi = if (c == '%' && i + 2 < raw.size) raw[i + 1].toInt().toChar().digitToIntOrNull(16) else null
        val lo = if (hi != null) raw[i + 2].toInt().toChar().digitToIntOrNull(16) else null
        if (hi != null && lo != null) {
            out[n++] = (hi * 16 + lo).toByte()
            i += 3
        } else {
            out[n++] = if (plus && c == '+') ' '.code.toByte() else raw[i]
            i++
        }
    }
    return out.decodeToString(0, n)
}

internal fun escapePath(path: String): String = percent(path, "/!$&'()*+,;=:@")

/** Letters out of bytes as they come, UTF-8 in pieces; any other lettering is read whole. */
internal class Utf8Reader private constructor(private val from: InputStream) : Reader() {
    private val room = ByteArray(16 * 1024)
    private var at = 0
    private var end = 0
    private var second = -1

    private fun next(): Int {
        if (at >= end) {
            end = from.read(room, 0, room.size)
            at = 0
            if (end <= 0) {
                end = 0
                return -1
            }
        }
        return room[at++].toInt() and 0xFF
    }

    override fun read(): Int {
        if (second >= 0) return second.also { second = -1 }
        val a = next()
        if (a < 0x80) return a
        val more = if (a >= 0xF0) 3 else if (a >= 0xE0) 2 else if (a >= 0xC0) 1 else return 0xFFFD
        var code = a and (0x3F shr more)
        repeat(more) {
            val b = next()
            if (b < 0) return 0xFFFD
            code = (code shl 6) or (b and 0x3F)
        }
        if (code == 0xFEFF && !begun) {
            begun = true
            return read()
        }
        begun = true
        if (code < 0x10000) return code
        code -= 0x10000
        second = 0xDC00 + (code and 0x3FF)
        return 0xD800 + (code shr 10)
    }

    private var begun = false

    override fun read(into: CharArray, at: Int, count: Int): Int {
        var n = 0
        while (n < count) {
            // Hands over what has come rather than wait for more.
            if (n > 0 && this.at >= end && second < 0) break
            val c = read()
            if (c < 0) break
            into[at + n++] = c.toChar()
        }
        return if (n == 0 && count > 0) -1 else n
    }

    override fun close() = from.close()

    companion object {
        fun of(from: InputStream, charset: Charset): Reader =
            if (charset == Charsets.UTF_8) Utf8Reader(from)
            else {
                val text by lazy { charset.decode(from.readAllBytes()) }
                object : Reader() {
                    private var at = 0

                    override fun read(into: CharArray, at: Int, count: Int): Int {
                        if (this.at >= text.length) return -1
                        val n = minOf(count, text.length - this.at)
                        for (i in 0 until n) into[at + i] = text[this.at + i]
                        this.at += n
                        return n
                    }

                    override fun close() = from.close()
                }
            }
    }
}

fun String.toBigDecimal(): BigDecimal = BigDecimal(this)

fun String.toBigDecimalOrNull(): BigDecimal? = runCatching { BigDecimal(this) }.getOrNull()

fun Int.toBigDecimal(): BigDecimal = BigDecimal(this)

fun Long.toBigDecimal(): BigDecimal = BigDecimal(this)

fun Double.toBigDecimal(): BigDecimal = BigDecimal(this)

operator fun BigDecimal.plus(o: BigDecimal): BigDecimal = add(o)

operator fun BigDecimal.minus(o: BigDecimal): BigDecimal = subtract(o)

operator fun BigDecimal.times(o: BigDecimal): BigDecimal = multiply(o)

operator fun BigDecimal.div(o: BigDecimal): BigDecimal = divide(o, RoundingMode.HALF_EVEN)

operator fun BigDecimal.rem(o: BigDecimal): BigDecimal = remainder(o)

operator fun BigDecimal.unaryMinus(): BigDecimal = negate()
