// v2026.12.29
package art.kquinn.kuebooks

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy problem report" in Settings: what was looked for in Drive
 * and folders, and anything that went wrong. No passes and no secrets go in it.
 */
object Report {
    private val lines = ArrayList<String>()
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "report.txt")
        synchronized(lines) {
            lines.clear()
            runCatching { lines.addAll(file!!.readLines().takeLast(400)) }
        }
    }

    fun note(text: String) =
        synchronized(lines) {
            val line = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) + "  " + text
            lines += line
            while (lines.size > 400) lines.removeAt(0)
            runCatching { file?.writeText(lines.joinToString("\n")) }
        }

    fun text(): String =
        synchronized(lines) {
            "KueBooks " +
                BuildConfig.VERSION_NAME +
                " (" +
                BuildConfig.VERSION_CODE +
                ")\n" +
                "Android " +
                Build.VERSION.RELEASE +
                " · " +
                Build.MANUFACTURER +
                " " +
                Build.MODEL +
                "\n" +
                "Google accounts: " +
                Google.accounts().joinToString().ifEmpty { "none" } +
                " · phone folders " +
                Shelf.folders().size +
                "\n" +
                "Books: " +
                Shelf.books.size +
                " (" +
                Shelf.books.groupBy { it.kind }.entries.joinToString { it.key + " " + it.value.size } +
                ") · audiobooks " +
                Audiobooks.books.size +
                " (KueSounds " +
                Audiobooks.source.name.lowercase() +
                ") · Drive copies on phone " +
                (Shelf.downloadedBytes() / 1_000_000) +
                " MB\n\n" +
                lines.takeLast(200).joinToString("\n")
        }
}
