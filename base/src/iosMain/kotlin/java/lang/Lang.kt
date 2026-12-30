// v2026.12.30
package java.lang

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.math.ln
import kotlin.math.pow
import kotlin.native.concurrent.ThreadLocal
import kotlin.random.Random
import kotlin.reflect.KClass
import kotlinx.cinterop.convert
import kue.base.nowMillis
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSLog
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow

/** Something to run. */
fun interface Runnable {
    fun run()
}

typealias Exception = kotlin.Exception

open class InterruptedException(message: String? = null) : kotlin.Exception(message)

open class SecurityException(message: String? = null, cause: Throwable? = null) : RuntimeException(message, cause)

open class ClassNotFoundException(message: String? = null) : kotlin.Exception(message)

open class LinkageError(message: String? = null) : Error(message)

open class ReflectiveOperationException(message: String? = null) : kotlin.Exception(message)

/** A kind of thing, by name: enough for intents, services and saved data. */
class Class<T>(val kotlin: KClass<*>) {
    val simpleName: String
        get() = kotlin.simpleName ?: ""

    val name: String
        get() = kotlin.qualifiedName ?: simpleName

    val canonicalName: String?
        get() = kotlin.qualifiedName

    fun isInstance(what: Any?): Boolean = kotlin.isInstance(what)

    override fun equals(other: Any?): Boolean = other is Class<*> && other.kotlin == kotlin

    override fun hashCode(): Int = kotlin.hashCode()

    override fun toString(): String = "class $name"
}

object System {
    private val properties = HashMap<String, String>()

    fun currentTimeMillis(): Long = nowMillis()

    fun nanoTime(): Long = (NSProcessInfo.processInfo.systemUptime * 1e9).toLong()

    fun getenv(name: String): String? = null

    fun getProperty(name: String): String? = properties[name]

    fun getProperty(name: String, other: String): String = properties[name] ?: other

    fun setProperty(name: String, value: String): String? = properties.put(name, value)

    fun lineSeparator(): String = "\n"

    fun identityHashCode(what: Any?): Int = what?.hashCode() ?: 0

    fun gc() {}

    fun exit(code: Int) {
        platform.posix.exit(code)
    }

    fun arraycopy(from: Any, at: Int, to: Any, put: Int, count: Int) {
        when (from) {
            is ByteArray -> from.copyInto(to as ByteArray, put, at, at + count)
            is ShortArray -> from.copyInto(to as ShortArray, put, at, at + count)
            is IntArray -> from.copyInto(to as IntArray, put, at, at + count)
            is LongArray -> from.copyInto(to as LongArray, put, at, at + count)
            is FloatArray -> from.copyInto(to as FloatArray, put, at, at + count)
            is DoubleArray -> from.copyInto(to as DoubleArray, put, at, at + count)
            is CharArray -> from.copyInto(to as CharArray, put, at, at + count)
            is Array<*> ->
                @Suppress("UNCHECKED_CAST") (from as Array<Any?>).copyInto(to as Array<Any?>, put, at, at + count)
            else -> throw IllegalArgumentException("not an array")
        }
    }
}

typealias Void = androidx.activity.result.contract.Void

class Runtime private constructor() {
    fun availableProcessors(): Int = NSProcessInfo.processInfo.activeProcessorCount.toInt()

    fun maxMemory(): Long = NSProcessInfo.processInfo.physicalMemory.toLong() / 2

    fun totalMemory(): Long = maxMemory()

    fun freeMemory(): Long = maxMemory() / 2

    fun exit(code: Int) = System.exit(code)

    companion object {
        private val one = Runtime()

        fun getRuntime(): Runtime = one
    }
}

object Math {
    const val PI = kotlin.math.PI

    fun round(x: Float): Int = kotlin.math.floor(x + 0.5f).toInt()

    fun round(x: Double): Long = kotlin.math.floor(x + 0.5).toLong()

    fun rint(x: Double): Double = kotlin.math.round(x)

    fun max(a: Int, b: Int): Int = maxOf(a, b)

    fun max(a: Long, b: Long): Long = maxOf(a, b)

    fun max(a: Float, b: Float): Float = maxOf(a, b)

    fun max(a: Double, b: Double): Double = maxOf(a, b)

    fun min(a: Int, b: Int): Int = minOf(a, b)

    fun min(a: Long, b: Long): Long = minOf(a, b)

    fun min(a: Float, b: Float): Float = minOf(a, b)

    fun min(a: Double, b: Double): Double = minOf(a, b)

    fun abs(x: Int): Int = kotlin.math.abs(x)

    fun abs(x: Long): Long = kotlin.math.abs(x)

    fun abs(x: Float): Float = kotlin.math.abs(x)

    fun abs(x: Double): Double = kotlin.math.abs(x)

    fun sqrt(x: Double): Double = kotlin.math.sqrt(x)

    fun pow(x: Double, y: Double): Double = x.pow(y)

    fun sin(x: Double): Double = kotlin.math.sin(x)

    fun cos(x: Double): Double = kotlin.math.cos(x)

    fun tan(x: Double): Double = kotlin.math.tan(x)

    fun asin(x: Double): Double = kotlin.math.asin(x)

    fun acos(x: Double): Double = kotlin.math.acos(x)

    fun atan(x: Double): Double = kotlin.math.atan(x)

    fun atan2(y: Double, x: Double): Double = kotlin.math.atan2(y, x)

    fun hypot(x: Double, y: Double): Double = kotlin.math.hypot(x, y)

    fun tanh(x: Double): Double = kotlin.math.tanh(x)

    fun exp(x: Double): Double = kotlin.math.exp(x)

    fun log(x: Double): Double = ln(x)

    fun log10(x: Double): Double = kotlin.math.log10(x)

    fun ceil(x: Double): Double = kotlin.math.ceil(x)

    fun floor(x: Double): Double = kotlin.math.floor(x)

    fun toRadians(x: Double): Double = x / 180.0 * PI

    fun toDegrees(x: Double): Double = x * 180.0 / PI

    fun random(): Double = Random.nextDouble()

    fun floorMod(a: Int, b: Int): Int = a.mod(b)

    fun floorMod(a: Long, b: Long): Long = a.mod(b)

    fun floorDiv(a: Int, b: Int): Int = a.floorDiv(b)

    fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)
}

object Integer {
    const val MAX_VALUE = Int.MAX_VALUE
    const val MIN_VALUE = Int.MIN_VALUE

    fun parseInt(text: String): Int = text.toInt()

    fun parseInt(text: String, radix: Int): Int = text.toInt(radix)

    fun toHexString(x: Int): String = x.toUInt().toString(16)

    fun toBinaryString(x: Int): String = x.toUInt().toString(2)

    fun bitCount(x: Int): Int = x.countOneBits()

    fun highestOneBit(x: Int): Int = x.takeHighestOneBit()

    fun numberOfTrailingZeros(x: Int): Int = x.countTrailingZeroBits()

    fun compare(a: Int, b: Int): Int = a.compareTo(b)
}

object Character {
    fun isLetter(c: Char): Boolean = c.isLetter()

    fun isDigit(c: Char): Boolean = c.isDigit()

    fun isLetterOrDigit(c: Char): Boolean = c.isLetterOrDigit()

    fun isWhitespace(c: Char): Boolean = c.isWhitespace()

    fun isUpperCase(c: Char): Boolean = c.isUpperCase()

    fun toUpperCase(c: Char): Char = c.uppercaseChar()

    fun toLowerCase(c: Char): Char = c.lowercaseChar()

    fun getNumericValue(c: Char): Int = c.digitToIntOrNull(36) ?: -1

    fun toChars(code: Int): CharArray =
        if (code < 0x10000) charArrayOf(code.toChar())
        else {
            val c = code - 0x10000
            charArrayOf((0xD800 + (c shr 10)).toChar(), (0xDC00 + (c and 0x3FF)).toChar())
        }

    fun isValidCodePoint(code: Int): Boolean = code in 0..0x10FFFF

    fun charCount(code: Int): Int = if (code >= 0x10000) 2 else 1

    const val MIN_HIGH_SURROGATE = '\uD800'

    fun isSpaceChar(c: Char): Boolean =
        c.category == CharCategory.SPACE_SEPARATOR ||
            c.category == CharCategory.LINE_SEPARATOR ||
            c.category == CharCategory.PARAGRAPH_SEPARATOR

    /** What kind of sign it is, by the numbers below. */
    fun getType(c: Char): Int = c.category.ordinal

    const val UPPERCASE_LETTER: Byte = 1
    const val LOWERCASE_LETTER: Byte = 2
    const val TITLECASE_LETTER: Byte = 3
    const val MODIFIER_LETTER: Byte = 4
    const val OTHER_LETTER: Byte = 5
    const val DECIMAL_DIGIT_NUMBER: Byte = 9
    const val LETTER_NUMBER: Byte = 10
    const val OTHER_NUMBER: Byte = 11
}

/** Work on its own thread. */
open class Thread(private val task: Runnable?, var name: String) : Runnable {
    constructor() : this(null, "kue")

    constructor(name: String) : this(null, name)

    constructor(task: Runnable?) : this(task, "kue")

    var isDaemon: Boolean = true
    var priority: Int = 5
    var uncaughtExceptionHandler: UncaughtExceptionHandler? = null
    private val stopping = AtomicBoolean(false)
    private val over = NSCondition()
    private var done = false
    private var begun = false

    val isInterrupted: Boolean
        get() = stopping.load()

    val isAlive: Boolean
        get() = begun && !done

    val id: Long
        get() = hashCode().toLong()

    val stackTrace: Array<StackTraceElement>
        get() = emptyArray()

    override fun run() {
        task?.run()
    }

    fun start() {
        begun = true
        val me = this
        val thread = NSThread {
            now = me
            try {
                run()
            } catch (e: Throwable) {
                (uncaughtExceptionHandler ?: everywhere)?.uncaughtException(me, e) ?: throw e
            } finally {
                over.lock()
                done = true
                over.broadcast()
                over.unlock()
            }
        }
        thread.setName(name)
        thread.setStackSize(ROOM.convert())
        thread.start()
    }

    fun interrupt() {
        stopping.store(true)
    }

    fun join() = join(0)

    fun join(millis: Long) {
        val end = if (millis <= 0) null else NSDate.dateWithTimeIntervalSinceNow(millis / 1000.0)
        over.lock()
        while (!done && begun) if (end == null) over.wait() else if (!over.waitUntilDate(end)) break
        over.unlock()
    }

    fun interface UncaughtExceptionHandler {
        fun uncaughtException(thread: Thread, error: Throwable)
    }

    companion object {
        const val MIN_PRIORITY = 1
        const val NORM_PRIORITY = 5
        const val MAX_PRIORITY = 10
        internal var everywhere: UncaughtExceptionHandler? = null

        fun currentThread(): Thread = now ?: Thread(if (NSThread.isMainThread) "main" else "kue").also { now = it }

        fun sleep(millis: Long) {
            NSThread.sleepForTimeInterval(millis / 1000.0)
            if (now?.stopping?.exchange(false) == true) throw InterruptedException()
        }

        fun interrupted(): Boolean = now?.stopping?.exchange(false) == true

        fun setDefaultUncaughtExceptionHandler(handler: UncaughtExceptionHandler?) {
            everywhere = handler
            // As on Android, the app stops once the handler has written it down: left open, its page would never move
            // again.
            setUnhandledExceptionHook {
                NSLog("%s", "KueStopped: " + it.stackTraceToString().take(3_000).replace("%", "%%"))
                handler?.uncaughtException(currentThread(), it)
                terminateWithUnhandledException(it)
            }
        }

        fun getDefaultUncaughtExceptionHandler(): UncaughtExceptionHandler? = everywhere
    }
}

/** Room for each thread's own work. */
private const val ROOM = 1024 * 1024

@ThreadLocal private var now: Thread? = null

class StackTraceElement(val className: String, val methodName: String, val fileName: String?, val lineNumber: Int)
