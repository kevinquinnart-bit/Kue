package art.kquinn.kuego

// v0.1 (13 December 2026): the first KueGo.

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy report for Claude" in Settings: anything that went
 * wrong. No places or journeys go in it.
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

    fun note(text: String) = synchronized(lines) {
        val line = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) + "  " + text
        lines += line
        while (lines.size > 400) lines.removeAt(0)
        runCatching { file?.writeText(lines.joinToString("\n")) }
    }

    fun text(context: Context): String = synchronized(lines) {
        "KueGo " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n" +
            "Android " + android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
            "Live times kept fresh: " + (if (Go.fresh) "yes" else "no") + " · start from where you are: " + (if (Go.startHere) "yes" else "no") +
                " · TfL key: " + (if (Go.tflKey.isNotBlank()) "yes" else "no") + " · location allowed: " + (if (Where.allowed(context)) "yes" else "no") + "\n\n" +
            lines.takeLast(200).joinToString("\n")
    }
}
