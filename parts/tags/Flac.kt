// v2026.12.25
package org.jaudiotagger.audio

import java.io.ByteArrayOutputStream
import java.io.File
import org.jaudiotagger.tag.Held
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.images.Artwork

/** A FLAC: blocks of details, each saying how long it is, and then the sound. */
internal class FlacFile(file: File, b: ByteArray) : AudioFile(file, b) {
    override val kind = Tag.Kind.FLAC
    /** The blocks that are about the sound itself, kept as they are. */
    private val kept = ArrayList<Pair<Int, ByteArray>>()
    private var sound = 0

    init {
        var i = 0
        if (b.size > 10 && b.decodeToString(0, 3) == "ID3")
            i =
                10 +
                    ((b[6].toInt() and 0x7F) shl 21) +
                    ((b[7].toInt() and 0x7F) shl 14) +
                    ((b[8].toInt() and 0x7F) shl 7) +
                    (b[9].toInt() and 0x7F)
        if (i + 4 > b.size || b.decodeToString(i, i + 4) != "fLaC") throw CannotReadException("not a FLAC")
        i += 4
        while (i + 4 <= b.size) {
            val h = b[i].toInt() and 0xFF
            val n = three(b, i + 1)
            val d = b.copyOfRange(i + 4, minOf(i + 4 + n, b.size))
            when (h and 0x7F) {
                4 -> comments(d)
                6 -> picture(d)?.let { tagOrCreateAndSetDefault.pictures += it }
                1 -> Unit
                else -> kept += (h and 0x7F) to d
            }
            i += 4 + n
            if (h and 0x80 != 0) break
        }
        sound = i.coerceAtMost(b.size)
    }

    private fun three(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0xFF) shl 16) or ((b[i + 1].toInt() and 0xFF) shl 8) or (b[i + 2].toInt() and 0xFF)

    private fun big(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 24) or three(b, i + 1)

    private fun little(b: ByteArray, i: Int) =
        (b[i].toInt() and 0xFF) or
            ((b[i + 1].toInt() and 0xFF) shl 8) or
            ((b[i + 2].toInt() and 0xFF) shl 16) or
            ((b[i + 3].toInt() and 0xFF) shl 24)

    private fun comments(d: ByteArray) {
        val t = tagOrCreateAndSetDefault
        var i = 4 + little(d, 0)
        val count = little(d, i)
        i += 4
        repeat(count) {
            if (i + 4 > d.size) return
            val n = little(d, i)
            i += 4
            if (n < 0 || i + n > d.size) return
            val line = d.decodeToString(i, i + n)
            i += n
            val k = line.substringBefore('=', "").uppercase()
            if (k == "METADATA_BLOCK_PICTURE") return@repeat
            if (k.isNotEmpty() && t.all.none { it.id == k }) t.all += Held(k, line.substringAfter('='))
        }
    }

    private fun picture(d: ByteArray): Artwork? = runCatching {
        val type = big(d, 0)
        var i = 4
        val m = big(d, i)
        val mime = d.decodeToString(i + 4, i + 4 + m)
        i += 4 + m
        val w = big(d, i)
        val words = d.decodeToString(i + 4, i + 4 + w)
        i += 4 + w + 16
        val n = big(d, i)
        AndroidArtwork.of(d.copyOfRange(i + 4, i + 4 + n), mime, type, words)
    }
        .getOrNull()

    override val audioHeader: AudioHeader
        get() {
            val d = kept.firstOrNull { it.first == 0 }?.second ?: return AudioHeader(0, 0, false, true, "FLAC")
            val rate = three(d, 10) shr 4
            val total = ((d[13].toLong() and 0x0F) shl 32) or (big(d, 14).toLong() and 0xFFFFFFFFL)
            val seconds = if (rate > 0) total.toDouble() / rate else 0.0
            val kbps = if (seconds > 0) ((bytes.size - sound) * 8 / seconds / 1000).toInt() else 0
            return AudioHeader((seconds + 0.5).toInt(), kbps, true, true, "FLAC")
        }

    override fun made(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("fLaC".encodeToByteArray())
        fun four(o: ByteArrayOutputStream, n: Int, small: Boolean = false) {
            for (k in 0..3) o.write(n shr (8 * (if (small) k else 3 - k)))
        }
        fun block(type: Int, d: ByteArray, last: Boolean = false) {
            out.write(type or (if (last) 0x80 else 0))
            for (k in 2 downTo 0) out.write(d.size shr (8 * k))
            out.write(d)
        }
        for ((type, d) in kept.sortedBy { if (it.first == 0) 0 else 1 }) block(type, d)
        val t = tag
        if (t != null) {
            val c = ByteArrayOutputStream()
            val by = "Kue".encodeToByteArray()
            four(c, by.size, true)
            c.write(by)
            val lines = t.all.filter { it.words != null }
            four(c, lines.size, true)
            for (h in lines) {
                val b = (h.id + "=" + h.words).encodeToByteArray()
                four(c, b.size, true)
                c.write(b)
            }
            block(4, c.toByteArray())
            for (p in t.pictures) {
                val o = ByteArrayOutputStream()
                four(o, p.pictureType)
                val mime = p.mimeType.encodeToByteArray()
                four(o, mime.size)
                o.write(mime)
                val words = p.description.encodeToByteArray()
                four(o, words.size)
                o.write(words)
                four(o, p.width)
                four(o, p.height)
                four(o, 24)
                four(o, 0)
                four(o, p.binaryData.size)
                o.write(p.binaryData)
                block(6, o.toByteArray())
            }
        }
        block(1, ByteArray(4096), true)
        val head = out.toByteArray()
        val whole = head + bytes.copyOfRange(sound, bytes.size)
        sound = head.size
        return whole
    }
}
