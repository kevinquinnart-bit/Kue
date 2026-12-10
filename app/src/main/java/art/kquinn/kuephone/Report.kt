package art.kquinn.kuephone

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * (v3, 10 December 2026: lists each widget and where it is, and counts empty places.) What happened, kept on the phone as short lines, for "Copy report for Claude" in Settings. Holds no notification
 * words and no contacts: only what KuePhone did and what came back.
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

    fun note(text: String) = synchronized(lines) {
        val line = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) + "  " + text
        lines += line
        while (lines.size > 300) lines.removeAt(0)
        runCatching { file?.writeText(lines.joinToString("\n")) }
    }

    fun text(context: Context): String = synchronized(lines) {
        val l = Store.layout
        "KuePhone " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n" +
            "Android " + android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
            "Home screen: " + (if (isDefaultHome(context)) "KuePhone" else "another app") + " · " + Apps.all.size + " apps · " +
            l.home.size + " on home (" + l.home.count { it is FolderItem } + " folders, " + l.home.count { it is Gap } + " empty places) · " + l.dock.size + " in dock · " + l.widgets.size + " widgets" +
            (if (l.widgets.isEmpty()) "" else " (" + l.widgets.joinToString(", ") { (if (it.widgetId == KueCard.ID) "Kue card" else "#" + it.widgetId) + " " + KueCard.where(it.page) + " " + it.heightDp + " dp" } + ")") + "\n" +
            "Dots: " + (if (Phone.dots) "on" else "off") + ", access " + (if (Dots.allowed(context)) "allowed" else "not allowed") + " · " +
            Phone.columns + " across · icon " + Phone.iconDp + " dp\n\n" +
            lines.takeLast(150).joinToString("\n")
    }
}
