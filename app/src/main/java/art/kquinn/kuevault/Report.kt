// v2026.12.24
package art.kquinn.kuevault

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy problem report" in Settings. Holds no file contents and no
 * passwords: only what KueVault did and what came back.
 */
object Report {
    private val lines = ArrayList<String>()
    private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "report.txt")
        synchronized(lines) {
            lines.clear()
            runCatching { lines.addAll(file!!.readLines().takeLast(300)) }
        }
    }

    fun note(text: String) =
        synchronized(lines) {
            val line = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) + "  " + text
            lines += line
            while (lines.size > 300) lines.removeAt(0)
            runCatching { file?.writeText(lines.joinToString("\n")) }
        }

    fun text(): String =
        synchronized(lines) {
            "KueVault " +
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
                "Places: " +
                Vault.places.joinToString {
                    Vault.describe(it) +
                        (Vault.sectionsIn(it.id)
                            .takeIf { s -> s.isNotEmpty() }
                            ?.joinToString(prefix = " (", postfix = ")") { s -> s.title } ?: "")
                } +
                "\n\n" +
                lines.takeLast(150).joinToString("\n")
        }
}
