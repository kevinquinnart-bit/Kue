// v2026.12.25
package android.content

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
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

    fun registerContentObserver(uri: Uri, all: Boolean, told: Any?) {}

    fun unregisterContentObserver(told: Any?) {}

    fun notifyChange(uri: Uri, told: Any?) {}

    companion object {
        const val SCHEME_CONTENT = "content"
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
