// v2026.12.25
package kue.base

/** Bytes as 64 letters and signs, and back. */
object Base64Text {
    private const val PLAIN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val back =
        IntArray(128) { -1 }
            .also { b ->
                PLAIN.forEachIndexed { i, c -> b[c.code] = i }
                URL.forEachIndexed { i, c -> b[c.code] = i }
            }

    fun encode(bytes: ByteArray, url: Boolean, pad: Boolean): String {
        val signs = if (url) URL else PLAIN
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i < bytes.size) {
            val left = bytes.size - i
            val n =
                ((bytes[i].toInt() and 0xFF) shl 16) or
                    (if (left > 1) (bytes[i + 1].toInt() and 0xFF) shl 8 else 0) or
                    (if (left > 2) bytes[i + 2].toInt() and 0xFF else 0)
            out.append(signs[n shr 18]).append(signs[(n shr 12) and 63])
            if (left > 1) out.append(signs[(n shr 6) and 63]) else if (pad) out.append('=')
            if (left > 2) out.append(signs[n and 63]) else if (pad) out.append('=')
            i += 3
        }
        return out.toString()
    }

    fun decode(text: String, loose: Boolean): ByteArray {
        val out = ByteArray(text.length * 3 / 4 + 3)
        var n = 0
        var bits = 0
        var held = 0
        for (c in text) {
            if (c == '=') break
            val v = if (c.code < 128) back[c.code] else -1
            if (v < 0) {
                if (loose || c == '\n' || c == '\r' || c == ' ') continue
                throw IllegalArgumentException("bad base-64")
            }
            held = (held shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[n++] = (held shr bits).toByte()
                held = held and ((1 shl bits) - 1)
            }
        }
        return out.copyOf(n)
    }
}
