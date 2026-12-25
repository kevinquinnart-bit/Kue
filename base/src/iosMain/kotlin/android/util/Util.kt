// v2026.12.25
package android.util

import java.util.TreeMap
import kotlinx.cinterop.useContents
import kue.base.Base64Text
import kue.base.Phone
import org.xmlpull.v1.XmlPullParser
import platform.Foundation.NSLog
import platform.UIKit.UIScreen

object Base64 {
    const val DEFAULT = 0
    const val NO_PADDING = 1
    const val NO_WRAP = 2
    const val URL_SAFE = 8

    fun encodeToString(bytes: ByteArray, flags: Int): String {
        val all = Base64Text.encode(bytes, flags and URL_SAFE != 0, flags and NO_PADDING == 0)
        return if (flags and NO_WRAP != 0) all else all.chunked(76).joinToString("") { it + "\n" }
    }

    fun encode(bytes: ByteArray, flags: Int): ByteArray = encodeToString(bytes, flags).encodeToByteArray()

    fun decode(text: String, flags: Int): ByteArray = Base64Text.decode(text, false)

    fun decode(bytes: ByteArray, flags: Int): ByteArray = decode(bytes.decodeToString(), flags)
}

/** Notes for whoever reads the phone's own log. */
object Log {
    private fun say(tag: String, text: String, why: Throwable?): Int {
        NSLog("%s", (tag + ": " + text + (why?.let { " " + it.stackTraceToString() } ?: "")).replace("%", "%%"))
        return 0
    }

    fun v(tag: String, text: String, why: Throwable? = null): Int = say(tag, text, why)

    fun d(tag: String, text: String, why: Throwable? = null): Int = say(tag, text, why)

    fun i(tag: String, text: String, why: Throwable? = null): Int = say(tag, text, why)

    fun w(tag: String, text: String, why: Throwable? = null): Int = say(tag, text, why)

    fun e(tag: String, text: String, why: Throwable? = null): Int = say(tag, text, why)

    fun getStackTraceString(why: Throwable?): String = why?.stackTraceToString() ?: ""
}

class Size(val width: Int, val height: Int) {
    override fun equals(other: Any?): Boolean = other is Size && other.width == width && other.height == height

    override fun hashCode(): Int = width * 31 + height

    override fun toString(): String = "${width}x$height"
}

class DisplayMetrics {
    val density: Float = UIScreen.mainScreen.scale.toFloat()
    val scaledDensity: Float = density
    val densityDpi: Int = (density * 160).toInt()
    val widthPixels: Int = (Phone.width() * density).toInt()
    val heightPixels: Int = (Phone.height() * density).toInt()

    /** The dots to an inch of this very screen, as its makers give them, counted in the dots the app draws in. */
    val ydpi: Float =
        UIScreen.mainScreen.let { s ->
            val tall = s.nativeBounds.useContents { size.height.toInt() }
            val fine =
                when (tall) {
                    1136,
                    1334,
                    1792,
                    2266 -> 326f
                    1920,
                    2208 -> 401f
                    2340 -> 476f
                    2436,
                    2688,
                    2778 -> 458f
                    2048,
                    2160,
                    2224,
                    2360,
                    2388,
                    2420,
                    2732,
                    2752 -> 264f
                    else -> 460f
                }
            fine * (s.scale / s.nativeScale).toFloat()
        }
    val xdpi: Float = ydpi
}

open class LruCache<K : Any, V : Any>(private val most: Int) {
    private val held = LinkedHashMap<K, V>()
    private var total = 0

    protected open fun sizeOf(key: K, value: V): Int = 1

    fun get(key: K): V? = kue.base.synchronized(this) { held.remove(key)?.also { held[key] = it } }

    fun put(key: K, value: V): V? =
        kue.base.synchronized(this) {
            val was = drop(key)
            held[key] = value
            total += sizeOf(key, value)
            while (total > most && held.isNotEmpty()) drop(held.keys.first())
            was
        }

    private fun drop(key: K): V? = held.remove(key)?.also { total -= sizeOf(key, it) }

    fun remove(key: K): V? = kue.base.synchronized(this) { drop(key) }

    fun evictAll() =
        kue.base.synchronized(this) {
            held.clear()
            total = 0
        }

    fun size(): Int = total

    fun snapshot(): Map<K, V> = held.toMap()
}

class SparseArray<T> {
    private val held = TreeMap<Int, T>()

    operator fun get(at: Int): T? = held[at]

    fun put(at: Int, what: T) {
        held[at] = what
    }

    fun size(): Int = held.size
}

class AttributeSet

object TypedValue {
    const val COMPLEX_UNIT_DIP = 1
    const val COMPLEX_UNIT_SP = 2

    fun applyDimension(unit: Int, value: Float, metrics: DisplayMetrics): Float = value * metrics.density
}

object Xml {
    fun newPullParser(): XmlPullParser = XmlPullParser()
}
