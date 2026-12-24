// v2026.12.24
package art.kquinn.kuephone

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs

/**
 * Sums typed into the search box, answered there: + - × ÷ (also x * /), brackets, powers (^), per cent (50% = 0.5) and
 * decimals. Null when what was typed isn't a sum.
 */
object Calc {
    fun answer(typed: String): String? {
        val t = typed.trim()
        if (t.length < 3 || t.none { it.isDigit() } || t.none { it in "+-*/x×÷^%" }) return null
        if (!t.all { it.isDigit() || it in "+-*/x×÷^%().,  " }) return null
        val v =
            runCatching { Parser(t.replace(',', '.').replace('×', '*').replace('x', '*').replace('÷', '/')).whole() }
                .getOrNull() ?: return null
        if (v.isNaN() || v.isInfinite()) return null
        return show(v)
    }

    /** A number as people write it: no ".0" on whole numbers, up to 10 significant figures. */
    fun show(v: Double): String {
        if (v == Math.rint(v) && abs(v) < 1e15) return v.toLong().toString()
        return BigDecimal(v).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    private class Parser(val s: String) {
        var i = 0

        fun whole(): Double {
            val v = sum()
            space()
            require(i == s.length)
            return v
        }

        private fun space() {
            while (i < s.length && s[i] == ' ') i++
        }

        private fun sum(): Double {
            var v = product()
            while (true) {
                space()
                if (i < s.length && (s[i] == '+' || s[i] == '-')) {
                    val op = s[i++]
                    val r = product()
                    v = if (op == '+') v + r else v - r
                } else return v
            }
        }

        private fun product(): Double {
            var v = power()
            while (true) {
                space()
                if (i < s.length && (s[i] == '*' || s[i] == '/')) {
                    val op = s[i++]
                    val r = power()
                    v = if (op == '*') v * r else v / r
                } else return v
            }
        }

        private fun power(): Double {
            val b = unary()
            space()
            if (i < s.length && s[i] == '^') {
                i++
                return Math.pow(b, power())
            }
            return b
        }

        private fun unary(): Double {
            space()
            if (i < s.length && s[i] == '-') {
                i++
                return -unary()
            }
            if (i < s.length && s[i] == '+') {
                i++
                return unary()
            }
            var v = atom()
            space()
            while (i < s.length && s[i] == '%') {
                i++
                v /= 100.0
                space()
            }
            return v
        }

        private fun atom(): Double {
            space()
            require(i < s.length)
            if (s[i] == '(') {
                i++
                val v = sum()
                space()
                require(i < s.length && s[i] == ')')
                i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return s.substring(start, i).toDouble()
        }
    }
}
