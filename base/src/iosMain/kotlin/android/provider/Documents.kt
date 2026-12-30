// v2026.12.30
package android.provider

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import kue.base.Picked
import kue.base.extension

/** What is in a folder a person has picked, by the names Android's file list goes by. */
object DocumentsContract {
    object Document {
        const val COLUMN_DOCUMENT_ID = "document_id"
        const val COLUMN_DISPLAY_NAME = "_display_name"
        const val COLUMN_MIME_TYPE = "mime_type"
        const val COLUMN_SIZE = "_size"
        const val COLUMN_LAST_MODIFIED = "last_modified"
        const val MIME_TYPE_DIR = "vnd.android.document/directory"
    }

    private const val ASK = "kue-inside"

    private fun root(tree: Uri): String = tree.toString().substringBefore('?').trimEnd('/')

    /** The folder itself is "folder:its name", and what is in it goes on from there with its path. */
    fun getTreeDocumentId(tree: Uri): String = "folder:" + Uri.decode(root(tree).substringAfterLast('/'))

    fun getDocumentId(uri: Uri): String = getTreeDocumentId(uri)

    fun buildDocumentUriUsingTree(tree: Uri, id: String?): Uri {
        val inside = id.orEmpty().removePrefix(getTreeDocumentId(tree)).trimStart('/')
        return if (inside.isEmpty()) Uri.parse(root(tree) + "/")
        else Uri.parse(root(tree) + "/" + Uri.encode(inside, "/"))
    }

    fun buildChildDocumentsUriUsingTree(tree: Uri, id: String): Uri =
        Uri.parse(buildDocumentUriUsingTree(tree, id).toString() + "?" + ASK + "=" + Uri.encode(id))

    fun isTreeUri(uri: Uri): Boolean = true

    fun isDocumentUri(context: Context, uri: Uri): Boolean = true

    /** The answer to an address made by [buildChildDocumentsUriUsingTree]; null for any other. */
    internal fun inside(uri: Uri, columns: Array<String>?): Cursor? {
        val id = uri.getQueryParameter(ASK) ?: return null
        val folder = Picked.file(Uri.parse(uri.toString().substringBefore('?'))) ?: return null
        val names = columns ?: arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        val out = MatrixCursor(names)
        for (f in folder.listFiles().orEmpty().filter { !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }) out
            .addRow(Array(names.size) { value(names[it], id, f) })
        return out
    }

    private fun value(name: String, id: String, f: File): Any? =
        when (name) {
            Document.COLUMN_DOCUMENT_ID -> id + "/" + f.name
            Document.COLUMN_DISPLAY_NAME -> f.name
            Document.COLUMN_MIME_TYPE ->
                if (f.isDirectory) Document.MIME_TYPE_DIR
                else MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension) ?: "application/octet-stream"
            Document.COLUMN_SIZE -> f.length()
            Document.COLUMN_LAST_MODIFIED -> f.lastModified()
            else -> null
        }
}
