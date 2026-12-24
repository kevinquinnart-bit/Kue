// v2026.12.24
package art.kquinn.kuego

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * What KueGo shows on KuePhone's home screen (see [KuePanelProvider]): "Line status", the Tube, Overground, Elizabeth
 * line, DLR and tram lines with a problem (or good service on all), from TfL, read again at most once a minute. A tap
 * opens KueGo.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("lines" to "Line status")

    private var last: List<LineState>? = null
    private var at = 0L
    private var started = false

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "lines") return emptyList()
        if (!started) {
            Report.init(context.applicationContext)
            Handler(Looper.getMainLooper()).post { Go.init(context.applicationContext) }
            started = true
        }
        val now = System.currentTimeMillis()
        val lines =
            if (last != null && now - at < 60_000) last!!
            else
                runCatching { Tfl.status() }
                    .onSuccess {
                        last = it
                        at = now
                    }
                    .getOrElse { e ->
                        return listOf(PanelRow("line", "Couldn't reach TfL", e.message?.take(40).orEmpty(), "open:"))
                    }
        val bad = lines.filter { it.problem }
        return buildList {
            if (bad.isEmpty())
                add(
                    PanelRow(
                        "line",
                        if (lines.all { it.closed }) "Lines closed for the night" else "Good service on all lines",
                        "",
                        "open:",
                    )
                )
            for (l in bad.take(4)) add(PanelRow("line", l.name, l.words, "open:"))
            if (bad.size > 4) add(PanelRow("line", "+" + (bad.size - 4) + " more lines with problems", "", "open:"))
        }
    }

    fun act(context: Context, action: String): String? = null
}
