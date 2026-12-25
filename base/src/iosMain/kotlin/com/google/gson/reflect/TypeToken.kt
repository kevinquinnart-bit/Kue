// v2026.12.25
package com.google.gson.reflect

import java.lang.Class
import kotlin.reflect.KType
import kotlin.reflect.typeOf

/** What a piece of saved data is to be read as. */
sealed class Type {
    internal class Of(val type: KType) : Type()

    internal class Made(val kind: Class<*>, val parts: List<Any>) : Type()
}

class TypeToken<T> internal constructor(val type: Type) {
    @PublishedApi internal constructor(type: KType) : this(Type.Of(type))

    companion object {
        /** [parts] are kinds or other tokens' types. */
        fun getParameterized(kind: Class<*>, vararg parts: Any): TypeToken<*> =
            TypeToken<Any?>(Type.Made(kind, parts.toList()))
    }
}

inline fun <reified T> typeTokenOf(): TypeToken<T> = TypeToken(typeOf<T>())
