// v2026.12.31
package art.kquinn.kuehome

// What the lights are told, and what they answer. Plain Kotlin, no Android, so every command is checked by the tests.

import java.security.SecureRandom
import kotlin.math.abs

/**
 * What the cheap Bluetooth LED controllers understand. They are sold under hundreds of names and work with the Lotus
 * Lantern, LotusLamp X and duoCo Strip apps. Every command is 9 bytes: 7E, length, command, five values, EF.
 *
 * Sources: the stock Lotus Lantern app's own commands as read out of it (github.com/Rxflex/LotusLantern,
 * docs/PROTOCOL.md) and the Home Assistant ELK-BLEDOM add-on's tested models (github.com/vhsw/elkbledom, models.json).
 */
object Protocol {
    /** Which kind of controller, from the name it shows over Bluetooth. Each kind takes slightly different commands. */
    enum class Kind {
        LOTUS,
        MELK,
        LEDBLE,
        /** Not Bluetooth at all: a letter and three numbers, put into its own words by [Lan]. */
        WIFI,
    }

    /** The start of the names these controllers show. Anything else nearby can still be tried by hand. */
    val knownNames = listOf("ELK", "LED LIGHT STRIP", "XSL-", "MELK", "LEDBLE", "BLEDOM", "MODELX")

    fun known(name: String?): Boolean {
        val n = name?.trim()?.uppercase() ?: return false
        return knownNames.any { n.startsWith(it) }
    }

    fun kindOf(name: String?): Kind {
        val n = name?.trim()?.uppercase().orEmpty()
        return when {
            n.startsWith("WI-FI ") -> Kind.WIFI
            n.startsWith("MELK") || n.startsWith("MODELX") -> Kind.MELK
            n.startsWith("LEDBLE") -> Kind.LEDBLE
            else -> Kind.LOTUS
        }
    }

    /**
     * The Lotus Lantern app scrambles some commands for controllers whose name holds "ELK-*" (the star is in the name).
     */
    fun scrambled(name: String?): Boolean = name?.contains("ELK-*") == true

    private fun wifi(op: Char, a: Int, b: Int = 0, c: Int = 0) =
        byteArrayOf(op.code.toByte(), a.toByte(), b.toByte(), c.toByte())

    private fun frame(vararg b: Int): ByteArray = ByteArray(9) { b[it].toByte() }

    /** On or off. */
    fun power(kind: Kind, on: Boolean): ByteArray =
        when (kind) {
            // The Lotus Lantern app's own: 7E 04 04 on 00 on FF 00 EF.
            Kind.LOTUS ->
                if (on) frame(0x7E, 0x04, 0x04, 0x01, 0x00, 0x01, 0xFF, 0x00, 0xEF)
                else frame(0x7E, 0x04, 0x04, 0x00, 0x00, 0x00, 0xFF, 0x00, 0xEF)
            Kind.MELK ->
                if (on) frame(0x7E, 0x04, 0x04, 0xF0, 0x00, 0x01, 0xFF, 0x00, 0xEF)
                else frame(0x7E, 0x04, 0x04, 0x00, 0x00, 0x00, 0xFF, 0x00, 0xEF)
            Kind.LEDBLE ->
                if (on) frame(0x7E, 0x00, 0x04, 0x01, 0x00, 0x00, 0x00, 0x00, 0xEF)
                else frame(0x7E, 0x00, 0x04, 0x00, 0x00, 0x00, 0xFF, 0x00, 0xEF)
            Kind.WIFI -> wifi('P', if (on) 1 else 0)
        }

    /** White, 0 candle warm to 100 daylight. The Bluetooth ones make it out of colours. */
    fun white(kind: Kind, warmth: Int): ByteArray =
        if (kind == Kind.WIFI) wifi('W', warmth.coerceIn(0, 100))
        else Colours.white(warmth).let { (r, g, b) -> colour(kind, r, g, b) }

    /** A colour, each part 0 to 255. Whites are sent as colours too, so they work on every strip. */
    fun colour(kind: Kind, r: Int, g: Int, b: Int): ByteArray =
        when (kind) {
            Kind.LOTUS -> frame(0x7E, 0x07, 0x05, 0x03, r and 0xFF, g and 0xFF, b and 0xFF, 0x10, 0xEF)
            Kind.MELK -> frame(0x7E, 0x00, 0x05, 0x03, r and 0xFF, g and 0xFF, b and 0xFF, 0x0A, 0xEF)
            Kind.LEDBLE -> frame(0x7E, 0x00, 0x05, 0x03, r and 0xFF, g and 0xFF, b and 0xFF, 0x00, 0xEF)
            Kind.WIFI -> wifi('C', r, g, b)
        }

    /** Brightness, 0 to 100. */
    fun brightness(kind: Kind, percent: Int): ByteArray {
        val p = percent.coerceIn(0, 100)
        return when (kind) {
            Kind.LOTUS -> frame(0x7E, 0x04, 0x01, p, 0x00, 0xFF, 0xFF, 0x00, 0xEF)
            Kind.MELK -> frame(0x7E, 0x04, 0x01, p, 0x01, 0xFF, 0x02, 0x01, 0xEF)
            Kind.LEDBLE -> frame(0x7E, 0x04, 0x01, p, 0xFF, 0x00, 0xFF, 0x00, 0xEF)
            Kind.WIFI -> wifi('B', p)
        }
    }

    /** One of the controller's own built-in effects ([Effect.code] is 0x87 to 0x9C). */
    fun effect(kind: Kind, code: Int): ByteArray =
        when (kind) {
            Kind.LOTUS -> frame(0x7E, 0x05, 0x03, code and 0xFF, 0x03, 0xFF, 0xFF, 0x00, 0xEF)
            Kind.MELK -> frame(0x7E, 0x00, 0x03, code and 0xFF, 0x03, 0xFF, 0xFF, 0x00, 0xEF)
            Kind.LEDBLE -> frame(0x7E, 0x00, 0x03, code and 0xFF, 0x03, 0x00, 0x00, 0x00, 0xEF)
            Kind.WIFI -> wifi('E', code)
        }

    /** How fast an effect runs, 0 to 100. */
    fun speed(kind: Kind, percent: Int): ByteArray {
        val p = percent.coerceIn(0, 100)
        return when (kind) {
            Kind.LOTUS -> frame(0x7E, 0x04, 0x02, p, 0xFF, 0xFF, 0xFF, 0x00, 0xEF)
            Kind.WIFI -> wifi('S', p)
            else -> frame(0x7E, 0x00, 0x02, p, 0x00, 0x00, 0x00, 0x00, 0xEF)
        }
    }

    /** MELK controllers drop the connection unless these two short lines come first. */
    val melkHello: List<ByteArray> = listOf(byteArrayOf(0x7E, 0x07, 0x83.toByte()), byteArrayOf(0x7E, 0x04, 0x04))

    /** The bytes actually sent: scrambled first when the controller needs it (commands 1, 3 and 4 only). */
    fun wire(name: String?, command: ByteArray, random: ByteArray? = null): ByteArray {
        if (!scrambled(name) || command.size != 9) return command
        val cmd = command[2].toInt() and 0xFF
        if (cmd != 1 && cmd != 3 && cmd != 4) return command
        val plain = command.copyOf()
        plain[0] = 0xAA.toByte()
        plain[8] = 0x55
        val rnd = random ?: ByteArray(12).also { SecureRandom().nextBytes(it) }
        return scramble(plain, rnd)
    }

    private val presetKey =
        intArrayOf(0x2A, 0x7F, 0xC1, 0x94, 0x33, 0xDE, 0x45, 0xE0, 0x8B, 0x11, 0x5C, 0xA6, 0x09, 0xF2, 0x7D, 0xB8)

    private fun keystream(rnd: ByteArray): IntArray =
        IntArray(9) { i ->
            val r = { k: Int -> rnd[k % 12].toInt() and 0xFF }
            (((r(i) * 27) and 0xFF) xor
                ((r(i + 3) + 55) and 0xFF) xor
                ((r(i + 7) shr 2) and 0xFF) xor
                ((i * 85) and 0xFF))
        }

    /** 9 bytes in, 21 out: the 9 mixed with a keystream from 12 random bytes, then the 12 masked with a fixed key. */
    fun scramble(plain: ByteArray, rnd: ByteArray): ByteArray {
        val ks = keystream(rnd)
        val out = ByteArray(21)
        for (i in 0 until 9) out[i] = ((plain[i].toInt() and 0xFF) xor ks[i]).toByte()
        for (i in 0 until 12) out[9 + i] = ((rnd[i].toInt() and 0xFF) xor presetKey[i % 16]).toByte()
        return out
    }

    /** The reverse of [scramble], for the tests. */
    fun unscramble(wire: ByteArray): ByteArray {
        val rnd = ByteArray(12) { ((wire[9 + it].toInt() and 0xFF) xor presetKey[it % 16]).toByte() }
        val ks = keystream(rnd)
        return ByteArray(9) { ((wire[it].toInt() and 0xFF) xor ks[it]).toByte() }
    }
}

/** The controllers' own built-in effects, with plain names. */
data class Effect(val code: Int, val name: String)

object Effects {
    val all =
        listOf(
            Effect(0x87, "Jump: red, green, blue"),
            Effect(0x88, "Jump: all colours"),
            Effect(0x89, "Fade: red, green, blue"),
            Effect(0x8A, "Fade: all colours"),
            Effect(0x8B, "Fade: red"),
            Effect(0x8C, "Fade: green"),
            Effect(0x8D, "Fade: blue"),
            Effect(0x8E, "Fade: yellow"),
            Effect(0x8F, "Fade: cyan"),
            Effect(0x90, "Fade: purple"),
            Effect(0x91, "Fade: white"),
            Effect(0x92, "Fade: red and green"),
            Effect(0x93, "Fade: red and blue"),
            Effect(0x94, "Fade: green and blue"),
            Effect(0x95, "Flash: all colours"),
            Effect(0x96, "Flash: red"),
            Effect(0x97, "Flash: green"),
            Effect(0x98, "Flash: blue"),
            Effect(0x99, "Flash: yellow"),
            Effect(0x9A, "Flash: cyan"),
            Effect(0x9B, "Flash: purple"),
            Effect(0x9C, "Flash: white"),
        )

    fun named(code: Int): String = all.firstOrNull { it.code == code }?.name ?: "Effect"
}

/** Colour sums, plain Kotlin so the tests can check them. */
object Colours {
    /** Hue 0 to 360, saturation and value 0 to 1, to red, green and blue 0 to 255. */
    fun hsvToRgb(h: Float, s: Float, v: Float): Triple<Int, Int, Int> {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val c = v * s
        val x = c * (1 - abs(hh % 2f - 1))
        val m = v - c
        val (r, g, b) =
            when (hh.toInt()) {
                0 -> Triple(c, x, 0f)
                1 -> Triple(x, c, 0f)
                2 -> Triple(0f, c, x)
                3 -> Triple(0f, x, c)
                4 -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
        fun to(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return Triple(to(r), to(g), to(b))
    }

    /** Red, green and blue to hue (0 to 360) and saturation (0 to 1). */
    fun rgbToHs(r: Int, g: Int, b: Int): Pair<Float, Float> {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val d = max - min
        val h =
            when {
                d == 0f -> 0f
                max == rf -> 60f * (((gf - bf) / d) % 6f)
                max == gf -> 60f * (((bf - rf) / d) + 2f)
                else -> 60f * (((rf - gf) / d) + 4f)
            }
        return Pair((h + 360f) % 360f, if (max == 0f) 0f else d / max)
    }

    /** White from warm (0) to cool (100), made from red, green and blue so every strip can show it. */
    fun white(warmth: Int): Triple<Int, Int, Int> {
        val t = warmth.coerceIn(0, 100) / 100f
        // Warm candle-like white to a cool daylight white.
        fun mix(a: Int, b: Int) = (a + (b - a) * t + 0.5f).toInt()
        return Triple(mix(255, 200), mix(140, 220), mix(40, 255))
    }

    fun pack(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun r(c: Int) = (c shr 16) and 0xFF

    fun g(c: Int) = (c shr 8) and 0xFF

    fun b(c: Int) = c and 0xFF
}
