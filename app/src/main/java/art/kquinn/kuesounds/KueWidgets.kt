// v2026.12.24
package art.kquinn.kuesounds

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** The two widgets beside [KueWidget]. */
object KueWidgets {
    /** Opens KueSounds on one of the sleep sounds parts ("sleep", "relax", "focus", "meditate"). */
    const val OPEN_RELAX = "art.kquinn.kuesounds.OPEN_RELAX"

    /** One tap into Sleep, Relax, Focus or Meditation. */
    class Relax : AppWidgetProvider() {
        override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val v = RemoteViews(context.packageName, R.layout.kue_widget_relax)
            listOf(
                    R.id.r_sleep to "sleep",
                    R.id.r_relax to "relax",
                    R.id.r_focus to "focus",
                    R.id.r_meditate to "meditate",
                )
                .forEachIndexed { i, (view, part) ->
                    val open =
                        Intent(context, MainActivity::class.java)
                            .setAction(OPEN_RELAX)
                            .putExtra("part", part)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    v.setOnClickPendingIntent(
                        view,
                        PendingIntent.getActivity(
                            context,
                            40 + i,
                            open,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        ),
                    )
                }
            manager.updateAppWidget(ids, v)
        }
    }

    /** The next three things to play; a tap opens the player. */
    class Queue : AppWidgetProvider() {
        override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = drawQueue(context)
    }

    private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

    /** Keeps the next things to play and redraws the Up next widgets. Called by the player as the line-up changes. */
    fun showQueue(context: Context, next: List<String>) {
        val c = context.applicationContext
        prefs(c).edit().putString("next", next.take(3).joinToString("\n")).apply()
        drawQueue(c)
    }

    private fun drawQueue(c: Context) {
        val mgr = AppWidgetManager.getInstance(c) ?: return
        val ids = runCatching { mgr.getAppWidgetIds(ComponentName(c, Queue::class.java)) }.getOrNull() ?: return
        if (ids.isEmpty()) return
        val next = prefs(c).getString("next", "").orEmpty().split('\n').filter { it.isNotBlank() }
        val v = RemoteViews(c.packageName, R.layout.kue_widget_queue)
        v.setTextViewText(R.id.q_1, next.getOrNull(0) ?: "Nothing lined up")
        v.setTextViewText(R.id.q_2, next.getOrNull(1).orEmpty())
        v.setTextViewText(R.id.q_3, next.getOrNull(2).orEmpty())
        val open =
            Intent(c, MainActivity::class.java)
                .setAction(CarLibrary.OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        v.setOnClickPendingIntent(
            R.id.q_root,
            PendingIntent.getActivity(c, 50, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        mgr.updateAppWidget(ids, v)
    }
}
