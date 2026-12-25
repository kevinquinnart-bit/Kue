// v2026.12.25
package android.provider

import android.app.Activity
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.ActivityResult
import kue.base.Phone
import kue.parts.PhotoShelf

/** The phone's photos and videos by the names Android's list of them goes by. */
object MediaStore {
    const val INTENT_ACTION_STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"
    const val ACTION_IMAGE_CAPTURE = "android.media.action.IMAGE_CAPTURE"
    const val VOLUME_EXTERNAL_PRIMARY = "external_primary"
    const val VOLUME_EXTERNAL = "external"
    const val QUERY_ARG_MATCH_TRASHED = "android:query-arg-match-trashed"
    const val QUERY_ARG_MATCH_PENDING = "android:query-arg-match-pending"
    const val MATCH_ONLY = 3
    const val MATCH_INCLUDE = 1

    object MediaColumns {
        const val _ID = "_id"
        const val DISPLAY_NAME = "_display_name"
        const val MIME_TYPE = "mime_type"
        const val SIZE = "_size"
        const val WIDTH = "width"
        const val HEIGHT = "height"
        const val DURATION = "duration"
        const val DATE_TAKEN = "datetaken"
        const val DATE_ADDED = "date_added"
        const val DATE_MODIFIED = "date_modified"
        const val RELATIVE_PATH = "relative_path"
        const val IS_PENDING = "is_pending"
        const val BUCKET_ID = "bucket_id"
        const val BUCKET_DISPLAY_NAME = "bucket_display_name"
    }

    object Images {
        object Media {
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("content://media/external/images/media")

            fun getContentUri(volume: String): Uri = EXTERNAL_CONTENT_URI
        }

        object Thumbnails {
            const val MINI_KIND = 1

            fun getThumbnail(from: ContentResolver, id: Long, kind: Int, how: Any?): Bitmap? = null
        }
    }

    object Video {
        object Media {
            const val _ID = "_id"
            const val DISPLAY_NAME = "_display_name"
            const val SIZE = "_size"
            const val DURATION = "duration"
            const val BUCKET_DISPLAY_NAME = "bucket_display_name"
            const val DATE_ADDED = "date_added"
            val EXTERNAL_CONTENT_URI: Uri = Uri.parse("content://media/external/video/media")

            fun getContentUri(volume: String): Uri = EXTERNAL_CONTENT_URI
        }

        object Thumbnails {
            const val MINI_KIND = 1

            fun getThumbnail(from: ContentResolver, id: Long, kind: Int, how: Any?): Bitmap? = null
        }
    }

    fun setRequireOriginal(uri: Uri): Uri = uri

    private fun asking(work: ((Boolean) -> Unit) -> Unit): PendingIntent =
        PendingIntent.getActivity(Phone.app, 0, Intent("kue.photos"), 0).also { p ->
            p.asks = { done ->
                work { yes -> done(ActivityResult(if (yes) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)) }
            }
        }

    /** An iPhone keeps what is deleted for 30 days, in its Photos app. */
    fun createTrashRequest(from: ContentResolver, what: Collection<Uri>, put: Boolean): PendingIntent = asking {
        PhotoShelf.delete(what.toList(), it)
    }

    fun createDeleteRequest(from: ContentResolver, what: Collection<Uri>): PendingIntent = asking {
        PhotoShelf.delete(what.toList(), it)
    }

    fun createFavoriteRequest(from: ContentResolver, what: Collection<Uri>, on: Boolean): PendingIntent = asking {
        PhotoShelf.favourite(what.toList(), on, it)
    }
}
