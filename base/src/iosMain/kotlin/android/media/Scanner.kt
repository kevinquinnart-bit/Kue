// v2026.12.25
package android.media

import android.content.Context
import android.net.Uri
import java.io.File

/** The iPhone finds new files by itself. */
object MediaScannerConnection {
    fun interface OnScanCompletedListener {
        fun onScanCompleted(path: String, uri: Uri?)
    }

    fun scanFile(
        context: Context,
        paths: Array<String>,
        kinds: Array<String>?,
        then: OnScanCompletedListener?,
    ) {
        for (p in paths) then?.onScanCompleted(p, Uri.fromFile(File(p)))
    }
}
