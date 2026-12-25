// v2026.12.25
package kue.parts.sounds

import android.media.MediaDataSource
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A piece of a song as plain numbers, left and right in turn, for telling what song it is. */
class Piece(val samples: ShortArray, val length: Int, val rate: Int, val channels: Int) {
    companion object {
        /** [seconds] of the song in [file], or in [far] when it isn't on the phone, from [from] seconds in. */
        fun of(file: File?, far: MediaDataSource?, from: Int, seconds: Int): Piece {
            val bytes = if (file != null) FileBytes(file) else Far(far ?: throw IOException("no song to read"))
            val d = Decoder(bytes, RATE)
            try {
                if (from > 0) d.seek(from.toLong() * RATE)
                val out = ShortArray(RATE * 2 * seconds)
                val room = ByteArray(8192 * 4)
                var have = 0
                while (have < out.size) {
                    val n = d.read(room, 8192)
                    if (n == 0) break
                    val b = ByteBuffer.wrap(room, 0, n * 4).order(ByteOrder.nativeOrder())
                    while (b.remaining() >= 2 && have < out.size) out[have++] = b.getShort()
                }
                return Piece(out, have, RATE, 2)
            } finally {
                d.close()
            }
        }

        private const val RATE = 44_100
    }

    private class Far(private val from: MediaDataSource) : Bytes {
        override val size: Long = from.getSize()
        override val kind = ""

        override fun ahead(at: Long): Long = 0

        override fun read(at: Long, into: ByteArray, count: Int): Int {
            var n = 0
            while (n < count) {
                val got = from.readAt(at + n, into, n, count - n)
                if (got <= 0) break
                n += got
            }
            return n
        }

        override fun close() = from.close()
    }
}
