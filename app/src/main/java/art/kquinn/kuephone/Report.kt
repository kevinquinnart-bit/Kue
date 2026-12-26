// v2026.12.26
package art.kquinn.kuephone

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened, kept on the phone as short lines, for "Copy problem report" in Settings. Holds no notification words
 * and no contacts: only what KuePhone did and what came back.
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

    /** What in KuePhone is asking, the nearest first, for a note about something that should not come of itself. */
    fun by(): String =
        Throwable()
            .stackTrace
            .filter { it.className.startsWith("art.kquinn.kuephone.") && it.className.substringAfterLast('.') !in OWN }
            .take(4)
            .joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber }

    private val OWN = setOf("Report", "Store")

    /** Each home page as last drawn: what it holds, whether it starts at a page mark, its widgets and its room. */
    private fun pageMap(): String {
        val l = Store.layout
        val g = Store.grid ?: return "Grid not drawn yet\n"
        val occ = l.occupancy(g)
        return "Grid " +
            g.rows +
            " rows by " +
            g.cols +
            " across, one row " +
            g.rowDp.toInt() +
            " dp, top rows kept " +
            g.topRows +
            ", foot rows kept " +
            g.bottomRows +
            "\n" +
            (0 until l.pageCount).joinToString("\n") { n ->
                val apps = l.spots.values.count { it.page == n }
                val free = (0 until g.rows).sumOf { r -> (0 until g.cols).count { c -> occ.free(n, r, c) } }
                "page " +
                    (n + 1) +
                    ": " +
                    apps +
                    " apps and folders, " +
                    free +
                    " free places" +
                    l.widgets
                        .filter { it.page == n }
                        .let { w ->
                            if (w.isEmpty()) ""
                            else
                                ", widgets " +
                                    w.joinToString(" + ") { x ->
                                        val (rs, cs) = x.spanOn(g, x.page)
                                        "row " + (x.row + 1) + " col " + (x.col + 1) + " " + rs + "x" + cs
                                    }
                        }
            } +
            "\n"
    }

    /** The apps the sort can't place (Misc), by name and package, so the rules can be widened from real ones. */
    private fun miscLine(): String {
        val misc = Apps.facts().filter { Categories.folderOf(it) == Categories.MISC }
        return "Sort leaves in Misc (" +
            misc.size +
            "): " +
            misc.take(80).joinToString("; ") {
                it.label + " " + it.pkg + (if (it.roles.isEmpty()) "" else " [" + it.roles.joinToString(",") + "]")
            } +
            "\n"
    }

    /** The apps in no folder, where each folder is, and how the dock and the rows of apps stand. */
    private fun folderLine(): String {
        val none = Categories.unfiled(Store.layout, Apps.facts())
        return "In no folder (" +
            none.size +
            ")" +
            (if (none.isEmpty()) ""
            else ": " + none.take(40).joinToString(", ") { Apps.byKey[it.first]?.label ?: it.first }) +
            "\n" +
            "Folders: " +
            Where.folders() +
            "\n" +
            "Layout " +
            (if (Phone.layoutLocked) "locked" else "not locked") +
            ", dock " +
            Phone.dockRows +
            " rows of " +
            Phone.dockColumns +
            (if (Phone.dockExpand) ", second put away" else "") +
            (if (Phone.dockFolded) ", pulled down" else "") +
            (if (Nav.dockOpen) ", open" else "") +
            (if (Phone.onePage) ", one page only" else "") +
            (if (Drags.now != null || Drags.widget != null) ", something being dragged" else "") +
            (if (Pick.on) ", " + Pick.ids.size + " ticked" else "") +
            "\n" +
            "Rows of apps: " +
            CardRows.NAMES[Phone.cardOrder] +
            (if (Phone.cardFoldersAbove) ", folders above" else "") +
            ", " +
            RowsView.shownRows.joinToString(" + ") { it.size.toString() } +
            "\n"
    }

    fun text(context: Context): String =
        synchronized(lines) {
            val l = Store.layout
            "KuePhone " +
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
                "Home screen: " +
                (if (isDefaultHome(context)) "KuePhone" else "another app") +
                " · " +
                Apps.all.size +
                " apps · " +
                l.home.size +
                " on home (" +
                l.home.count { it is FolderItem } +
                " folders) · " +
                l.dock.size +
                " in dock · " +
                l.widgets.size +
                " widgets" +
                (if (l.widgets.isEmpty()) ""
                else
                    " (" +
                        l.widgets.joinToString(", ") {
                            (l.panelWidgets[it.widgetId] ?: ("#" + it.widgetId)) +
                                (l.inside[it.widgetId]?.ids?.joinToString("+", "[", "]") { t ->
                                    l.panelWidgets[t].orEmpty()
                                } ?: "") +
                                " " +
                                KueCard.where(it.page) +
                                " " +
                                it.heightDp +
                                " dp"
                        } +
                        ")") +
                "\n" +
                "Dots: " +
                (if (Phone.dots) "on" else "off") +
                ", access " +
                (if (Dots.allowed(context)) "allowed" else "not allowed") +
                " · " +
                Phone.columns +
                " across · icon " +
                Phone.iconDp +
                " dp\n" +
                "Next alarm clock: " +
                KueCard.alarmLine(context) +
                "\n" +
                Messages.report(context) +
                "\n" +
                pageMap() +
                miscLine() +
                folderLine() +
                "\n" +
                lines.takeLast(150).joinToString("\n")
        }
}
