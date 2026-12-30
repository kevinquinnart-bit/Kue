// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy problem report" in Settings: reminders sent and anything
 * that went wrong. No names or amounts of payments go in it.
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
            "KueMoney " +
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
                "Payments: " +
                (if (Money.ready())
                    Money.payments.size.toString() + " (" + Money.payments.count { it.stopped } + " cancelled)"
                else "not loaded") +
                " · reminders " +
                (if (Money.remind) "on" else "off") +
                "\n" +
                (if (Books.ready()) spending(context) + "\n" else "") +
                "\n" +
                lines.takeLast(200).joinToString("\n")
        }

    /** Whether bank apps are read, and how many movements came each way. */
    private fun spending(context: Context): String {
        val from = Books.txns.groupingBy { it.source }.eachCount()
        return "Notifications: " +
            (if (NoticeListener.allowed(context)) "read" else "not allowed") +
            " · bank apps here: " +
            Banks.onPhone(context, Books.area).size +
            " · movements: " +
            Books.txns.size +
            " (" +
            (from["notice"] ?: 0) +
            " from notifications, " +
            (from["csv"] ?: 0) +
            " from statements) · waiting: " +
            Books.waiting.size +
            " · hidden by Android: " +
            Books.choices.hidden.size
    }
}
