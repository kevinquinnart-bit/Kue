// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import java.time.LocalDate

/**
 * What KueDiary shows on KuePhone's home screen (see [KuePanelProvider]): "Diary", today's entries with their times (or
 * tomorrow's when today is clear), and Add. A tap on an entry opens KueDiary at its day. "Daily" has the day's words.
 * The journal is never shown here.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("diary" to "Diary", "daily" to "Daily")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id == "daily") return daily(context)
        if (id != "diary") return emptyList()
        Diary.init(context)
        val today = LocalDate.now()
        fun on(d: LocalDate) = Events.on(Diary.shown, d).filter { !it.done && it.event.answer != "no" }
        val now = on(today)
        val (day, list) = if (now.isNotEmpty()) today to now else today.plusDays(1) to on(today.plusDays(1))
        val rows = ArrayList<PanelRow>()
        rows += PanelRow("title", if (day == today) "Today" else "Tomorrow", Say.day(day))
        if (list.isEmpty()) rows += PanelRow("line", "Nothing on today or tomorrow", "", "open:day:$today")
        for (o in list.take(4)) rows +=
            PanelRow("line", o.event.title, if (o.event.allDay) "All day" else Say.time(o.start), "open:day:$day")
        if (list.size > 4) rows += PanelRow("line", "+" + (list.size - 4) + " more", "", "open:day:$day")
        rows += PanelRow("button", "Add", "", "open:add")
        return rows
    }

    private fun daily(context: Context): List<PanelRow> {
        Daily.init(context)
        val today = LocalDate.now()
        val rows = ArrayList<PanelRow>()
        rows += PanelRow("title", "Daily", Say.day(today))
        if (Daily.shows("thought")) Daily.thought(today)?.let { rows += PanelRow("line", it.text, "", "open:daily") }
        if (Daily.shows("saint"))
            (Church.moving(today) ?: Daily.saints(today).firstOrNull())?.let {
                rows += PanelRow("line", it, "", "open:daily")
            }
        if (Daily.shows("fact")) Daily.fact(today)?.let { rows += PanelRow("line", it, "", "open:daily") }
        if (rows.size == 1) rows += PanelRow("line", "Choose what's here", "", "open:daily")
        return rows
    }

    fun act(context: Context, action: String): String? = null
}
