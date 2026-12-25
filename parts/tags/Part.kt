// v2026.12.25
package kue.parts

import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.FlacFile
import org.jaudiotagger.audio.Mp4File
import org.jaudiotagger.audio.mp3.MP3File
import org.jaudiotagger.tag.FieldKey

/** The details written inside music files: MP3, M4A and FLAC, read and changed without touching the sound. */
fun tags() {
    MediaMetadataRetriever.reader = { FarDetails(it) }
}

/** A song's details read from the internet: only the pieces of the file that hold them are fetched. */
private class FarDetails(private val from: MediaDataSource) : MediaMetadataRetriever.Details {
    private val size = from.getSize()
    private var seconds = 0
    private val file: AudioFile = open()

    private fun piece(at: Long, count: Int): ByteArray {
        val n = minOf(count.toLong(), size - at).toInt().coerceAtLeast(0)
        val b = ByteArray(n)
        var have = 0
        while (have < n) {
            val got = from.readAt(at + have, b, have, n - have)
            if (got <= 0) throw IOException("the file ended early")
            have += got
        }
        return b
    }

    private fun four(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0xFF) shl 24) or
            ((b[i + 1].toInt() and 0xFF) shl 16) or
            ((b[i + 2].toInt() and 0xFF) shl 8) or
            (b[i + 3].toInt() and 0xFF)

    private fun open(): AudioFile {
        val head = piece(0, 16)
        if (head.size < 12) throw IOException("an empty file")
        val word = head.decodeToString(0, 4)
        return when {
            word == "fLaC" -> FlacFile(File("far.flac"), blocks()).also { seconds = it.audioHeader.trackLength }
            head.decodeToString(4, 8) == "ftyp" ->
                Mp4File(File("far.m4a"), boxes()).also { seconds = it.audioHeader.trackLength }
            word.startsWith("ID3") || head[0] == 0xFF.toByte() -> mp3(head)
            else -> throw IOException("not a song that can be read")
        }
    }

    private fun mp3(head: ByteArray): AudioFile {
        val details =
            if (head.decodeToString(0, 3) != "ID3") 0
            else
                10 +
                    ((head[6].toInt() and 0x7F) shl 21) +
                    ((head[7].toInt() and 0x7F) shl 14) +
                    ((head[8].toInt() and 0x7F) shl 7) +
                    (head[9].toInt() and 0x7F)
        val start = piece(0, details + 8 * 1024)
        val made = MP3File(File("far.mp3"), start)
        // The first frames say how long it lasts, or how much of it goes by in a second.
        val said = made.audioHeader
        seconds =
            if (said.isVariableBitRate) said.trackLength
            else if (said.bitRateAsNumber > 0) ((size - details) * 8 / (said.bitRateAsNumber * 1000)).toInt() else 0
        return made
    }

    /** An M4A's boxes without the one that is all sound. */
    private fun boxes(): ByteArray {
        val out = ByteArrayOutputStream()
        var at = 0L
        while (at + 8 <= size) {
            val h = piece(at, 16)
            var n = four(h, 0).toLong() and 0xFFFFFFFFL
            if (n == 1L) n = (four(h, 8).toLong() shl 32) or (four(h, 12).toLong() and 0xFFFFFFFFL)
            if (n == 0L) n = size - at
            if (n < 8) break
            val name = h.decodeToString(4, 8)
            if (name == "ftyp" || name == "moov") out.write(piece(at, n.toInt()))
            if (name == "moov") break
            at += n
        }
        return out.toByteArray()
    }

    private fun blocks(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(piece(0, 4))
        var at = 4L
        while (at + 4 <= size) {
            val h = piece(at, 4)
            val n = four(h, 0) and 0xFFFFFF
            out.write(piece(at, 4 + n))
            at += 4 + n
            if (h[0].toInt() and 0x80 != 0) break
        }
        return out.toByteArray()
    }

    private fun first(k: FieldKey) = file.tag?.getFirst(k)?.takeIf { it.isNotBlank() }

    override val picture: ByteArray?
        get() = file.tag?.firstArtwork?.binaryData

    override fun words(key: Int): String? =
        when (key) {
            MediaMetadataRetriever.METADATA_KEY_TITLE -> first(FieldKey.TITLE)
            MediaMetadataRetriever.METADATA_KEY_ARTIST -> first(FieldKey.ARTIST)
            MediaMetadataRetriever.METADATA_KEY_ALBUM -> first(FieldKey.ALBUM)
            MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST -> first(FieldKey.ALBUM_ARTIST)
            MediaMetadataRetriever.METADATA_KEY_COMPOSER -> first(FieldKey.COMPOSER)
            MediaMetadataRetriever.METADATA_KEY_GENRE -> first(FieldKey.GENRE)
            MediaMetadataRetriever.METADATA_KEY_YEAR -> first(FieldKey.YEAR)?.take(4)
            MediaMetadataRetriever.METADATA_KEY_DATE -> first(FieldKey.YEAR)
            MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER -> first(FieldKey.TRACK)
            MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER -> first(FieldKey.DISC_NO)
            MediaMetadataRetriever.METADATA_KEY_DURATION -> seconds.takeIf { it > 0 }?.let { (it * 1000L).toString() }
            else -> null
        }
}
