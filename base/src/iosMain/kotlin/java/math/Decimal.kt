// v2026.12.25
package java.math

import kotlin.math.abs

enum class RoundingMode {
    UP,
    DOWN,
    CEILING,
    FLOOR,
    HALF_UP,
    HALF_DOWN,
    HALF_EVEN,
    UNNECESSARY,
}

class MathContext(val precision: Int, val roundingMode: RoundingMode = RoundingMode.HALF_UP) {
    companion object {
        val UNLIMITED = MathContext(0)
        val DECIMAL32 = MathContext(7, RoundingMode.HALF_EVEN)
        val DECIMAL64 = MathContext(16, RoundingMode.HALF_EVEN)
        val DECIMAL128 = MathContext(34, RoundingMode.HALF_EVEN)
    }
}

/** A whole number of any length, kept in thousand-millions, the least first. */
class BigInteger internal constructor(private val sign: Int, private val parts: IntArray) : Comparable<BigInteger> {
    constructor(text: String) : this(signOf(text), partsOf(text))

    fun signum(): Int = sign

    fun negate(): BigInteger = BigInteger(-sign, parts)

    fun abs(): BigInteger = BigInteger(abs(sign), parts)

    fun add(o: BigInteger): BigInteger {
        if (sign == 0) return o
        if (o.sign == 0) return this
        if (sign == o.sign) return BigInteger(sign, plus(parts, o.parts))
        val c = compare(parts, o.parts)
        if (c == 0) return ZERO
        return if (c > 0) BigInteger(sign, minus(parts, o.parts)) else BigInteger(o.sign, minus(o.parts, parts))
    }

    fun subtract(o: BigInteger): BigInteger = add(o.negate())

    fun multiply(o: BigInteger): BigInteger {
        if (sign == 0 || o.sign == 0) return ZERO
        val out = LongArray(parts.size + o.parts.size + 1)
        for (i in parts.indices) {
            var carry = 0L
            for (j in o.parts.indices) {
                val now = out[i + j] + parts[i].toLong() * o.parts[j] + carry
                out[i + j] = now % BASE
                carry = now / BASE
            }
            var k = i + o.parts.size
            while (carry > 0) {
                val now = out[k] + carry
                out[k++] = now % BASE
                carry = now / BASE
            }
        }
        return BigInteger(sign * o.sign, trim(IntArray(out.size) { out[it].toInt() }))
    }

    fun divideAndRemainder(o: BigInteger): Array<BigInteger> {
        if (o.sign == 0) throw ArithmeticException("BigInteger divide by zero")
        if (sign == 0 || compare(parts, o.parts) < 0) return arrayOf(ZERO, this)
        val by = BigInteger(1, o.parts)
        val out = IntArray(parts.size)
        var rest = ZERO
        for (i in parts.indices.reversed()) {
            rest =
                BigInteger(
                    if (rest.sign == 0 && parts[i] == 0) 0 else 1,
                    trim(intArrayOf(parts[i]) + (if (rest.sign == 0) IntArray(0) else rest.parts)),
                )
            var low = 0
            var high = BASE - 1
            while (low < high) {
                val mid = ((low.toLong() + high + 1) / 2).toInt()
                if (by.multiply(valueOf(mid.toLong())) <= rest) low = mid else high = mid - 1
            }
            out[i] = low
            if (low > 0) rest = rest.subtract(by.multiply(valueOf(low.toLong())))
        }
        val q = trim(out)
        return arrayOf(
            BigInteger(if (q.isEmpty()) 0 else sign * o.sign, q),
            if (rest.sign == 0) ZERO else BigInteger(sign, rest.parts),
        )
    }

    fun divide(o: BigInteger): BigInteger = divideAndRemainder(o)[0]

    fun remainder(o: BigInteger): BigInteger = divideAndRemainder(o)[1]

    fun mod(o: BigInteger): BigInteger = remainder(o).let { if (it.sign < 0) it.add(o) else it }

    fun pow(n: Int): BigInteger {
        var out = ONE
        var b = this
        var left = n
        while (left > 0) {
            if (left and 1 == 1) out = out.multiply(b)
            b = b.multiply(b)
            left = left shr 1
        }
        return out
    }

    fun toLong(): Long = toString().toLongOrNull() ?: toString().toDouble().toLong()

    fun toInt(): Int = toLong().toInt()

    fun toDouble(): Double = toString().toDouble()

    override fun compareTo(other: BigInteger): Int =
        if (sign != other.sign) sign.compareTo(other.sign) else sign * compare(parts, other.parts)

    override fun equals(other: Any?): Boolean = other is BigInteger && compareTo(other) == 0

    override fun hashCode(): Int = parts.contentHashCode() * sign

    override fun toString(): String {
        if (sign == 0) return "0"
        val out = StringBuilder(if (sign < 0) "-" else "")
        out.append(parts.last())
        for (i in parts.size - 2 downTo 0) out.append(parts[i].toString().padStart(9, '0'))
        return out.toString()
    }

    companion object {
        private const val BASE = 1_000_000_000
        val ZERO = BigInteger(0, IntArray(0))
        val ONE = valueOf(1)
        val TEN = valueOf(10)

        fun valueOf(n: Long): BigInteger = BigInteger(n.toString())

        private fun signOf(text: String): Int =
            if (text.trimStart('-', '+').all { it == '0' }) 0 else if (text.startsWith("-")) -1 else 1

        private fun partsOf(text: String): IntArray {
            val d = text.trimStart('-', '+')
            if (d.isEmpty() || d.any { it !in '0'..'9' }) throw NumberFormatException("For input string: \"$text\"")
            return trim(d.reversed().chunked(9).map { it.reversed().toInt() }.toIntArray())
        }

        private fun trim(p: IntArray): IntArray {
            var n = p.size
            while (n > 0 && p[n - 1] == 0) n--
            return if (n == p.size) p else p.copyOf(n)
        }

        private fun compare(a: IntArray, b: IntArray): Int {
            if (a.size != b.size) return a.size.compareTo(b.size)
            for (i in a.indices.reversed()) if (a[i] != b[i]) return a[i].compareTo(b[i])
            return 0
        }

        private fun plus(a: IntArray, b: IntArray): IntArray {
            val out = IntArray(maxOf(a.size, b.size) + 1)
            var carry = 0
            for (i in out.indices) {
                val now = (a.getOrElse(i) { 0 }) + (b.getOrElse(i) { 0 }) + carry
                out[i] = if (now >= BASE) now - BASE else now
                carry = if (now >= BASE) 1 else 0
            }
            return trim(out)
        }

        private fun minus(a: IntArray, b: IntArray): IntArray {
            val out = IntArray(a.size)
            var borrow = 0
            for (i in a.indices) {
                val now = a[i] - (b.getOrElse(i) { 0 }) - borrow
                out[i] = if (now < 0) now + BASE else now
                borrow = if (now < 0) 1 else 0
            }
            return trim(out)
        }
    }
}

/** An exact number: [unscaled] with its point [scale] places in from the right. */
class BigDecimal(private val unscaled: BigInteger, private val scale: Int = 0) : Number(), Comparable<BigDecimal> {
    constructor(text: String) : this(whole(text), places(text))

    constructor(n: Int) : this(BigInteger.valueOf(n.toLong()), 0)

    constructor(n: Long) : this(BigInteger.valueOf(n), 0)

    constructor(x: Double) : this(x.toString())

    fun scale(): Int = scale

    fun unscaledValue(): BigInteger = unscaled

    fun precision(): Int = if (unscaled.signum() == 0) 1 else unscaled.abs().toString().length

    fun signum(): Int = unscaled.signum()

    fun negate(): BigDecimal = BigDecimal(unscaled.negate(), scale)

    fun negate(mc: MathContext): BigDecimal = negate().round(mc)

    fun abs(): BigDecimal = BigDecimal(unscaled.abs(), scale)

    fun abs(mc: MathContext): BigDecimal = abs().round(mc)

    private fun at(places: Int): BigInteger =
        if (places == scale) unscaled else unscaled.multiply(BigInteger.TEN.pow(places - scale))

    fun add(o: BigDecimal): BigDecimal = maxOf(scale, o.scale).let { BigDecimal(at(it).add(o.at(it)), it) }

    fun add(o: BigDecimal, mc: MathContext): BigDecimal = add(o).round(mc)

    fun subtract(o: BigDecimal): BigDecimal = add(o.negate())

    fun subtract(o: BigDecimal, mc: MathContext): BigDecimal = subtract(o).round(mc)

    fun multiply(o: BigDecimal): BigDecimal = BigDecimal(unscaled.multiply(o.unscaled), scale + o.scale)

    fun multiply(o: BigDecimal, mc: MathContext): BigDecimal = multiply(o).round(mc)

    fun divide(o: BigDecimal, mc: MathContext): BigDecimal {
        if (o.signum() == 0) throw ArithmeticException("Division by zero")
        val best = scale - o.scale
        if (signum() == 0) return BigDecimal(BigInteger.ZERO, best)
        val more = maxOf(0, mc.precision + 3 + o.precision() - precision())
        val (q, r) = unscaled.multiply(BigInteger.TEN.pow(more)).divideAndRemainder(o.unscaled)
        // What is left over counts when the last digit is rounded.
        val exact =
            BigDecimal(
                q.multiply(BigInteger.TEN)
                    .add(
                        BigInteger.valueOf(
                            if (r.signum() == 0) 0
                            else (q.signum().let { if (it == 0) signum() * o.signum() else it }).toLong()
                        )
                    ),
                best + more + 1,
            )
        var out = exact.round(mc)
        if (r.signum() == 0)
            while (out.scale > best) {
                val (whole, rest) = out.unscaled.divideAndRemainder(BigInteger.TEN)
                if (rest.signum() != 0) break
                out = BigDecimal(whole, out.scale - 1)
            }
        return out
    }

    fun divide(o: BigDecimal, places: Int, how: RoundingMode): BigDecimal {
        if (o.signum() == 0) throw ArithmeticException("Division by zero")
        val shift = places + o.scale - scale
        val top = if (shift >= 0) unscaled.multiply(BigInteger.TEN.pow(shift)) else unscaled
        val bottom = if (shift >= 0) o.unscaled else o.unscaled.multiply(BigInteger.TEN.pow(-shift))
        return BigDecimal(rounded(top, bottom, how), places)
    }

    fun divide(o: BigDecimal, how: RoundingMode): BigDecimal = divide(o, scale, how)

    fun divide(o: BigDecimal): BigDecimal =
        divide(o, MathContext.DECIMAL128).stripTrailingZeros().let {
            if (it.scale < scale - o.scale) it.setScale(scale - o.scale) else it
        }

    fun remainder(o: BigDecimal): BigDecimal {
        val s = maxOf(scale, o.scale)
        return BigDecimal(at(s).remainder(o.at(s)), s)
    }

    fun pow(n: Int): BigDecimal = BigDecimal(unscaled.pow(n), scale * n)

    fun pow(n: Int, mc: MathContext): BigDecimal {
        if (n >= 0) return pow(n).round(mc)
        return ONE.divide(pow(-n), mc)
    }

    fun sqrt(mc: MathContext): BigDecimal {
        if (signum() < 0) throw ArithmeticException("Attempted square root of negative BigDecimal")
        if (signum() == 0) return BigDecimal(BigInteger.ZERO, scale / 2)
        val inside = MathContext(mc.precision + 6, RoundingMode.HALF_EVEN)
        val even = if ((precision() - scale) % 2 == 0) precision() - scale else precision() - scale + 1
        val near = BigDecimal(unscaled, scale + even)
        var x = BigDecimal(kotlin.math.sqrt(near.toDouble()))
        val half = BigDecimal("0.5")
        repeat(6) { x = x.add(near.divide(x, inside)).multiply(half, inside) }
        val out = BigDecimal(x.unscaled, x.scale - even / 2).round(mc)
        return if (out.multiply(out).compareTo(this) == 0) out.stripTrailingZeros() else out
    }

    fun round(mc: MathContext): BigDecimal {
        val over = precision() - mc.precision
        if (mc.precision == 0 || over <= 0) return this
        val out = BigDecimal(rounded(unscaled, BigInteger.TEN.pow(over), mc.roundingMode), scale - over)
        return if (out.precision() > mc.precision) out.round(mc) else out
    }

    fun setScale(places: Int): BigDecimal = setScale(places, RoundingMode.UNNECESSARY)

    fun setScale(places: Int, how: RoundingMode): BigDecimal =
        if (places >= scale) BigDecimal(at(places), places)
        else BigDecimal(rounded(unscaled, BigInteger.TEN.pow(scale - places), how), places)

    fun movePointRight(n: Int): BigDecimal =
        BigDecimal(unscaled, scale - n).let { if (it.scale < 0) it.setScale(0) else it }

    fun movePointLeft(n: Int): BigDecimal = movePointRight(-n)

    fun stripTrailingZeros(): BigDecimal {
        if (signum() == 0) return ZERO
        var u = unscaled
        var s = scale
        while (true) {
            val (q, r) = u.divideAndRemainder(BigInteger.TEN)
            if (r.signum() != 0) return BigDecimal(u, s)
            u = q
            s--
        }
    }

    fun max(o: BigDecimal): BigDecimal = if (this >= o) this else o

    fun min(o: BigDecimal): BigDecimal = if (this <= o) this else o

    fun toPlainString(): String {
        val d = unscaled.abs().toString()
        val sign = if (signum() < 0) "-" else ""
        if (scale <= 0) return sign + if (signum() == 0) "0" else d + "0".repeat(-scale)
        val p = d.padStart(scale + 1, '0')
        return sign + p.substring(0, p.length - scale) + "." + p.substring(p.length - scale)
    }

    fun toBigInteger(): BigInteger = setScale(0, RoundingMode.DOWN).unscaled

    fun intValueExact(): Int = toLong().toInt()

    fun longValueExact(): Long = toLong()

    override fun toDouble(): Double = "${unscaled}E${-scale}".toDouble()

    override fun toFloat(): Float = toDouble().toFloat()

    override fun toLong(): Long = toBigInteger().toLong()

    override fun toInt(): Int = toLong().toInt()

    override fun toShort(): Short = toInt().toShort()

    override fun toByte(): Byte = toInt().toByte()

    override fun compareTo(other: BigDecimal): Int = maxOf(scale, other.scale).let { at(it).compareTo(other.at(it)) }

    override fun equals(other: Any?): Boolean =
        other is BigDecimal && other.scale == scale && other.unscaled == unscaled

    override fun hashCode(): Int = 31 * unscaled.hashCode() + scale

    override fun toString(): String {
        val d = unscaled.abs().toString()
        val power = -scale.toLong() + d.length - 1
        if (scale >= 0 && power >= -6) return toPlainString()
        val sign = if (signum() < 0) "-" else ""
        return sign +
            d[0] +
            (if (d.length > 1) "." + d.substring(1) else "") +
            "E" +
            (if (power >= 0) "+" else "") +
            power
    }

    companion object {
        val ZERO = BigDecimal(0)
        val ONE = BigDecimal(1)
        val TEN = BigDecimal(10)

        fun valueOf(n: Long): BigDecimal = BigDecimal(n)

        fun valueOf(n: Long, scale: Int): BigDecimal = BigDecimal(BigInteger.valueOf(n), scale)

        fun valueOf(x: Double): BigDecimal = BigDecimal(x.toString())

        private val shape = Regex("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?")

        private fun whole(text: String): BigInteger {
            if (!shape.matches(text)) throw NumberFormatException("not a number: $text")
            return BigInteger(text.substringBefore('e').substringBefore('E').replace(".", ""))
        }

        private fun places(text: String): Int {
            val e = text.indexOfFirst { it == 'e' || it == 'E' }
            val body = if (e < 0) text else text.substring(0, e)
            return body.substringAfter('.', "").length - if (e < 0) 0 else text.substring(e + 1).toInt()
        }

        private fun rounded(top: BigInteger, bottom: BigInteger, how: RoundingMode): BigInteger {
            val (q, r) = top.divideAndRemainder(bottom)
            if (r.signum() == 0) return q
            val sign = top.signum() * bottom.signum()
            val half = r.abs().add(r.abs()).compareTo(bottom.abs())
            val away =
                when (how) {
                    RoundingMode.UP -> true
                    RoundingMode.DOWN -> false
                    RoundingMode.CEILING -> sign > 0
                    RoundingMode.FLOOR -> sign < 0
                    RoundingMode.HALF_UP -> half >= 0
                    RoundingMode.HALF_DOWN -> half > 0
                    RoundingMode.HALF_EVEN -> half > 0 || half == 0 && q.remainder(BigInteger.valueOf(2)).signum() != 0
                    RoundingMode.UNNECESSARY -> throw ArithmeticException("Rounding necessary")
                }
            return if (away) q.add(BigInteger.valueOf(sign.toLong())) else q
        }
    }
}
