// v2026.12.25
package org.jaudiotagger.audio.mp3

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.AudioHeader
import org.jaudiotagger.tag.Held
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.ID3v1Tag
import org.jaudiotagger.tag.images.AndroidArtwork

/** An MP3: a block of details at its start (ID3v2), its sound, and maybe an old block at its end (ID3v1). */
class MP3File internal constructor(file: File, b: ByteArray) : AudioFile(file, b) {
    override val kind = Tag.Kind.ID3
    private var from = 0
    private var to = b.size
    private var old: ID3v1Tag? = null

    init {
        if (b.size >= 128 && b[to - 128] == 'T'.code.toByte() && b.word(to - 128, 3) == "TAG") {
            old = ID3v1Tag(b.copyOfRange(to - 128, to))
            to -= 128
        }
        while (from + 10 <= b.size && b.word(from, 3) == "ID3") {
            val size = b.seven(from + 6)
            if (tag == null) tag = runCatching { read(b, from, size) }.getOrNull()
            from += 10 + size + (if (b[from + 5].toInt() and 0x10 != 0) 10 else 0)
        }
        from = from.coerceAtMost(to)
    }

    fun hasID3v1Tag(): Boolean = old != null

    fun setID3v1Tag(to: ID3v1Tag?) {
        old = to
    }

    internal fun bare() {
        old = null
    }

    override val audioHeader: AudioHeader by lazy { header() }

    private fun header(): AudioHeader {
        var i = from
        while (i + 4 < to) {
            val f = Frame.at(bytes, i)
            if (f == null || i + f.long + 4 < to && Frame.at(bytes, i + f.long) == null) {
                i++
                continue
            }
            val x = i + 4 + (if (f.first) (if (f.one) 17 else 32) else (if (f.one) 9 else 17))
            val word = bytes.word(x, 4)
            val said =
                if (word == "Xing" || word == "Info") if (bytes.four(x + 4) and 1 != 0) bytes.four(x + 8) else 0
                else if (bytes.word(i + 36, 4) == "VBRI") bytes.four(i + 50) else 0
            val seconds = if (said > 0) said.toDouble() * f.samples / f.rate else (to - i) * 8.0 / (f.kbps * 1000)
            val average = if (said > 0 && seconds > 0) ((to - i) * 8 / seconds / 1000).toInt() else f.kbps
            return AudioHeader(
                (seconds + 0.5).toInt(),
                average,
                word == "Xing" || bytes.word(i + 36, 4) == "VBRI",
                false,
                "MPEG-" + (if (f.first) "1" else "2") + " Layer 3",
            )
        }
        return AudioHeader(0, 0, false, false, "MPEG-1 Layer 3")
    }

    override fun made(): ByteArray {
        val sound = bytes.copyOfRange(from, to)
        val head = tag?.takeIf { !it.isEmpty }?.let { write(it) } ?: ByteArray(0)
        val end = old?.raw ?: ByteArray(0)
        from = head.size
        to = head.size + sound.size
        return head + sound + end
    }

    private class Frame(val long: Int, val kbps: Int, val rate: Int, val first: Boolean, val one: Boolean) {
        val samples = if (first) 1152 else 576

        companion object {
            private val ONE = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
            private val TWO = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
            private val RATES = intArrayOf(44100, 48000, 32000)

            fun at(b: ByteArray, i: Int): Frame? {
                if (i + 4 > b.size) return null
                val h = b.four(i)
                if ((h ushr 21) and 0x7FF != 0x7FF) return null
                val version = (h ushr 19) and 3
                val bit = (h ushr 12) and 15
                val rate = (h ushr 10) and 3
                if (version == 1 || (h ushr 17) and 3 != 1 || bit !in 1..14 || rate == 3) return null
                val first = version == 3
                val hz = RATES[rate] / (if (first) 1 else if (version == 2) 2 else 4)
                val kbps = (if (first) ONE else TWO)[bit]
                val long = (if (first) 144 else 72) * kbps * 1000 / hz + ((h ushr 9) and 1)
                return Frame(long, kbps, hz, first, (h ushr 6) and 3 == 3)
            }
        }
    }

    private companion object {
        val LATIN: Charset = Charset.forName("ISO-8859-1")
        /** The older three-letter names, and the newer names for the same thing. */
        val OLD =
            mapOf(
                "TT2" to "TIT2",
                "TP1" to "TPE1",
                "TAL" to "TALB",
                "TP2" to "TPE2",
                "TYE" to "TYER",
                "TRK" to "TRCK",
                "TPA" to "TPOS",
                "TCO" to "TCON",
                "TCM" to "TCOM",
                "TXT" to "TEXT",
                "TP3" to "TPE3",
                "TPB" to "TPUB",
                "COM" to "COMM",
                "ULT" to "USLT",
                "TBP" to "TBPM",
                "TRC" to "TSRC",
                "TT1" to "TIT1",
                "TLA" to "TLAN",
                "TOR" to "TORY",
                "TXX" to "TXXX",
                "PIC" to "APIC",
                "TDRC" to "TYER",
                "TDOR" to "TORY",
            )

        fun ByteArray.word(i: Int, n: Int): String =
            if (i < 0 || i + n > size) ""
            else CharArray(n) { (this[i + it].toInt() and 0xFF).toChar() }.concatToString()

        fun ByteArray.four(i: Int): Int =
            if (i + 4 > size) 0
            else
                ((this[i].toInt() and 0xFF) shl 24) or
                    ((this[i + 1].toInt() and 0xFF) shl 16) or
                    ((this[i + 2].toInt() and 0xFF) shl 8) or
                    (this[i + 3].toInt() and 0xFF)

        /** A number kept seven bits to a byte. */
        fun ByteArray.seven(i: Int): Int =
            ((this[i].toInt() and 0x7F) shl 21) or
                ((this[i + 1].toInt() and 0x7F) shl 14) or
                ((this[i + 2].toInt() and 0x7F) shl 7) or
                (this[i + 3].toInt() and 0x7F)

        /** Takes out the noughts put after every 0xFF for old players. */
        fun plain(b: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(b.size)
            var i = 0
            while (i < b.size) {
                out.write(b[i].toInt())
                if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1] == 0.toByte()) i++
                i++
            }
            return out.toByteArray()
        }

        fun words(b: ByteArray, how: Int): String {
            val s =
                when (how) {
                    1 -> {
                        val little = b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()
                        val marked = b.size >= 2 && (little || b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte())
                        wide(if (marked) b.copyOfRange(2, b.size) else b, little || !marked)
                    }
                    2 -> wide(b, false)
                    3 -> b.decodeToString()
                    else -> LATIN.decode(b)
                }
            return s
        }

        fun wide(b: ByteArray, little: Boolean): String =
            CharArray(b.size / 2) {
                    val x = b[it * 2].toInt() and 0xFF
                    val y = b[it * 2 + 1].toInt() and 0xFF
                    (if (little) x or (y shl 8) else (x shl 8) or y).toChar()
                }
                .concatToString()

        /** Splits off the words before the first end mark: how many bytes they and the mark take. */
        fun upTo(b: ByteArray, from: Int, how: Int): Int {
            var i = from
            if (how == 1 || how == 2) {
                while (i + 1 < b.size && (b[i].toInt() != 0 || b[i + 1].toInt() != 0)) i += 2
                return minOf(i + 2, b.size)
            }
            while (i < b.size && b[i].toInt() != 0) i++
            return minOf(i + 1, b.size)
        }

        fun cut(s: String) = s.trimEnd('\u0000')

        fun read(b: ByteArray, at: Int, size: Int): Tag {
            val version = b[at + 3].toInt()
            val flags = b[at + 5].toInt()
            var body = b.copyOfRange(at + 10, minOf(at + 10 + size, b.size))
            if (flags and 0x80 != 0 && version < 4) body = plain(body)
            val out = Tag(Tag.Kind.ID3)
            var i = 0
            if (flags and 0x40 != 0 && version >= 3) i = if (version == 4) body.seven(0) else body.four(0) + 4
            val short = version == 2
            val head = if (short) 6 else 10
            while (i + head <= body.size && body[i].toInt() != 0) {
                val name = body.word(i, if (short) 3 else 4)
                val n =
                    if (short)
                        ((body[i + 3].toInt() and 0xFF) shl 16) or
                            ((body[i + 4].toInt() and 0xFF) shl 8) or
                            (body[i + 5].toInt() and 0xFF)
                    else if (version == 4) body.seven(i + 4) else body.four(i + 4)
                if (n <= 0 || i + head + n > body.size) break
                var d = body.copyOfRange(i + head, i + head + n)
                val how = if (short) 0 else body[i + 9].toInt()
                if (version == 4) {
                    if (how and 1 != 0 && d.size > 4) d = d.copyOfRange(4, d.size)
                    if (how and 2 != 0) d = plain(d)
                }
                take(out, OLD[name] ?: name, d, short)
                i += head + n
            }
            return out
        }

        fun take(out: Tag, id: String, d: ByteArray, short: Boolean) {
            if (d.isEmpty()) return
            val how = d[0].toInt()
            when {
                id == "TXXX" -> {
                    val e = upTo(d, 1, how)
                    val name = cut(words(d.copyOfRange(1, e), how))
                    out.all += Held("TXXX:$name", cut(words(d.copyOfRange(e, d.size), how)))
                }
                id.startsWith("T") -> {
                    val text = cut(words(d.copyOfRange(1, d.size), how)).replace('\u0000', ';')
                    if (out.all.none { it.id == id }) out.all += Held(id, if (id == "TYER") text.take(10) else text)
                }
                (id == "COMM" || id == "USLT") && d.size > 4 -> {
                    val e = upTo(d, 4, how)
                    val about = cut(words(d.copyOfRange(4, e), how))
                    val text = cut(words(d.copyOfRange(e, d.size), how))
                    if (about.startsWith("iTun")) out.all += Held("$id:$about", null, d)
                    else if (out.all.none { it.id == id }) out.all += Held(id, text)
                }
                id == "APIC" -> {
                    val e = if (short) 4 else upTo(d, 1, 0)
                    val mime = if (short) "" else cut(words(d.copyOfRange(1, e), 0))
                    if (e >= d.size) return
                    val type = d[e].toInt()
                    val w = upTo(d, e + 1, how)
                    val about = cut(words(d.copyOfRange(e + 1, w), how))
                    out.pictures += AndroidArtwork.of(d.copyOfRange(w, d.size), mime, type, about)
                }
                !short -> out.all += Held(id, null, d)
            }
        }

        /** Letters every player reads: one byte each when they fit, two when they don't. */
        fun letters(s: String): Pair<Int, ByteArray> =
            if (s.all { it.code < 256 }) 0 to ByteArray(s.length) { s[it].code.toByte() }
            else 1 to byteArrayOf(-1, -2) + ByteArray(s.length * 2) { (s[it / 2].code shr (8 * (it % 2))).toByte() }

        fun write(tag: Tag): ByteArray {
            val out = ByteArrayOutputStream()
            fun frame(id: String, d: ByteArray) {
                out.write(id.encodeToByteArray())
                for (k in 3 downTo 0) out.write(d.size shr (8 * k))
                out.write(0)
                out.write(0)
                out.write(d)
            }
            for (h in tag.all) {
                val id = h.id.substringBefore(':')
                val raw = h.raw
                if (raw != null) {
                    if (id.length == 4) frame(id, raw)
                    continue
                }
                val (how, b) = letters(h.words.orEmpty())
                val none = if (how == 1) byteArrayOf(-1, -2, 0, 0) else byteArrayOf(0)
                when (id) {
                    "TXXX" -> {
                        val both = letters(h.id.substringAfter(':') + '\u0000' + h.words)
                        frame(
                            id,
                            byteArrayOf(both.first.toByte()) +
                                wideTwice(h.id.substringAfter(':'), h.words.orEmpty(), both.first),
                        )
                    }
                    "COMM",
                    "USLT" -> frame(id, byteArrayOf(how.toByte()) + "eng".encodeToByteArray() + none + b)
                    else -> frame(id, byteArrayOf(how.toByte()) + b)
                }
            }
            for (p in tag.pictures) {
                val head = byteArrayOf(0) + p.mimeType.encodeToByteArray() + byteArrayOf(0, p.pictureType.toByte())
                frame(
                    "APIC",
                    head + letters(p.description.filter { it.code < 256 }).second + byteArrayOf(0) + p.binaryData,
                )
            }
            // Room to grow, so that a small change later needn't move the sound.
            out.write(ByteArray(1024))
            val body = out.toByteArray()
            val size = ByteArray(4) { ((body.size shr (7 * (3 - it))) and 0x7F).toByte() }
            return "ID3".encodeToByteArray() + byteArrayOf(3, 0, 0) + size + body
        }

        fun wideTwice(a: String, b: String, how: Int): ByteArray {
            fun one(s: String) =
                if (how == 0) ByteArray(s.length) { s[it].code.toByte() }
                else byteArrayOf(-1, -2) + ByteArray(s.length * 2) { (s[it / 2].code shr (8 * (it % 2))).toByte() }
            return one(a) + (if (how == 0) byteArrayOf(0) else byteArrayOf(0, 0)) + one(b)
        }
    }
}
