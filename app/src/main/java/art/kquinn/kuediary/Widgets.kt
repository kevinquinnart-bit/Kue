// v2026.12.31
package art.kquinn.kuediary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import java.time.LocalDate
import java.time.YearMonth

/** The diary on the home screen: what is on today, and the month. Kept in step whenever the diary changes. */
object Widgets {
    fun refresh(context: Context) {
        val m = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
        runCatching {
            for (id in m.getAppWidgetIds(ComponentName(context, DayWidget::class.java))) m.updateAppWidget(id, day(context))
            for (id in m.getAppWidgetIds(ComponentName(context, MonthWidget::class.java))) m.updateAppWidget(id, month(context))
        }
            .onFailure { Report.note("home screen: " + it.message) }
    }

    private fun open(context: Context, where: String) =
        PendingIntent.getActivity(
            context,
            ("widget$where").hashCode(),
            Intent(context, MainActivity::class.java)
                .putExtra(KuePanelProvider.OPEN, where)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private val ROWS = listOf(R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5)
    private val BARS = listOf(R.id.bar1, R.id.bar2, R.id.bar3, R.id.bar4, R.id.bar5)
    private val TIMES = listOf(R.id.time1, R.id.time2, R.id.time3, R.id.time4, R.id.time5)
    private val NAMES = listOf(R.id.name1, R.id.name2, R.id.name3, R.id.name4, R.id.name5)

    private fun day(context: Context): RemoteViews {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        fun on(d: LocalDate) = Events.on(Diary.shown, d).filter { !it.done && it.event.answer != "no" }
        val left = on(today).filter { it.event.allDay || it.end > now }
        val (d, list) = if (left.isNotEmpty()) today to left else today.plusDays(1) to on(today.plusDays(1))
        val v = RemoteViews(context.packageName, R.layout.widget_day)
        v.setTextViewText(R.id.head, if (d == today) "Today" else "Tomorrow")
        v.setTextViewText(R.id.date, Say.day(d))
        v.setViewVisibility(R.id.none, if (list.isEmpty()) View.VISIBLE else View.GONE)
        for (i in ROWS.indices) {
            val o = list.getOrNull(i)
            v.setViewVisibility(ROWS[i], if (o == null) View.GONE else View.VISIBLE)
            if (o == null) continue
            v.setInt(BARS[i], "setBackgroundColor", Shelf.colour(o.event).toArgb())
            v.setTextViewText(TIMES[i], if (o.event.allDay) "All day" else Say.time(o.start))
            val more = if (i == ROWS.size - 1 && list.size > ROWS.size) "  +" + (list.size - ROWS.size) + " more" else ""
            v.setTextViewText(NAMES[i], o.event.title + Views.years(o) + more)
            v.setOnClickPendingIntent(ROWS[i], open(context, "edit:" + o.event.uid))
        }
        v.setOnClickPendingIntent(R.id.whole, open(context, "day:$d"))
        v.setOnClickPendingIntent(R.id.add, open(context, "add"))
        v.setOnClickPendingIntent(R.id.speak, open(context, "speak"))
        return v
    }

    private fun month(context: Context): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_month)
        val ym = YearMonth.now()
        v.setTextViewText(R.id.head, ym.atDay(1).format(Say.MONTH))
        v.setImageViewBitmap(R.id.picture, picture(context, ym))
        v.setOnClickPendingIntent(R.id.whole, open(context, "day:" + LocalDate.now()))
        v.setOnClickPendingIntent(R.id.add, open(context, "add"))
        return v
    }

    /** The month drawn: today filled yellow, a dot in its own colour for each thing on. */
    private fun picture(context: Context, ym: YearMonth): Bitmap {
        val w = 840
        val lead = Math.floorMod(ym.atDay(1).dayOfWeek.value - Ways.weekStart.value, 7)
        val rows = (lead + ym.lengthOfMonth() + 6) / 7
        val each = w / 7f
        val high = 96f
        val top = 60f
        val bmp = Bitmap.createBitmap(w, (top + rows * high).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val plain = ResourcesCompat.getFont(context, R.font.poppins_regular) ?: Typeface.DEFAULT
        val strong = ResourcesCompat.getFont(context, R.font.poppins_bold) ?: Typeface.DEFAULT_BOLD
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        p.typeface = plain
        p.textSize = 32f
        p.color = 0xFFB9C2D3.toInt()
        for (i in 0 until 7) c.drawText(Ways.weekStart.plus(i.toLong()).name.take(1), each * i + each / 2, 38f, p)
        val from = ym.atDay(1)
        val busy = HashMap<LocalDate, List<Int>>()
        for (o in Events.between(Diary.shown, Events.dayRange(from).first, Events.dayRange(from.plusMonths(1)).first)) {
            if (o.done) continue
            var d = Events.dayOf(o)
            val last = if (o.event.allDay) Events.days(o).second else d
            while (d <= last) {
                busy[d] = (busy[d].orEmpty() + Shelf.number(o.event)).distinct().take(4)
                d = d.plusDays(1)
            }
        }
        val today = LocalDate.now()
        for (n in 1..ym.lengthOfMonth()) {
            val d = ym.atDay(n)
            val x = each * ((lead + n - 1) % 7) + each / 2
            val y = top + high * ((lead + n - 1) / 7)
            if (d == today) {
                p.color = 0xFFFFD23F.toInt()
                c.drawCircle(x, y + 36f, 34f, p)
            }
            p.typeface = if (d == today) strong else plain
            p.textSize = 38f
            p.color = if (d == today) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
            c.drawText(n.toString(), x, y + 50f, p)
            val dots = busy[d].orEmpty()
            for ((i, k) in dots.withIndex()) {
                p.color = Shelf.colour(k).toArgb()
                c.drawCircle(x + (i - (dots.size - 1) / 2f) * 18f, y + 82f, 7f, p)
            }
        }
        return bmp
    }
}

/** What is on today, or tomorrow once today is over. */
class DayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = freshen(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle?) =
        freshen(context)
}

class MonthWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = freshen(context)
}

private fun freshen(context: Context) {
    Report.init(context)
    Diary.init(context)
    Widgets.refresh(context.applicationContext)
}
