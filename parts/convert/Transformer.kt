// v2026.12.25
package androidx.media3.transformer

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import java.io.File
import java.io.IOException
import java.lang.Thread
import kue.base.Phone
import kue.parts.sounds.Bytes
import kue.parts.sounds.Decoder
import kue.parts.sounds.Encoder
import kue.parts.sounds.FileBytes
import kue.parts.sounds.WebBytes

class EditedMediaItem private constructor(internal val item: MediaItem) {
    class Builder(private val item: MediaItem) {
        fun setRemoveVideo(to: Boolean): Builder = this

        fun setRemoveAudio(to: Boolean): Builder = this

        fun build(): EditedMediaItem = EditedMediaItem(item)
    }
}

class Composition internal constructor()

class ExportResult internal constructor(val durationMs: Long, val fileSizeBytes: Long)

class ExportException internal constructor(message: String?, cause: Throwable?) : Exception(message, cause)

class AudioEncoderSettings private constructor(internal val bitrate: Int) {
    class Builder {
        private var rate = 0

        fun setBitrate(to: Int): Builder = apply { rate = to }

        fun build(): AudioEncoderSettings = AudioEncoderSettings(rate)
    }
}

class DefaultEncoderFactory private constructor(internal val sound: AudioEncoderSettings?) {
    class Builder(context: Context) {
        private var sound: AudioEncoderSettings? = null

        fun setRequestedAudioEncoderSettings(to: AudioEncoderSettings): Builder = apply { sound = to }

        fun build(): DefaultEncoderFactory = DefaultEncoderFactory(sound)
    }
}

/** Reads one sound file, or a part of it, and writes it again as an AAC. */
class Transformer private constructor(private val b: Builder) {
    interface Listener {
        fun onCompleted(composition: Composition, exportResult: ExportResult) {}

        fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {}
    }

    fun start(what: EditedMediaItem, path: String) {
        Thread {
            val one = Composition()
            val to = File(path)
            try {
                val ms = write(what.item, to)
                for (l in b.told) l.onCompleted(one, ExportResult(ms, to.length()))
            } catch (e: Exception) {
                to.delete()
                for (l in b.told) l.onError(one, ExportResult(0, 0), ExportException(e.message, e))
            }
        }
            .start()
    }

    private fun write(item: MediaItem, to: File): Long {
        val uri = item.localConfiguration?.uri ?: throw IOException("nothing to copy")
        val from: Bytes =
            if (uri.scheme == "http" || uri.scheme == "https")
                WebBytes(uri, DefaultHttpDataSource.Factory().way, File(Phone.app.cacheDir, "sounds")).also {
                    it.head()
                }
            else FileBytes(File(uri.path.orEmpty()))
        val clip = item.clippingConfiguration
        val d = Decoder(from, RATE)
        try {
            val first = clip.startPositionMs * RATE / 1000
            if (first > 0) d.seek(first)
            var left = if (clip.endPositionMs > 0) clip.endPositionMs * RATE / 1000 - first else Long.MAX_VALUE
            val room = ByteArray(8192 * 4)
            var done = 0L
            Encoder(to, RATE, b.encoders?.sound?.bitrate ?: 0).use { e ->
                while (left > 0) {
                    val n = d.read(room, minOf(8192L, left).toInt())
                    if (n == 0) break
                    e.write(room, n)
                    left -= n
                    done += n
                }
            }
            return done * 1000 / RATE
        } finally {
            d.close()
        }
    }

    class Builder(context: Context) {
        internal val told = ArrayList<Listener>()
        internal var encoders: DefaultEncoderFactory? = null

        fun setLooper(to: Looper): Builder = this

        fun setAudioMimeType(to: String): Builder = this

        fun setEncoderFactory(to: DefaultEncoderFactory): Builder = apply { encoders = to }

        fun addListener(to: Listener): Builder = apply { told += to }

        fun build(): Transformer = Transformer(this)
    }

    private companion object {
        const val RATE = 44_100
    }
}
