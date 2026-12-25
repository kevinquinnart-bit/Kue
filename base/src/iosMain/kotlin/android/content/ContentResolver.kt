// v2026.12.25
package android.content

import android.accounts.Account
import android.database.ContentObserver
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Size
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kue.base.Picked
import kue.base.extension

/** Files by their address: the app's own, and those a person has picked. */
open class ContentResolver {
    open fun openInputStream(uri: Uri): InputStream? = FileInputStream(file(uri))

    open fun openOutputStream(uri: Uri, mode: String = "w"): OutputStream? = FileOutputStream(file(uri), "a" in mode)

    open fun openFileDescriptor(uri: Uri, mode: String): ParcelFileDescriptor? =
        ParcelFileDescriptor.open(
            file(uri),
            if ("w" in mode) ParcelFileDescriptor.MODE_READ_WRITE else ParcelFileDescriptor.MODE_READ_ONLY,
        )

    /** A small picture of the file, at least as big as [side] where the picture is. */
    open fun loadThumbnail(uri: Uri, side: Size, stop: CancellationSignal?): Bitmap {
        val f = file(uri)
        val seen = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, seen)
        if (seen.outWidth <= 0)
            return MediaMetadataRetriever().use {
                it.setDataSource(f.path)
                it.getFrameAtTime() ?: throw IOException("no picture")
            }
        val how = BitmapFactory.Options()
        while (
            seen.outWidth / (how.inSampleSize * 2) >= side.width &&
                seen.outHeight / (how.inSampleSize * 2) >= side.height
        ) how.inSampleSize *= 2
        return BitmapFactory.decodeFile(f.path, how) ?: throw IOException("no picture")
    }

    private fun file(uri: Uri): File = Picked.file(uri) ?: throw FileNotFoundException("No content provider: $uri")

    open fun getType(uri: Uri): String? =
        Picked.file(uri)?.let { f ->
            if (f.isDirectory) "vnd.android.document/directory"
            else MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension)
        }

    open fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor? {
        DocumentsContract.inside(uri, columns)?.let {
            return it
        }
        shelves
            .firstNotNullOfOrNull { it(uri, columns, args) }
            ?.let {
                return it
            }
        val f = Picked.file(uri) ?: return null
        val names = columns ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(names).apply {
            addRow(
                Array(names.size) {
                    when (names[it]) {
                        OpenableColumns.DISPLAY_NAME -> f.name
                        OpenableColumns.SIZE -> f.length()
                        "last_modified" -> f.lastModified()
                        else -> null
                    }
                }
            )
        }
    }

    open fun query(uri: Uri, columns: Array<String>?, args: Bundle?, stop: CancellationSignal?): Cursor? =
        query(uri, columns, null, null, null)

    open fun insert(uri: Uri, values: ContentValues?): Uri? = null

    open fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int = 0

    open fun delete(uri: Uri, where: String?, args: Array<String>?): Int =
        if (Picked.file(uri)?.delete() == true) 1 else 0

    open fun call(uri: Uri, method: String, arg: String?, extras: Bundle?): Bundle? = null

    open fun takePersistableUriPermission(uri: Uri, flags: Int) = Picked.keep(uri)

    open fun releasePersistableUriPermission(uri: Uri, flags: Int) = Picked.drop(uri)

    open val persistedUriPermissions: List<UriPermission>
        get() = Picked.kept().map { UriPermission(it) }

    fun registerContentObserver(uri: Uri, all: Boolean, told: ContentObserver) {
        watching += uri.toString() to told
    }

    fun unregisterContentObserver(told: ContentObserver) {
        watching.removeAll { it.second === told }
    }

    fun notifyChange(uri: Uri, by: ContentObserver?) {
        val at = uri.toString()
        for ((of, told) in watching.toList()) if (told !== by && (at.startsWith(of) || of.startsWith(at)))
            told.tell(uri)
    }

    companion object {
        private val watching = ArrayList<Pair<String, ContentObserver>>()

        /** What a part of the base answers by an address and the columns wanted; the first that has it is used. */
        val shelves = ArrayList<(Uri, Array<String>?, Array<String>?) -> Cursor?>()

        const val SCHEME_CONTENT = "content"
        const val SYNC_EXTRAS_MANUAL = "force"
        const val SYNC_EXTRAS_EXPEDITED = "expedited"

        /** The iPhone fetches its accounts by itself. */
        fun requestSync(of: Account, what: String, how: Bundle) {}

        fun getMasterSyncAutomatically(): Boolean = true

        fun getSyncAutomatically(of: Account, what: String): Boolean = true

        const val SCHEME_FILE = "file"
        const val QUERY_ARG_SQL_SELECTION = "android:query-arg-sql-selection"
        const val QUERY_ARG_SQL_SELECTION_ARGS = "android:query-arg-sql-selection-args"
        const val QUERY_ARG_SQL_SORT_ORDER = "android:query-arg-sql-sort-order"

        /** An app that reads more than files (the phone's photos, say) puts its own here. */
        var phone: ContentResolver = ContentResolver()
    }
}

class UriPermission(val uri: Uri) {
    val isReadPermission: Boolean
        get() = true

    val isWritePermission: Boolean
        get() = true
}
