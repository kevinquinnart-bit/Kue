// v2026.12.25
package androidx.media3.common

import android.net.Uri

/** Something to play. */
class MediaItem private constructor(val uri: Uri, val mediaId: String) {
    companion object {
        fun fromUri(uri: Uri): MediaItem = MediaItem(uri, uri.toString())

        fun fromUri(uri: String): MediaItem = fromUri(Uri.parse(uri))
    }
}
