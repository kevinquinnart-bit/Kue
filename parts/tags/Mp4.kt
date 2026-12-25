// v2026.12.25
package org.jaudiotagger.audio

import java.io.ByteArrayOutputStream
import java.io.File
import org.jaudiotagger.tag.Held
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.images.AndroidArtwork

/** An M4A: boxes inside boxes, the details in a few near its start or its end. */
internal class Mp4File(file: File, b: ByteArray) : AudioFile(file, b) {
    override val kind = Tag.Kind.MP4

    /** One box: its name, where it begins and ends, and where what is in it begins. */
    private class Box(val name: String, val from: Int, val inside: Int, val to: Int)

    init {
        if (boxes(b, 0, b.size).none { it.name == "moov" }) throw CannotReadException("not an M4A")
        list(b)?.let { (l, from, to) -> read(l, from, to) }
    }

    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>()
        var i = from
        while (i + 8 <= to) {
            var n = four(b, i).toLong() and 0xFFFFFFFFL
            val name = CharArray(4) { (b[i + 4 + it].toInt() and 0xFF).toChar() }.concatToString()
            var head = 8
            if (n == 1L && i + 16 <= to) {
                n = (four(b, i + 8).toLong() shl 32) or (four(b, i + 12).toLong() and 0xFFFFFFFFL)
                head = 16
            } else if (n == 0L) n = (to - i).toLong()
            if (n < head || i + n > to) break
            out += Box(name, i, i + head, (i + n).toInt())
            i += n.toInt()
        }
        return out
    }

    private fun four(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0xFF) shl 24) or
            ((b[i + 1].toInt() and 0xFF) shl 16) or
            ((b[i + 2].toInt() and 0xFF) shl 8) or
            (b[i + 3].toInt() and 0xFF)

    private fun inside(b: ByteArray, x: Box, name: String) =
        // One of these has four bytes of its own before its boxes begin.
        boxes(b, x.inside + (if (x.name == "meta") meta(b, x) else 0), x.to).firstOrNull { it.name == name }

    private fun meta(b: ByteArray, x: Box) = if (x.inside + 8 <= x.to && four(b, x.inside) == 0) 4 else 0

    private fun path(b: ByteArray, vararg names: String): Box? {
        var at = boxes(b, 0, b.size).firstOrNull { it.name == names[0] } ?: return null
        for (n in names.drop(1)) at = inside(b, at, n) ?: return null
        return at
    }

    private fun list(b: ByteArray): Triple<ByteArray, Int, Int>? =
        path(b, "moov", "udta", "meta", "ilst")?.let { Triple(b, it.inside, it.to) }

    private fun read(b: ByteArray, from: Int, to: Int) {
        val t = tagOrCreateAndSetDefault
        for (x in boxes(b, from, to)) {
            val parts = boxes(b, x.inside, x.to)
            val data = parts.filter { it.name == "data" && it.inside + 8 <= it.to }
            val first = data.firstOrNull()
            val d = first?.let { b.copyOfRange(it.inside + 8, it.to) }
            val type = first?.let { four(b, it.inside) } ?: 0
            when {
                x.name == "covr" ->
                    for (p in data) {
                        val pic = b.copyOfRange(p.inside + 8, p.to)
                        if (pic.isNotEmpty()) t.pictures += AndroidArtwork.of(pic, "", 3, "")
                    }
                d == null -> t.all += Held(x.name, null, b.copyOfRange(x.inside, x.to))
                (x.name == "trkn" || x.name == "disk") && d.size >= 6 -> {
                    val n = ((d[2].toInt() and 0xFF) shl 8) or (d[3].toInt() and 0xFF)
                    val all = ((d[4].toInt() and 0xFF) shl 8) or (d[5].toInt() and 0xFF)
                    t.all += Held(x.name, n.toString() + if (all > 0) "/$all" else "")
                }
                x.name == "tmpo" && d.size >= 2 ->
                    t.all += Held("tmpo", (((d[0].toInt() and 0xFF) shl 8) or (d[1].toInt() and 0xFF)).toString())
                x.name == "----" -> {
                    fun word(n: String) =
                        parts.firstOrNull { it.name == n }?.let { b.decodeToString(it.inside + 4, it.to) }.orEmpty()
                    val id = "----:" + word("mean") + ":" + word("name")
                    // What iTunes keeps about the sound itself stays as it is.
                    val own = word("name").startsWith("iTun") || type != 1 && type != 0
                    t.all += if (own) Held(id, null, b.copyOfRange(x.inside, x.to)) else Held(id, d.decodeToString())
                }
                type == 1 -> t.all += Held(x.name, d.decodeToString())
                else -> t.all += Held(x.name, null, b.copyOfRange(x.inside, x.to))
            }
        }
    }

    override val audioHeader: AudioHeader
        get() {
            val m = path(bytes, "moov", "mvhd") ?: return AudioHeader(0, 0, false, false, "AAC")
            val long = bytes[m.inside].toInt() == 1
            val scale = four(bytes, m.inside + (if (long) 20 else 12))
            val length =
                if (long)
                    (four(bytes, m.inside + 24).toLong() shl 32) or
                        (four(bytes, m.inside + 28).toLong() and 0xFFFFFFFFL)
                else four(bytes, m.inside + 16).toLong() and 0xFFFFFFFFL
            val seconds = if (scale > 0) length.toDouble() / scale else 0.0
            val sound = boxes(bytes, 0, bytes.size).filter { it.name == "mdat" }.sumOf { it.to - it.inside }
            val how = path(bytes, "moov", "trak", "mdia", "minf", "stbl", "stsd")
            val coding =
                how?.takeIf { it.inside + 16 <= it.to }?.let { bytes.decodeToString(it.inside + 12, it.inside + 16) }
            val alac = coding == "alac"
            val kbps = if (seconds > 0) (sound * 8.0 / seconds / 1000).toInt() else 0
            return AudioHeader((seconds + 0.5).toInt(), kbps, true, alac, if (alac) "Apple Lossless" else "AAC")
        }

    private fun box(name: String, inside: ByteArray): ByteArray {
        val n = inside.size + 8
        return ByteArray(8) { i -> if (i < 4) (n shr (8 * (3 - i))).toByte() else name[i - 4].code.toByte() } + inside
    }

    private fun data(type: Int, d: ByteArray) = box("data", byteArrayOf(0, 0, 0, type.toByte(), 0, 0, 0, 0) + d)

    private fun made(t: Tag): ByteArray {
        val out = ByteArrayOutputStream()
        for (h in t.all) {
            val name = if (h.id.startsWith("----:")) "----" else h.id
            if (name.length != 4) continue
            val raw = h.raw
            val words = h.words.orEmpty()
            val inside =
                when {
                    raw != null -> raw
                    name == "trkn" || name == "disk" -> {
                        val n = words.substringBefore('/').trim().toIntOrNull() ?: 0
                        val all = words.substringAfter('/', "").trim().toIntOrNull() ?: 0
                        val d = byteArrayOf(0, 0, (n shr 8).toByte(), n.toByte(), (all shr 8).toByte(), all.toByte())
                        data(0, if (name == "trkn") d + byteArrayOf(0, 0) else d)
                    }
                    name == "tmpo" ->
                        (words.trim().toDoubleOrNull()?.toInt() ?: 0).let {
                            data(21, byteArrayOf((it shr 8).toByte(), it.toByte()))
                        }
                    name == "----" -> {
                        val (_, mean, what) = h.id.split(':', limit = 3)
                        box("mean", ByteArray(4) + mean.encodeToByteArray()) +
                            box("name", ByteArray(4) + what.encodeToByteArray()) +
                            data(1, words.encodeToByteArray())
                    }
                    else -> data(1, words.encodeToByteArray())
                }
            out.write(box(name, inside))
        }
        if (t.pictures.isNotEmpty()) {
            val all = t.pictures.map { data(if (it.mimeType == "image/png") 14 else 13, it.binaryData) }
            out.write(box("covr", all.reduce { a, b -> a + b }))
        }
        return out.toByteArray()
    }

    override fun made(): ByteArray {
        val b = bytes
        val top = boxes(b, 0, b.size)
        val moov = top.first { it.name == "moov" }
        val inMoov = boxes(b, moov.inside, moov.to)
        val udta = inMoov.firstOrNull { it.name == "udta" }
        val others = udta?.let { u -> boxes(b, u.inside, u.to).filter { it.name != "meta" } }.orEmpty()
        val t = tag
        val head = ByteArray(8) + "mdirappl".encodeToByteArray() + ByteArray(9)
        val meta =
            if (t == null || t.isEmpty) ByteArray(0)
            else box("meta", ByteArray(4) + box("hdlr", head) + box("ilst", made(t)) + box("free", ByteArray(1024)))
        val fresh = ByteArrayOutputStream()
        for (x in inMoov) if (x !== udta) fresh.write(b.copyOfRange(x.from, x.to))
        val kept = others.fold(ByteArray(0)) { a, x -> a + b.copyOfRange(x.from, x.to) } + meta
        if (kept.isNotEmpty()) fresh.write(box("udta", kept))
        val now = box("moov", fresh.toByteArray())
        // The sound has moved along by as much as what comes before it has grown.
        val moved = now.size - (moov.to - moov.from)
        if (moved != 0) for (x in boxes(now, 8, now.size)) if (x.name == "trak") shift(now, x, moov.from, moved)
        val out = ByteArrayOutputStream(b.size + moved)
        for (x in top) out.write(if (x === moov) now else b.copyOfRange(x.from, x.to))
        return out.toByteArray()
    }

    private fun shift(b: ByteArray, trak: Box, after: Int, by: Int) {
        var at = trak
        for (n in listOf("mdia", "minf", "stbl")) at = inside(b, at, n) ?: return
        for (x in boxes(b, at.inside, at.to)) {
            if (x.name != "stco" && x.name != "co64") continue
            val wide = x.name == "co64"
            val count = four(b, x.inside + 4)
            for (i in 0 until count) {
                val p = x.inside + 8 + i * (if (wide) 8 else 4) + (if (wide) 4 else 0)
                val was = four(b, p).toLong() and 0xFFFFFFFFL
                if (was < after) continue
                val now = was + by
                for (k in 0..3) b[p + k] = (now shr (8 * (3 - k))).toByte()
            }
        }
    }
}
