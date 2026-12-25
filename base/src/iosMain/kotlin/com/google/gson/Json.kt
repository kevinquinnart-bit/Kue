// v2026.12.25
package com.google.gson

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.io.Reader
import java.io.StringReader
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.math.floor

open class JsonParseException(message: String?, cause: Throwable? = null) : RuntimeException(message, cause)

open class JsonSyntaxException(message: String?, cause: Throwable? = null) : JsonParseException(message, cause)

open class JsonIOException(message: String?, cause: Throwable? = null) : JsonParseException(message, cause)

/** One piece of JSON. */
abstract class JsonElement {
    abstract fun deepCopy(): JsonElement

    val isJsonArray: Boolean
        get() = this is JsonArray

    val isJsonObject: Boolean
        get() = this is JsonObject

    val isJsonPrimitive: Boolean
        get() = this is JsonPrimitive

    val isJsonNull: Boolean
        get() = this is JsonNull

    val asJsonObject: JsonObject
        get() = this as? JsonObject ?: throw IllegalStateException("Not a JSON Object: $this")

    val asJsonArray: JsonArray
        get() = this as? JsonArray ?: throw IllegalStateException("Not a JSON Array: $this")

    val asJsonPrimitive: JsonPrimitive
        get() = this as? JsonPrimitive ?: throw IllegalStateException("Not a JSON Primitive: $this")

    open val asString: String
        get() = throw UnsupportedOperationException(this::class.simpleName)

    open val asBoolean: Boolean
        get() = throw UnsupportedOperationException(this::class.simpleName)

    open val asNumber: Number
        get() = throw UnsupportedOperationException(this::class.simpleName)

    open val asDouble: Double
        get() = throw UnsupportedOperationException(this::class.simpleName)

    val asFloat: Float
        get() = asDouble.toFloat()

    open val asLong: Long
        get() = throw UnsupportedOperationException(this::class.simpleName)

    val asInt: Int
        get() = asLong.toInt()

    val asShort: Short
        get() = asLong.toShort()

    val asByte: Byte
        get() = asLong.toByte()

    val asBigDecimal: BigDecimal
        get() = BigDecimal(asString)

    val asBigInteger: BigInteger
        get() = BigInteger(asString)

    override fun toString(): String = StringBuilder().also { write(it) }.toString()

    internal abstract fun write(out: StringBuilder)

    internal companion object {
        fun quote(out: StringBuilder, text: String) {
            out.append('"')
            for (c in text) when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\u2028' -> out.append("\\u2028")
                '\u2029' -> out.append("\\u2029")
                else -> if (c < ' ') out.append("\\u").append(c.code.toString(16).padStart(4, '0')) else out.append(c)
            }
            out.append('"')
        }
    }
}

object JsonNull : JsonElement() {
    val INSTANCE: JsonNull
        get() = this

    override fun deepCopy(): JsonElement = this

    override fun write(out: StringBuilder) {
        out.append("null")
    }
}

class JsonPrimitive private constructor(private val value: Any, private val number: Boolean) : JsonElement() {
    constructor(value: String) : this(value, false)

    constructor(value: Number) : this(value, true)

    constructor(value: Boolean) : this(value, false)

    constructor(value: Char) : this(value.toString(), false)

    val isString: Boolean
        get() = value is String && !number

    val isNumber: Boolean
        get() = number

    val isBoolean: Boolean
        get() = value is Boolean

    override fun deepCopy(): JsonElement = this

    override val asString: String
        get() = value.toString()

    override val asBoolean: Boolean
        get() = value as? Boolean ?: value.toString().equals("true", true)

    override val asDouble: Double
        get() = (value as? Number)?.toDouble() ?: value.toString().toDouble()

    override val asLong: Long
        get() =
            (value as? Number)?.toLong()
                ?: value.toString().let {
                    it.toLongOrNull()
                        ?: it.toDouble().also { d -> if (d != floor(d)) throw NumberFormatException(it) }.toLong()
                }

    override val asNumber: Number
        get() = value as? Number ?: value.toString().let { it.toLongOrNull() ?: it.toDouble() }

    override fun write(out: StringBuilder) {
        if (isString) quote(out, value as String) else out.append(value.toString())
    }

    override fun equals(other: Any?): Boolean =
        other is JsonPrimitive &&
            other.number == number &&
            (other.value == value || number && other.value.toString() == value.toString())

    override fun hashCode(): Int = value.toString().hashCode()

    internal companion object {
        /** A number kept as it was written, so nothing of it is lost. */
        fun raw(text: String): JsonPrimitive = JsonPrimitive(text, true)
    }
}

class JsonArray(size: Int = 8) : JsonElement(), Iterable<JsonElement> {
    private val all = ArrayList<JsonElement>(size)

    fun size(): Int = all.size

    val isEmpty: Boolean
        get() = all.isEmpty()

    fun isEmpty(): Boolean = all.isEmpty()

    operator fun get(at: Int): JsonElement = all[at]

    fun add(what: JsonElement?) {
        all += what ?: JsonNull
    }

    fun add(what: String?) = add(what?.let { JsonPrimitive(it) })

    fun add(what: Number?) = add(what?.let { JsonPrimitive(it) })

    fun add(what: Boolean?) = add(what?.let { JsonPrimitive(it) })

    fun addAll(more: JsonArray) {
        all += more.all
    }

    fun set(at: Int, what: JsonElement?): JsonElement = all.set(at, what ?: JsonNull)

    fun remove(at: Int): JsonElement = all.removeAt(at)

    fun remove(what: JsonElement): Boolean = all.remove(what)

    fun contains(what: JsonElement): Boolean = what in all

    override fun iterator(): MutableIterator<JsonElement> = all.iterator()

    override fun deepCopy(): JsonArray = JsonArray(all.size).also { c -> all.forEach { c.add(it.deepCopy()) } }

    override val asString: String
        get() = all.single().asString

    override val asDouble: Double
        get() = all.single().asDouble

    override val asLong: Long
        get() = all.single().asLong

    override val asBoolean: Boolean
        get() = all.single().asBoolean

    override fun write(out: StringBuilder) {
        out.append('[')
        all.forEachIndexed { i, e ->
            if (i > 0) out.append(',')
            e.write(out)
        }
        out.append(']')
    }

    override fun equals(other: Any?): Boolean = other is JsonArray && other.all == all

    override fun hashCode(): Int = all.hashCode()
}

class JsonObject : JsonElement() {
    private val all = LinkedHashMap<String, JsonElement>()

    fun size(): Int = all.size

    val isEmpty: Boolean
        get() = all.isEmpty()

    operator fun get(name: String): JsonElement? = all[name]

    fun has(name: String): Boolean = name in all

    fun add(name: String, what: JsonElement?) {
        all[name] = what ?: JsonNull
    }

    fun addProperty(name: String, value: String?) = add(name, value?.let { JsonPrimitive(it) })

    fun addProperty(name: String, value: Number?) = add(name, value?.let { JsonPrimitive(it) })

    fun addProperty(name: String, value: Boolean?) = add(name, value?.let { JsonPrimitive(it) })

    fun remove(name: String): JsonElement? = all.remove(name)

    fun entrySet(): MutableSet<MutableMap.MutableEntry<String, JsonElement>> = all.entries

    fun keySet(): MutableSet<String> = all.keys

    fun asMap(): MutableMap<String, JsonElement> = all

    fun getAsJsonObject(name: String): JsonObject? =
        all[name]?.let { it as? JsonObject ?: throw ClassCastException("not an object: $name") }

    fun getAsJsonArray(name: String): JsonArray? =
        all[name]?.let { it as? JsonArray ?: throw ClassCastException("not a list: $name") }

    fun getAsJsonPrimitive(name: String): JsonPrimitive? =
        all[name]?.let { it as? JsonPrimitive ?: throw ClassCastException("not a value: $name") }

    override fun deepCopy(): JsonObject = JsonObject().also { c -> all.forEach { (k, v) -> c.add(k, v.deepCopy()) } }

    override fun write(out: StringBuilder) {
        out.append('{')
        var first = true
        for ((k, v) in all) {
            if (!first) out.append(',')
            first = false
            quote(out, k)
            out.append(':')
            v.write(out)
        }
        out.append('}')
    }

    override fun equals(other: Any?): Boolean = other is JsonObject && other.all == all

    override fun hashCode(): Int = all.hashCode()
}

object JsonParser {
    fun parseString(text: String?): JsonElement =
        parseReader(StringReader(text ?: throw JsonSyntaxException("nothing to read")))

    fun parseReader(from: Reader): JsonElement {
        val r = JsonReader(from)
        r.isLenient = true
        try {
            val out = parseReader(r)
            if (!out.isJsonNull && r.peek() != JsonToken.END_DOCUMENT)
                throw JsonSyntaxException("Did not consume the entire document.")
            return out
        } catch (e: MalformedJsonException) {
            throw JsonSyntaxException(e.message, e)
        } catch (e: IOException) {
            throw JsonIOException(e.message, e)
        }
    }

    fun parseReader(r: JsonReader): JsonElement =
        when (r.peek()) {
            JsonToken.END_DOCUMENT -> JsonNull
            JsonToken.BEGIN_OBJECT -> {
                val o = JsonObject()
                r.beginObject()
                while (r.hasNext()) o.add(r.nextName(), parseReader(r))
                r.endObject()
                o
            }
            JsonToken.BEGIN_ARRAY -> {
                val a = JsonArray()
                r.beginArray()
                while (r.hasNext()) a.add(parseReader(r))
                r.endArray()
                a
            }
            JsonToken.STRING -> JsonPrimitive(r.nextString())
            JsonToken.NUMBER -> JsonPrimitive.raw(r.nextString())
            JsonToken.BOOLEAN -> JsonPrimitive(r.nextBoolean())
            else -> {
                r.nextNull()
                JsonNull
            }
        }
}
