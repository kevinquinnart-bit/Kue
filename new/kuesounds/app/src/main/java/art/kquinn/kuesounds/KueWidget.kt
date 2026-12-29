// v2026.12.24
package art.kquinn.kuesounds

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors

/**
 * KueSounds on the home screen: what is playing, or was last, with play or pause, next, and the moon for the sleep
 * timer. A tap on the words opens KueSounds. The player keeps it up to date (see [PlaybackService]).
 */
class KueWidget : AppWidgetProvider() {
    companion object {
        private const val ACT = "art.kquinn.kuesounds.WIDGET"

        // What the widget shows, kept so a new widget or a phone restart shows the last thing played.
        private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

        /** Shows [title] by [below], playing or not, on every KueSounds widget. */
        fun show(context: Context, title: String, below: String, playing: Boolean) {
            val c = context.applicationContext
            if (title.isNotEmpty()) prefs(c).edit().putString("title", title).putString("below", below).apply()
            prefs(c).edit().putBoolean("playing", playing).apply()
            draw(c)
        }

        fun draw(c: Context) {
            val mgr = AppWidgetManager.getInstance(c) ?: return
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(c, KueWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val p = prefs(c)
            val playing = p.getBoolean("playing", false)
            val v = RemoteViews(c.packageName, R.layout.kue_widget)
            v.setTextViewText(R.id.w_label, if (playing) "Playing now" else "Continue listening")
            v.setTextViewText(R.id.w_title, p.getString("title", null) ?: "KueSounds")
            v.setTextViewText(R.id.w_below, p.getString("below", null).orEmpty())
            v.setImageViewResource(R.id.w_play, if (playing) R.drawable.kue_w_pause else R.drawable.kue_w_play)
            val open =
                PendingIntent.getActivity(
                    c,
                    0,
                    Intent(c, MainActivity::class.java)
                        .setAction(CarLibrary.OPEN_PLAYER)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            v.setOnClickPendingIntent(R.id.w_root, open)
            v.setOnClickPendingIntent(R.id.w_play, action(c, "toggle", 1))
            v.setOnClickPendingIntent(R.id.w_next, action(c, "next", 2))
            v.setOnClickPendingIntent(R.id.w_sleep, action(c, "sleep", 3))
            mgr.updateAppWidget(ids, v)
        }

        private fun action(c: Context, what: String, code: Int): PendingIntent =
            PendingIntent.getBroadcast(
                c,
                code,
                Intent(c, KueWidget::class.java).setAction(ACT).putExtra("what", what),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = draw(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACT) return
        val what = intent.getStringExtra("what").orEmpty()
        val app = context.applicationContext
        // Play, pause and next go straight to the player, which starts if it isn't running; the sleep timer steps on
        // like the player's own button. Nothing ever played: KueSounds opens.
        val done = goAsync()
        val future =
            MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java)))
                .buildAsync()
        future.addListener(
            {
                try {
                    val c = runCatching { future.get() }.getOrNull()
                    if (c == null || c.mediaItemCount == 0) {
                        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } else
                        when (what) {
                            "toggle" ->
                                if (c.isPlaying) c.pause()
                                else {
                                    if (c.playbackState == Player.STATE_IDLE) c.prepare()
                                    c.play()
                                }
                            "next" -> c.seekToNext()
                            "sleep" -> {
                                Playing.connect(app)
                                Playing.nextSleep()
                                Scanner.note("widget: sleep timer stepped on")
                            }
                        }
                    c?.let { m ->
                        Handler(Looper.getMainLooper()).postDelayed({ m.release() }, 1500)
                    }
                } finally {
                    done.finish()
                }
            },
            MoreExecutors.directExecutor(),
        )
    }
}
