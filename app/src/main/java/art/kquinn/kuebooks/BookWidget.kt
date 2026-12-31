// v2026.12.31
package art.kquinn.kuebooks

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate

/** The book being read, on the phone's home screen: its cover, how far through, and a tap to carry on. */
class BookWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        fun refresh(context: Context) {
            val c = context.applicationContext
            val m = runCatching { AppWidgetManager.getInstance(c) }.getOrNull() ?: return
            runCatching {
                val ids = m.getAppWidgetIds(ComponentName(c, BookWidget::class.java))
                if (ids.isEmpty()) return
                if (!Shelf.ready()) {
                    Report.init(c)
                    Shelf.init(c)
                }
                val v = view(c)
                for (id in ids) m.updateAppWidget(id, v)
            }
                .onFailure { Report.note("home screen: " + it.message) }
        }

        internal fun view(c: Context): RemoteViews {
            val v = RemoteViews(c.packageName, R.layout.widget_book)
            val places = Shelf.places
            val b = Rules.order(Shelf.books, places).firstOrNull { b -> places[b.id]?.let { it.at > 0 && !it.done } == true && Amazon.shopOf(b.kind) == null }
            val p = b?.let { places[it.id] }
            val cover = b?.let { Shelf.coverFile(it.id) }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
            if (cover == null) v.setViewVisibility(R.id.cover, View.GONE)
            else {
                v.setViewVisibility(R.id.cover, View.VISIBLE)
                // Small enough to be handed to the home screen.
                val tall = 360
                v.setImageViewBitmap(R.id.cover, if (cover.height > tall) Bitmap.createScaledBitmap(cover, (cover.width * tall / cover.height).coerceAtLeast(1), tall, true) else cover)
            }
            v.setTextViewText(R.id.name, b?.title ?: "Nothing being read")
            v.setViewVisibility(R.id.bar, if (b == null) View.GONE else View.VISIBLE)
            if (b != null && p != null) {
                v.setProgressBar(R.id.bar, 100, (Rules.progress(b.kind, p) * 100).toInt(), false)
                v.setTextViewText(R.id.far, FinishBy.words(c, b, p, LocalDate.now().toEpochDay()).ifEmpty { Rules.progressWords(b.kind, p) })
            } else v.setTextViewText(R.id.far, "Tap to choose a book")
            v.setOnClickPendingIntent(
                R.id.whole,
                PendingIntent.getActivity(c, 71, Intent(c, MainActivity::class.java).putExtra(KuePanelProvider.OPEN, if (b == null) "" else "book:" + b.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
            return v
        }
    }
}
