// v2026.12.24
package art.kquinn.kuetv

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore

/**
 * The videos on this TV or phone that other apps put there (downloads, copies from a USB stick or a phone), as the
 * device's own list of media has them, newest first. KueTV's own recordings and downloads are in Recordings already.
 */
object DeviceVideos {
    class Video(
        val id: Long,
        val name: String,
        val uri: String,
        val bytes: Long,
        val minutes: Int,
        val folder: String,
        val added: Long,
    )

    /** The permission that lets KueTV see them: videos only on Android 13 and later, storage before. */
    val permission: String
        get() =
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
            else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Every video the device knows of, newest first; empty without the permission. Off the screen's thread. */
    fun list(context: Context): List<Video> {
        if (!allowed(context)) return emptyList()
        val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val cols =
            arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DATE_ADDED,
            )
        val out = ArrayList<Video>()
        context.contentResolver.query(uri, cols, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC")?.use { c ->
            val id = c.getColumnIndexOrThrow(cols[0])
            val name = c.getColumnIndexOrThrow(cols[1])
            val size = c.getColumnIndexOrThrow(cols[2])
            val length = c.getColumnIndexOrThrow(cols[3])
            val folder = c.getColumnIndexOrThrow(cols[4])
            val added = c.getColumnIndexOrThrow(cols[5])
            while (c.moveToNext()) {
                val n = c.getLong(id)
                out +=
                    Video(
                        n,
                        c.getString(name).orEmpty(),
                        ContentUris.withAppendedId(uri, n).toString(),
                        c.getLong(size),
                        (c.getLong(length) / 60_000).toInt(),
                        c.getString(folder).orEmpty(),
                        c.getLong(added),
                    )
            }
        }
        return out
    }

    /** A file's name as a title: "Irelands.Great.Hunger.2025.1080p.mkv" reads "Irelands Great Hunger 2025 1080p". */
    fun title(name: String): String = name.substringBeforeLast('.').replace(Regex("[._]+"), " ").trim().ifBlank { name }
}
