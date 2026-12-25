// v2026.12.25
package androidx.documentfile.provider

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kue.base.Picked

/** A file or folder a person has picked. */
class DocumentFile private constructor(val uri: Uri, private val file: File?) {
    val name: String?
        get() =
            file?.name
                ?: ContentResolver.phone.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }

    val isDirectory: Boolean
        get() = file?.isDirectory == true

    val isFile: Boolean
        get() = file?.isFile == true

    val type: String?
        get() = ContentResolver.phone.getType(uri)

    fun length(): Long = file?.length() ?: 0L

    fun lastModified(): Long = file?.lastModified() ?: 0L

    fun exists(): Boolean = file?.exists() == true

    fun canRead(): Boolean = exists()

    fun canWrite(): Boolean = exists()

    fun delete(): Boolean = file?.delete() == true

    fun listFiles(): Array<DocumentFile> =
        file?.listFiles().orEmpty().map { DocumentFile(Uri.fromFile(it), it) }.toTypedArray()

    fun findFile(called: String): DocumentFile? = listFiles().firstOrNull { it.name == called }

    fun createDirectory(called: String): DocumentFile? =
        file
            ?.let { File(it, called) }
            ?.takeIf { it.mkdirs() || it.isDirectory }
            ?.let { DocumentFile(Uri.fromFile(it), it) }

    fun createFile(kind: String, called: String): DocumentFile? =
        file
            ?.let { File(it, called) }
            ?.takeIf { it.createNewFile() || it.isFile }
            ?.let { DocumentFile(Uri.fromFile(it), it) }

    companion object {
        fun fromSingleUri(context: Context, uri: Uri): DocumentFile? = DocumentFile(uri, Picked.file(uri))

        fun fromTreeUri(context: Context, uri: Uri): DocumentFile? = DocumentFile(uri, Picked.file(uri))

        fun fromFile(file: File): DocumentFile = DocumentFile(Uri.fromFile(file), file)
    }
}
