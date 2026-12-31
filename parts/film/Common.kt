// v2026.12.31
package androidx.media3.common

import android.net.Uri

/** Something to play, or the part of it between two moments. */
class MediaItem private constructor(val uri: Uri, val mediaId: String, internal val clip: ClippingConfiguration? = null) {
    /** From one moment to another, in thousandths of a second. */
    class ClippingConfiguration private constructor(val startPositionMs: Long, val endPositionMs: Long) {
        class Builder {
            private var from = 0L
            private var to = Long.MIN_VALUE

            fun setStartPositionMs(at: Long): Builder = apply { from = at }

            fun setEndPositionMs(at: Long): Builder = apply { to = at }

            fun build(): ClippingConfiguration = ClippingConfiguration(from, to)
        }
    }

    class Builder {
        private var uri = Uri.EMPTY
        private var clip: ClippingConfiguration? = null

        fun setUri(to: Uri): Builder = apply { uri = to }

        fun setClippingConfiguration(to: ClippingConfiguration): Builder = apply { clip = to }

        fun build(): MediaItem = MediaItem(uri, uri.toString(), clip)
    }

    companion object {
        fun fromUri(uri: Uri): MediaItem = MediaItem(uri, uri.toString())

        fun fromUri(uri: String): MediaItem = fromUri(Uri.parse(uri))
    }
}
