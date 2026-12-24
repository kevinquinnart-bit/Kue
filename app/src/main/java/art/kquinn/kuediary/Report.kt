// v2026.12.24
package art.kquinn.kuediary

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy problem report" in Settings: anything that went wrong. No
 * entries go in it.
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

    fun text(context: Context): String =
        synchronized(lines) {
            "KueDiary " +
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
                "Diary: " +
                Diary.live.size +
                " entries · phone calendar " +
                (if (PhoneCalendar.allowed(context)) "allowed" else "not allowed") +
                " · journal " +
                Journal.days.size +
                " days" +
                (if (Lock.on) ", locked" else "") +
                " · copies kept " +
                Diary.kept().size +
                "\n\n" +
                lines.takeLast(200).joinToString("\n")
        }
}
