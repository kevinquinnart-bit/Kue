// v2026.12.31
package art.kquinn.kuego

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The stops kept with a star: first in Near me wherever you are, and on the phone's home screen. */
object KeptStops {
    var list by mutableStateOf<List<Stop>>(emptyList())
        private set

    private lateinit var app: Context
    private val gson = Gson()

    private fun prefs() = app.getSharedPreferences("stops", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        list =
            runCatching { gson.fromJson(prefs().getString("kept", "[]"), Array<Stop>::class.java).toList() }
                .onFailure { Report.note("couldn't read the stops kept: " + it.message) }
                .getOrDefault(emptyList())
    }

    fun has(id: String) = list.any { it.id == id }

    fun flip(s: Stop) {
        list = if (has(s.id)) list.filter { it.id != s.id } else list + s
        prefs().edit().putString("kept", gson.toJson(list)).apply()
        StopWidget.look(app)
    }

    /** The kept ones first, nearest first when it is known where you are, then the [near] ones that aren't kept. */
    fun first(kept: List<Stop>, near: List<Stop>, here: Pt?): List<Stop> {
        val away = near.associate { it.id to it.metres }
        val mine = kept.map { s -> s.copy(metres = away[s.id] ?: here?.let { Maths.metres(it, s.pt) } ?: 0.0) }
        return (if (here == null) mine else mine.sortedBy { it.metres }) + near.filter { n -> kept.none { it.id == n.id } }
    }

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    /** The time of day it is due, [seconds] from [now]: still true when it is looked at ten minutes later. */
    fun at(now: Long, seconds: Int): String =
        Instant.ofEpochMilli(now + seconds * 1_000L).atZone(MyTrips.London).format(clock)

    class Line(val line: String, val to: String, val times: String)

    /** What the home screen has room for: the next [most] lines or ways, each with its next two times on the clock. */
    fun lines(all: List<Arrival>, now: Long, most: Int = 3): List<Line> =
        Tfl.grouped(all).take(most).map { (a, secs) ->
            Line(a.line, a.to, secs.take(2).joinToString("  ") { at(now, it) })
        }
}

/**
 * The next buses or trains at a kept stop, on the phone's home screen. Times are the clock's, not minutes to go, as
 * Android lets a widget look only now and then; a tap on the arrow looks again at once, and another goes on to the next
 * stop kept.
 */
class StopWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = held(context, 0)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AGAIN -> held(context, 0)
            NEXT -> held(context, 1)
            else -> super.onReceive(context, intent)
        }
    }

    private fun held(context: Context, on: Int) {
        val wait = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                show(context.applicationContext, on)
            } finally {
                runCatching { wait?.finish() }
            }
        }
    }

    companion object {
        private const val AGAIN = "art.kquinn.kuego.STOP_AGAIN"
        private const val NEXT = "art.kquinn.kuego.STOP_NEXT"

        /** Looks again after a stop is kept or let go. */
        fun look(context: Context) {
            CoroutineScope(Dispatchers.IO).launch { show(context.applicationContext, 0) }
        }

        private fun show(c: Context, on: Int) {
            val m = runCatching { AppWidgetManager.getInstance(c) }.getOrNull() ?: return
            runCatching {
                    val ids = m.getAppWidgetIds(ComponentName(c, StopWidget::class.java))
                    if (ids.isEmpty()) return
                    Report.init(c)
                    Go.init(c)
                    KeptStops.init(c)
                    val kept = KeptStops.list
                    val prefs = c.getSharedPreferences("stops", Context.MODE_PRIVATE)
                    val which = if (kept.isEmpty()) 0 else Math.floorMod(prefs.getInt("shown", 0) + on, kept.size)
                    prefs.edit().putInt("shown", which).apply()
                    val stop = kept.getOrNull(which)
                    val now = System.currentTimeMillis()
                    val got = stop?.let { s -> runCatching { Tfl.arrivals(s.id) } }
                    val v = view(c, stop, got?.getOrNull()?.let { KeptStops.lines(it, now) }, now, kept.size)
                    for (id in ids) m.updateAppWidget(id, v)
                }
                .onFailure { Report.note("home screen: " + it.message) }
        }

        private fun press(c: Context, what: String) =
            PendingIntent.getBroadcast(
                c,
                what.hashCode(),
                Intent(c, StopWidget::class.java).setAction(what),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        /** [lines]: null when TfL couldn't be reached. */
        internal fun view(c: Context, stop: Stop?, lines: List<KeptStops.Line>?, now: Long, kept: Int): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_stop)
            v.setTextViewText(
                R.id.stop,
                if (stop == null) "No stop kept yet"
                else (if (stop.letter.length in 1..3) stop.letter + " · " else "") + stop.name,
            )
            val rows =
                listOf(
                    Triple(R.id.line1, R.id.to1, R.id.at1) to R.id.row1,
                    Triple(R.id.line2, R.id.to2, R.id.at2) to R.id.row2,
                    Triple(R.id.line3, R.id.to3, R.id.at3) to R.id.row3,
                )
            rows.forEachIndexed { i, (parts, row) ->
                val l = lines?.getOrNull(i)
                v.setViewVisibility(row, if (l == null || stop == null) View.GONE else View.VISIBLE)
                if (l != null) {
                    v.setTextViewText(parts.first, l.line)
                    v.setTextViewText(parts.second, l.to)
                    v.setTextViewText(parts.third, l.times)
                }
            }
            v.setTextViewText(
                R.id.foot,
                when {
                    stop == null -> "Tap here, then the star beside a stop"
                    lines == null -> "Couldn't reach TfL at " + KeptStops.at(now, 0)
                    lines.isEmpty() -> "Nothing due in the next half hour, looked at " + KeptStops.at(now, 0)
                    else -> "Looked at " + KeptStops.at(now, 0)
                },
            )
            v.setViewVisibility(R.id.again, if (stop == null) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.next, if (kept > 1) View.VISIBLE else View.GONE)
            v.setOnClickPendingIntent(R.id.again, press(c, AGAIN))
            v.setOnClickPendingIntent(R.id.next, press(c, NEXT))
            v.setOnClickPendingIntent(R.id.whole, Bells.open(c, "near"))
            return v
        }
    }
}
