package art.kquinn.kuediary

// v0.1 (21 December 2026): KueDiary's panel for KuePhone's home screen.

import android.content.Context
import java.time.LocalDate

/**
 * What KueDiary shows on KuePhone's home screen (see [KuePanelProvider]): "Diary", today's entries with their times (or
 * tomorrow's when today is clear), and Add. A tap on an entry opens KueDiary at its day.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("diary" to "Diary")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "diary") return emptyList()
        Diary.init(context)
        val today = LocalDate.now()
        val on = Events.on(Diary.live, today)
        val (day, list) = if (on.isNotEmpty()) today to on else today.plusDays(1) to Events.on(Diary.live, today.plusDays(1))
        val rows = ArrayList<PanelRow>()
        rows += PanelRow("title", if (day == today) "Today" else "Tomorrow", Say.day(day))
        if (list.isEmpty()) rows += PanelRow("line", "Nothing on today or tomorrow", "", "open:day:$today")
        for (o in list.take(4)) rows += PanelRow("line", o.event.title, if (o.event.allDay) "All day" else Say.time(o.start), "open:day:$day")
        if (list.size > 4) rows += PanelRow("line", "+" + (list.size - 4) + " more", "", "open:day:$day")
        rows += PanelRow("button", "Add", "", "open:add")
        return rows
    }

    fun act(context: Context, action: String): String? = null
}
