// v2026.12.25
package org.json

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

open class JSONException(message: String?) : Exception(message)

private fun plain(e: JsonElement?): Any? =
    when {
        e == null -> null
        e.isJsonNull -> JSONObject.NULL
        e.isJsonObject ->
            JSONObject().also { o -> e.asJsonObject.entrySet().forEach { o.put(it.key, plain(it.value)) } }
        e.isJsonArray -> JSONArray().also { a -> e.asJsonArray.forEach { a.put(plain(it)) } }
        else ->
            e.asJsonPrimitive.let {
                if (it.isBoolean) it.asBoolean else if (it.isString) it.asString else whole(it.asNumber)
            }
    }

private fun whole(n: Number): Number = if (n is Long && n in Int.MIN_VALUE..Int.MAX_VALUE) n.toInt() else n

private fun parsed(text: String): JsonElement =
    try {
        JsonParser.parseString(text)
    } catch (e: RuntimeException) {
        throw JSONException(e.message)
    }

private fun written(v: Any?): String =
    when (v) {
        null,
        JSONObject.NULL -> "null"
        is JSONObject,
        is JSONArray,
        is Boolean -> v.toString()
        is Number -> v.toString().removeSuffix(".0")
        else -> JsonPrimitive(v.toString()).toString()
    }

class JSONObject() {
    constructor(text: String) : this() {
        val e = parsed(text)
        if (!e.isJsonObject) throw JSONException("not a JSONObject")
        e.asJsonObject.entrySet().forEach { put(it.key, plain(it.value)) }
    }

    constructor(from: Map<*, *>) : this() {
        for ((k, v) in from) put(k.toString(), v)
    }

    private val all = LinkedHashMap<String, Any?>()

    fun put(name: String, value: Any?): JSONObject = apply {
        if (value == null) all.remove(name) else all[name] = value
    }

    fun putOpt(name: String?, value: Any?): JSONObject = apply { if (name != null && value != null) put(name, value) }

    fun has(name: String): Boolean = name in all

    fun isNull(name: String): Boolean = all[name].let { it == null || it === NULL }

    fun remove(name: String): Any? = all.remove(name)

    fun keys(): Iterator<String> = all.keys.toList().iterator()

    fun length(): Int = all.size

    fun names(): JSONArray? = if (all.isEmpty()) null else JSONArray(all.keys.toList())

    fun opt(name: String): Any? = all[name]

    fun get(name: String): Any = all[name] ?: throw JSONException("No value for $name")

    fun optString(name: String, other: String = ""): String = all[name]?.toString() ?: other

    fun getString(name: String): String = get(name).toString()

    fun optInt(name: String, other: Int = 0): Int =
        optDouble(name, Double.NaN).let { if (it.isNaN()) other else it.toInt() }

    fun getInt(name: String): Int = getDouble(name).toInt()

    fun optLong(name: String, other: Long = 0): Long =
        (all[name] as? Number)?.toLong()
            ?: all[name]?.toString()?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
            ?: other

    fun getLong(name: String): Long =
        get(name).let {
            (it as? Number)?.toLong() ?: it.toString().toLongOrNull() ?: throw JSONException("$name is not a long")
        }

    fun optDouble(name: String, other: Double = Double.NaN): Double =
        (all[name] as? Number)?.toDouble() ?: all[name]?.toString()?.toDoubleOrNull() ?: other

    fun getDouble(name: String): Double =
        get(name).let {
            (it as? Number)?.toDouble()
                ?: it.toString().toDoubleOrNull()
                ?: throw JSONException("$name is not a number")
        }

    fun optBoolean(name: String, other: Boolean = false): Boolean =
        all[name].let {
            it as? Boolean
                ?: if (it.toString().equals("true", true)) true
                else if (it.toString().equals("false", true)) false else other
        }

    fun getBoolean(name: String): Boolean =
        get(name).let {
            it as? Boolean ?: it.toString().toBooleanStrictOrNull() ?: throw JSONException("$name is not a boolean")
        }

    fun optJSONObject(name: String): JSONObject? = all[name] as? JSONObject

    fun getJSONObject(name: String): JSONObject =
        get(name) as? JSONObject ?: throw JSONException("$name is not a JSONObject")

    fun optJSONArray(name: String): JSONArray? = all[name] as? JSONArray

    fun getJSONArray(name: String): JSONArray =
        get(name) as? JSONArray ?: throw JSONException("$name is not a JSONArray")

    override fun toString(): String =
        all.entries.joinToString(",", "{", "}") { JsonPrimitive(it.key).toString() + ":" + written(it.value) }

    fun toString(spaces: Int): String = toString()

    companion object {
        val NULL: Any =
            object {
                override fun toString(): String = "null"
            }
    }
}

class JSONArray() {
    constructor(text: String) : this() {
        val e = parsed(text)
        if (!e.isJsonArray) throw JSONException("not a JSONArray")
        e.asJsonArray.forEach { put(plain(it)) }
    }

    constructor(from: Collection<*>) : this() {
        from.forEach { put(it) }
    }

    private val all = ArrayList<Any?>()

    fun put(value: Any?): JSONArray = apply { all += value }

    fun length(): Int = all.size

    fun opt(at: Int): Any? = all.getOrNull(at)

    fun get(at: Int): Any = all.getOrNull(at) ?: throw JSONException("Index $at out of range [0..${all.size})")

    fun isNull(at: Int): Boolean = opt(at).let { it == null || it === JSONObject.NULL }

    fun optString(at: Int, other: String = ""): String = opt(at)?.toString() ?: other

    fun getString(at: Int): String = get(at).toString()

    fun optInt(at: Int, other: Int = 0): Int =
        (opt(at) as? Number)?.toInt() ?: opt(at)?.toString()?.toIntOrNull() ?: other

    fun getInt(at: Int): Int = (get(at) as? Number)?.toInt() ?: get(at).toString().toInt()

    fun optLong(at: Int, other: Long = 0): Long =
        (opt(at) as? Number)?.toLong() ?: opt(at)?.toString()?.toLongOrNull() ?: other

    fun getLong(at: Int): Long = (get(at) as? Number)?.toLong() ?: get(at).toString().toLong()

    fun optDouble(at: Int, other: Double = Double.NaN): Double =
        (opt(at) as? Number)?.toDouble() ?: opt(at)?.toString()?.toDoubleOrNull() ?: other

    fun getDouble(at: Int): Double = (get(at) as? Number)?.toDouble() ?: get(at).toString().toDouble()

    fun optBoolean(at: Int, other: Boolean = false): Boolean = opt(at) as? Boolean ?: other

    fun getBoolean(at: Int): Boolean = get(at) as? Boolean ?: get(at).toString().toBooleanStrict()

    fun optJSONObject(at: Int): JSONObject? = opt(at) as? JSONObject

    fun getJSONObject(at: Int): JSONObject = get(at) as? JSONObject ?: throw JSONException("$at is not a JSONObject")

    fun optJSONArray(at: Int): JSONArray? = opt(at) as? JSONArray

    fun getJSONArray(at: Int): JSONArray = get(at) as? JSONArray ?: throw JSONException("$at is not a JSONArray")

    override fun toString(): String = all.joinToString(",", "[", "]") { written(it) }
}
