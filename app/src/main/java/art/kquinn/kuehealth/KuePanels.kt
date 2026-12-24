// v2026.12.24
package art.kquinn.kuehealth

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What KueHealth shows on KuePhone's home screen (see [KuePanelProvider]): "Medicines and appointments", today's doses
 * not yet taken (tap one to mark it taken, from there), then the next appointment. KuePhone's own Health panel has the
 * readings.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("care" to "Medicines and appointments")

    private fun ready(context: Context) {
        if (Mine.ready()) return
        onMain {
            if (!Mine.ready()) {
                Report.init(context.applicationContext)
                KueSettings.init(context.applicationContext)
                Mine.init(context.applicationContext)
            }
        }
    }

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "care") return emptyList()
        ready(context)
        val k = Mine.kept
        val today = LocalDate.now()
        val doses = Records.doses(k.medicines, k.taken, today)
        val next = Records.coming(k.appointments, LocalDateTime.now()).firstOrNull()
        return buildList {
            for (d in doses.filter { !it.taken }.take(3)) add(
                PanelRow(
                    "line",
                    d.medicine.name + if (d.medicine.dose.isEmpty()) "" else " · " + d.medicine.dose,
                    Records.time(d.time),
                    "take:" + d.key,
                )
            )
            if (doses.isNotEmpty() && doses.all { it.taken })
                add(PanelRow("line", "Today's medicines all taken", "", "open:"))
            if (next != null) add(PanelRow("line", next.what, Records.whenIs(next.at, today), "open:"))
            if (isEmpty()) add(PanelRow("line", "No medicines or appointments", "Add them", "open:"))
        }
    }

    /** A dose marked taken from the home screen, as from the reminder's "Taken". */
    fun act(context: Context, action: String): String? {
        if (!action.startsWith("take:")) return null
        ready(context)
        val key = action.removePrefix("take:")
        val name = Mine.kept.medicines.firstOrNull { key.startsWith(it.id + "|") }?.name ?: "Dose"
        onMain { Mine.take(key, true) }
        return "$name marked taken"
    }

    /** Runs [f] on KueHealth's main thread and waits for it (a moment at most): the record is changed there. */
    private fun onMain(f: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            f()
            return
        }
        val done = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                f()
            } finally {
                done.countDown()
            }
        }
        done.await(3, TimeUnit.SECONDS)
    }
}
