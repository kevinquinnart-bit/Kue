// v2026.12.25
package com.google.gson.stream

import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.Reader
import java.io.Writer

class MalformedJsonException(message: String) : IOException(message)

enum class JsonToken {
    BEGIN_ARRAY,
    END_ARRAY,
    BEGIN_OBJECT,
    END_OBJECT,
    NAME,
    STRING,
    NUMBER,
    BOOLEAN,
    NULL,
    END_DOCUMENT,
}

/** JSON read piece by piece, for files too long to hold whole. */
class JsonReader(private val from: Reader) : Closeable {
    var isLenient: Boolean = false

    var strictness: Strictness
        get() = if (isLenient) Strictness.LENIENT else Strictness.LEGACY_STRICT
        set(to) {
            isLenient = to == Strictness.LENIENT
        }

    private val room = CharArray(16 * 1024)
    private var at = 0
    private var end = 0
    private val stack = ArrayList<Char>()
    private var after = false
    private var named = false
    private var next: JsonToken? = null
    private var held = ""
    private var begun = false

    private fun look(): Int {
        if (at >= end) {
            end = maxOf(from.read(room, 0, room.size), 0)
            at = 0
            if (end == 0) return -1
        }
        return room[at].code
    }

    private fun take(): Int = look().also { if (it >= 0) at++ }

    private fun gap(): Int {
        while (true) {
            val c = look()
            if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code || c == 0xFEFF) at++ else return c
        }
    }

    private fun wrong(why: String): Nothing = throw MalformedJsonException("$why at path $path")

    val path: String
        get() = "$" + stack.joinToString("") { if (it == '[') "[]" else "." }

    fun peek(): JsonToken = next ?: find().also { next = it }

    private fun find(): JsonToken {
        var c = gap()
        val inside = stack.lastOrNull()
        if (inside == null) {
            if (c < 0)
                return if (begun) JsonToken.END_DOCUMENT
                else if (isLenient) JsonToken.END_DOCUMENT else throw EOFException("End of input")
            if (begun) wrong("Use lenient mode")
            begun = true
        } else if (named) {
            if (c != ':'.code) wrong("Expected ':'")
            at++
            c = gap()
            named = false
        } else {
            if (c == (if (inside == '[') ']' else '}').code) {
                at++
                return if (inside == '[') JsonToken.END_ARRAY else JsonToken.END_OBJECT
            }
            if (after) {
                if (c != ','.code && c != ';'.code)
                    wrong(if (inside == '[') "Unterminated array" else "Unterminated object")
                at++
                c = gap()
                if (c == (if (inside == '[') ']' else '}').code) {
                    at++
                    return if (inside == '[') JsonToken.END_ARRAY else JsonToken.END_OBJECT
                }
            }
            if (inside == '{') {
                held = if (c == '"'.code || c == '\''.code) words(take()) else bare()
                return JsonToken.NAME
            }
        }
        when (c) {
            -1 -> throw EOFException("End of input at path $path")
            '['.code -> {
                at++
                return JsonToken.BEGIN_ARRAY
            }
            '{'.code -> {
                at++
                return JsonToken.BEGIN_OBJECT
            }
            '"'.code,
            '\''.code -> {
                held = words(take())
                return JsonToken.STRING
            }
        }
        held = bare()
        return when {
            held == "null" -> JsonToken.NULL
            held == "true" || held == "false" -> JsonToken.BOOLEAN
            held.isNotEmpty() && (held[0] == '-' || held[0].isDigit()) && held.toDoubleOrNull() != null ->
                JsonToken.NUMBER
            isLenient && held.isNotEmpty() -> JsonToken.STRING
            else -> wrong("Expected value")
        }
    }

    private fun bare(): String {
        val out = StringBuilder()
        while (true) {
            val c = look()
            if (c < 0 || c.toChar() in " \n\r\t,:;[]{}\"'/\\=#") return out.toString()
            out.append(c.toChar())
            at++
        }
    }

    private fun words(quote: Int): String {
        val out = StringBuilder()
        while (true) {
            val c = take()
            when (c) {
                -1 -> wrong("Unterminated string")
                quote -> return out.toString()
                '\\'.code ->
                    when (val e = take()) {
                        'n'.code -> out.append('\n')
                        't'.code -> out.append('\t')
                        'r'.code -> out.append('\r')
                        'b'.code -> out.append('\b')
                        'f'.code -> out.append('\u000C')
                        'u'.code -> {
                            var n = 0
                            repeat(4) {
                                n =
                                    n * 16 +
                                        (take()
                                            .let { if (it < 0) -1 else it.toChar().digitToIntOrNull(16) ?: -1 }
                                            .also { if (it < 0) wrong("Malformed Unicode escape") })
                            }
                            out.append(n.toChar())
                        }
                        -1 -> wrong("Unterminated escape sequence")
                        else -> out.append(e.toChar())
                    }
                else -> out.append(c.toChar())
            }
        }
    }

    private fun want(what: JsonToken) {
        val got = peek()
        if (got != what) throw IllegalStateException("Expected $what but was $got at path $path")
        next = null
    }

    private fun valued() {
        after = true
    }

    fun beginObject() {
        want(JsonToken.BEGIN_OBJECT)
        stack += '{'
        after = false
    }

    fun endObject() {
        want(JsonToken.END_OBJECT)
        stack.removeAt(stack.size - 1)
        valued()
    }

    fun beginArray() {
        want(JsonToken.BEGIN_ARRAY)
        stack += '['
        after = false
    }

    fun endArray() {
        want(JsonToken.END_ARRAY)
        stack.removeAt(stack.size - 1)
        valued()
    }

    fun hasNext(): Boolean =
        peek().let { it != JsonToken.END_OBJECT && it != JsonToken.END_ARRAY && it != JsonToken.END_DOCUMENT }

    fun nextName(): String {
        want(JsonToken.NAME)
        named = true
        return held
    }

    fun nextString(): String {
        val kind = peek()
        if (kind != JsonToken.STRING && kind != JsonToken.NUMBER && kind != JsonToken.BOOLEAN)
            throw IllegalStateException("Expected a string but was $kind at path $path")
        next = null
        valued()
        return held
    }

    fun nextBoolean(): Boolean {
        want(JsonToken.BOOLEAN)
        valued()
        return held == "true"
    }

    fun nextNull() {
        want(JsonToken.NULL)
        valued()
    }

    fun nextDouble(): Double = nextString().toDouble()

    fun nextLong(): Long = nextString().let { it.toLongOrNull() ?: it.toDouble().toLong() }

    fun nextInt(): Int = nextLong().toInt()

    fun skipValue() {
        var deep = 0
        do {
            when (peek()) {
                JsonToken.BEGIN_ARRAY -> {
                    beginArray()
                    deep++
                }
                JsonToken.BEGIN_OBJECT -> {
                    beginObject()
                    deep++
                }
                JsonToken.END_ARRAY -> {
                    endArray()
                    deep--
                }
                JsonToken.END_OBJECT -> {
                    endObject()
                    deep--
                }
                JsonToken.NAME -> {
                    nextName()
                    continue
                }
                JsonToken.NULL -> nextNull()
                JsonToken.END_DOCUMENT -> return
                else -> nextString()
            }
        } while (deep > 0 || named)
    }

    override fun close() = from.close()
}

/** JSON written piece by piece. */
class JsonWriter(private val out: Writer) : Closeable {
    private val stack = ArrayList<Char>()
    private var any = ArrayList<Boolean>()
    private var named = false

    private fun gap() {
        if (named) {
            named = false
            return
        }
        if (any.isNotEmpty()) {
            if (any.last()) out.write(",")
            any[any.size - 1] = true
        }
    }

    private fun open(c: Char): JsonWriter = apply {
        gap()
        stack += c
        any += false
        out.write(c.toString())
    }

    private fun shut(c: Char): JsonWriter = apply {
        stack.removeAt(stack.size - 1)
        any.removeAt(any.size - 1)
        out.write(c.toString())
    }

    fun beginObject(): JsonWriter = open('{')

    fun endObject(): JsonWriter = shut('}')

    fun beginArray(): JsonWriter = open('[')

    fun endArray(): JsonWriter = shut(']')

    fun name(to: String): JsonWriter = apply {
        gap()
        out.write(JsonPrimitive(to).toString() + ":")
        named = true
    }

    private fun raw(text: String): JsonWriter = apply {
        gap()
        out.write(text)
    }

    fun value(to: String?): JsonWriter = raw(to?.let { JsonPrimitive(it).toString() } ?: "null")

    fun value(to: Long): JsonWriter = raw(to.toString())

    fun value(to: Double): JsonWriter = raw(to.toString())

    fun value(to: Boolean): JsonWriter = raw(to.toString())

    fun value(to: Number?): JsonWriter = raw(to?.toString() ?: "null")

    fun nullValue(): JsonWriter = raw("null")

    fun flush() = out.flush()

    override fun close() = out.close()
}
