// v2026.12.30
package com.google.gson

import com.google.gson.reflect.Type
import com.google.gson.stream.JsonReader
import java.io.Reader
import java.io.Writer
import java.lang.Class
import kotlin.math.abs
import kotlin.math.floor
import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray as PlainArray
import kotlinx.serialization.json.JsonElement as Plain
import kotlinx.serialization.json.JsonNull as PlainNull
import kotlinx.serialization.json.JsonObject as PlainObject
import kotlinx.serialization.json.JsonPrimitive as PlainValue
import kotlinx.serialization.serializer
import kotlinx.serialization.serializerOrNull

/**
 * An app's own kinds of thing to JSON and back, as Gson does it on Android: what isn't known is passed over, and what
 * is missing is left empty rather than refused.
 */
class Gson internal constructor(private val nulls: Boolean, private val pretty: Boolean) {
    constructor() : this(false, false)

    fun newBuilder(): GsonBuilder = GsonBuilder(nulls, pretty)

    fun toJson(what: Any?): String = toJsonTree(what).let { if (pretty) pretty(it, 0) else it.toString() }

    fun toJson(what: Any?, to: Writer) = to.write(toJson(what))

    fun toJsonTree(what: Any?): JsonElement =
        when (what) {
            null -> JsonNull
            is JsonElement -> what
            is String -> JsonPrimitive(what)
            is Number -> JsonPrimitive(what)
            is Boolean -> JsonPrimitive(what)
            is Char -> JsonPrimitive(what)
            is Enum<*> -> JsonPrimitive(what.name)
            is Map<*, *> ->
                JsonObject().also { o ->
                    for ((k, v) in what) if (v != null || nulls) o.add(k.toString(), toJsonTree(v))
                }
            is Iterable<*> -> JsonArray().also { a -> what.forEach { a.add(toJsonTree(it)) } }
            is Array<*> -> JsonArray().also { a -> what.forEach { a.add(toJsonTree(it)) } }
            is IntArray -> JsonArray().also { a -> what.forEach { a.add(it) } }
            is LongArray -> JsonArray().also { a -> what.forEach { a.add(it) } }
            is DoubleArray -> JsonArray().also { a -> what.forEach { a.add(it) } }
            is FloatArray -> JsonArray().also { a -> what.forEach { a.add(it) } }
            else -> from(way.encodeToJsonElement(kind(what::class), what))
        }

    @Suppress("UNCHECKED_CAST")
    @OptIn(InternalSerializationApi::class)
    private fun kind(of: KClass<*>): KSerializer<Any> =
        (of as KClass<Any>).serializerOrNull() ?: throw IllegalArgumentException("no way to save a " + of.simpleName)

    fun <T : Any> fromJson(text: String?, kind: Class<T>): T? = text?.let { fromJson(JsonParser.parseString(it), kind) }

    fun <T : Any> fromJson(from: Reader, kind: Class<T>): T? = fromJson(JsonParser.parseReader(from), kind)

    /** Words, numbers, lists and maps of them, for what is asked for as no kind in particular. */
    private fun loose(what: JsonElement?): Any? =
        when {
            what == null || what.isJsonNull -> null
            what.isJsonObject -> what.asJsonObject.entrySet().associate { (k, v) -> k to loose(v) }
            what.isJsonArray -> what.asJsonArray.map { loose(it) }
            else ->
                what.asJsonPrimitive.let {
                    if (it.isBoolean) it.asBoolean else if (it.isNumber) it.asDouble else it.asString
                }
        }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> fromJson(what: JsonElement?, kind: Class<T>): T? =
        if (kind.kotlin == Map::class || kind.kotlin == List::class || kind.kotlin == Any::class) loose(what) as T?
        else
            read(
                what,
                if (
                    kind.kotlin == JsonObject::class ||
                        kind.kotlin == JsonElement::class ||
                        kind.kotlin == JsonArray::class
                )
                    null
                else own(kind),
            )
                as T?

    @Suppress("UNCHECKED_CAST")
    fun <T> fromJson(text: String?, type: Type): T? =
        (if (text == null) null else read(JsonParser.parseString(text), way(type))) as T?

    @Suppress("UNCHECKED_CAST")
    fun <T> fromJson(from: Reader, type: Type): T? = read(JsonParser.parseReader(from), way(type)) as T?

    @Suppress("UNCHECKED_CAST") fun <T> fromJson(what: JsonElement?, type: Type): T? = read(what, way(type)) as T?

    @Suppress("UNCHECKED_CAST")
    fun <T> fromJson(from: JsonReader, type: Type): T? = read(JsonParser.parseReader(from), way(type)) as T?

    private fun own(kind: Class<*>): KSerializer<out Any?> =
        when (kind.kotlin) {
            String::class -> String.serializer()
            Int::class -> Int.serializer()
            Long::class -> Long.serializer()
            Double::class -> Double.serializer()
            Float::class -> Float.serializer()
            Boolean::class -> Boolean.serializer()
            else -> kind(kind.kotlin)
        }

    private fun way(type: Any): KSerializer<out Any?> =
        when (type) {
            is Type.Of -> way.serializersModule.serializer(type.type)
            is Type.Made -> {
                val parts = type.parts.map { way(it) }
                when (type.kind.kotlin) {
                    Map::class,
                    HashMap::class,
                    LinkedHashMap::class -> MapSerializer(parts[0], parts[1])
                    Set::class,
                    HashSet::class -> SetSerializer(parts[0])
                    else -> ListSerializer(parts[0])
                }
            }
            is Class<*> -> own(type)
            is KType -> way.serializersModule.serializer(type)
            else -> throw IllegalArgumentException("no way to read $type")
        }

    private fun read(what: JsonElement?, how: KSerializer<out Any?>?): Any? {
        if (what == null || what.isJsonNull) return null
        if (how == null) return what
        try {
            return way.decodeFromJsonElement(how, filled(to(what), how.descriptor))
        } catch (e: IllegalArgumentException) {
            throw JsonSyntaxException(e.message, e)
        }
    }

    /** Puts an empty value where one is missing and has nothing of its own to fall back on. */
    private fun filled(what: Plain, d: SerialDescriptor): Plain {
        if (what is PlainNull) return what
        return when (d.kind) {
            StructureKind.LIST ->
                if (what is PlainArray)
                    PlainArray(
                        what
                            .map { if (it is PlainNull) it else filled(it, d.getElementDescriptor(0)) }
                            .filter { it !is PlainNull || d.getElementDescriptor(0).isNullable }
                    )
                else what
            StructureKind.MAP ->
                if (what is PlainObject) PlainObject(what.mapValues { filled(it.value, d.getElementDescriptor(1)) })
                else what
            StructureKind.CLASS -> {
                if (what !is PlainObject) return what
                val out = LinkedHashMap<String, Plain>(what)
                for (i in 0 until d.elementsCount) {
                    val name = d.getElementName(i)
                    val has = out[name]
                    val part = d.getElementDescriptor(i)
                    if (has != null && has !is PlainNull) out[name] = filled(has, part)
                    else if (!d.isElementOptional(i)) out[name] = if (part.isNullable) PlainNull else empty(part)
                }
                PlainObject(out)
            }
            else -> what
        }
    }

    private fun empty(d: SerialDescriptor): Plain =
        when (d.kind) {
            PrimitiveKind.STRING,
            PrimitiveKind.CHAR -> PlainValue("")
            PrimitiveKind.BOOLEAN -> PlainValue(false)
            is PrimitiveKind -> PlainValue(0)
            StructureKind.LIST -> PlainArray(emptyList())
            SerialKind.ENUM -> PlainValue(d.getElementName(0))
            is StructureKind -> filled(PlainObject(emptyMap()), d)
            else -> PlainNull
        }

    private fun from(p: Plain): JsonElement =
        when (p) {
            is PlainNull -> JsonNull
            is PlainObject ->
                JsonObject().also { o -> for ((k, v) in p) if (v !is PlainNull || nulls) o.add(k, from(v)) }
            is PlainArray -> JsonArray(p.size).also { a -> p.forEach { a.add(from(it)) } }
            is PlainValue ->
                if (p.isString) JsonPrimitive(p.content)
                else if (p.content == "true" || p.content == "false") JsonPrimitive(p.content == "true")
                else JsonPrimitive.raw(p.content)
        }

    private fun to(e: JsonElement): Plain =
        when (e) {
            is JsonObject -> PlainObject(e.entrySet().associate { it.key to to(it.value) })
            is JsonArray -> PlainArray(e.map { to(it) })
            is JsonPrimitive ->
                if (e.isBoolean) PlainValue(e.asBoolean)
                else if (e.isString) PlainValue(e.asString) else whole(e.asString)
            else -> PlainNull
        }

    /** A whole number written as 5.0 is read as 5, as Gson does for a whole kind of number. */
    private fun whole(text: String): Plain =
        text.toLongOrNull()?.let { PlainValue(it) }
            ?: text.toDouble().let {
                if (it == floor(it) && abs(it) < 1e15) PlainValue(it.toLong()) else PlainValue(it)
            }

    private fun pretty(e: JsonElement, deep: Int): String {
        val pad = "  ".repeat(deep + 1)
        val back = "  ".repeat(deep)
        return when {
            e is JsonObject && e.size() > 0 ->
                e.entrySet().joinToString(",\n", "{\n", "\n$back}") {
                    pad + JsonPrimitive(it.key) + ": " + pretty(it.value, deep + 1)
                }
            e is JsonArray && e.size() > 0 -> e.joinToString(",\n", "[\n", "\n$back]") { pad + pretty(it, deep + 1) }
            else -> e.toString()
        }
    }

    private companion object {
        val way = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            encodeDefaults = true
            explicitNulls = false
            allowSpecialFloatingPointValues = true
            allowStructuredMapKeys = true
        }
    }
}

class GsonBuilder internal constructor(private var nulls: Boolean, private var pretty: Boolean) {
    constructor() : this(false, false)

    fun serializeNulls(): GsonBuilder = apply { nulls = true }

    fun setPrettyPrinting(): GsonBuilder = apply { pretty = true }

    fun disableHtmlEscaping(): GsonBuilder = this

    fun setLenient(): GsonBuilder = this

    fun create(): Gson = Gson(nulls, pretty)
}
