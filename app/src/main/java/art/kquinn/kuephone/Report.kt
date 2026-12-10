package art.kquinn.kuephone

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * (v4, 10 December 2026: lists each widget and where it is, counts empty places, maps the pages.) What happened, kept on the phone as short lines, for "Copy report for Claude" in Settings. Holds no notification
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

    /** Each home page as last drawn: what it holds, whether it starts at a page mark, its widgets and its room. */
    private fun pageMap(): String {
        val l = Store.layout
        return "Rows " + (if (Phone.rows == 0) "fit" else Phone.rows.toString()) + ", one row " + Home.rowDp.toInt() + " dp, search bar " + (if (Phone.homeSearchBar) "on" else "off") + "\n" +
            Home.spans.mapIndexed { n, s ->
                val items = s.range.map { l.home.getOrNull(it) }
                "page " + (n + 1) + ": " + items.count { it is AppItem || it is FolderItem } + " apps and folders, " + items.count { it is Gap } + " empty places" +
                    (if (s.breakId != null) ", starts at a page mark" else "") +
                    l.widgets.filter { it.page == n }.let { w -> if (w.isEmpty()) "" else ", widgets " + w.joinToString(" + ") { it.heightDp.toString() + " dp" } } +
                    ", room for apps " + (Home.roomDp[n]?.toInt() ?: -1) + " dp"
            }.joinToString("\n") +
            "\nPage marks at places: " + l.home.withIndex().filter { it.value is PageBreak }.joinToString(", ") { (it.index + 1).toString() }.ifEmpty { "none" }
    }

    fun text(context: Context): String = synchronized(lines) {
        val l = Store.layout
        "KuePhone " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n" +
            "Android " + android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
            "Home screen: " + (if (isDefaultHome(context)) "KuePhone" else "another app") + " · " + Apps.all.size + " apps · " +
            l.home.size + " on home (" + l.home.count { it is FolderItem } + " folders, " + l.home.count { it is Gap } + " empty places) · " + l.dock.size + " in dock · " + l.widgets.size + " widgets" +
            (if (l.widgets.isEmpty()) "" else " (" + l.widgets.joinToString(", ") { (if (it.widgetId == KueCard.ID) "Kue card" else "#" + it.widgetId) + " " + KueCard.where(it.page) + " " + it.heightDp + " dp" } + ")") + "\n" +
            "Dots: " + (if (Phone.dots) "on" else "off") + ", access " + (if (Dots.allowed(context)) "allowed" else "not allowed") + " · " +
            Phone.columns + " across · icon " + Phone.iconDp + " dp\n" +
            pageMap() + "\n" +
            lines.takeLast(150).joinToString("\n")
    }
}
