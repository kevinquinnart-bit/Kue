package art.kquinn.kuemoney

// v1 (19 December 2026): KueMoney's panel for KuePhone's home screen.

import android.content.Context
import java.time.LocalDate

/**
 * What KueMoney shows on KuePhone's home screen (see [KuePanelProvider]): "Payments", what is still to go this month,
 * then the next few payments and free trials ending in the next two weeks. A tap opens KueMoney.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("due" to "Payments")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "due") return emptyList()
        val list = Money.load(context)
        if (list.isEmpty()) return listOf(PanelRow("line", "No payments yet", "Add one", "open:"))
        val today = LocalDate.now()
        val coming = Sums.coming(list, today, 14)
        return buildList {
            add(PanelRow("number", Sums.money(Sums.leftThisMonth(list, today)), "still to go this month", "open:"))
            if (coming.isEmpty()) add(PanelRow("line", "Nothing due in the next two weeks", "", "open:"))
            for (c in coming.take(3)) add(
                PanelRow(
                    "line",
                    if (c.trial) c.what + " trial ends" else c.what,
                    (if (c.trial) "" else Sums.money(c.pence) + " · ") + Sums.inWords(Sums.daysTo(c.day, today)),
                    "open:",
                ),
            )
        }
    }

    fun act(context: Context, action: String): String? = null
}
