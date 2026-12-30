// v2026.12.30
package art.kquinn.kuebooks

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps a book being read aloud going when KueBooks isn't on the screen, with its buttons in the pull-down, on the lock
 * screen and on headphones.
 */
class ReadingService : Service() {
    private lateinit var session: MediaSession
    private var shown = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(CHANNEL, "Reading aloud", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "The buttons for a book that is being read aloud"
                    setShowBadge(false)
                }
            )
        session =
            MediaSession(this, "KueBooks").apply {
                setCallback(
                    object : MediaSession.Callback() {
                        override fun onPlay() = Voice.resume()

                        override fun onPause() = Voice.pause()

                        override fun onStop() = Voice.stop()

                        override fun onSkipToNext() = Voice.step(1)

                        override fun onSkipToPrevious() = Voice.step(-1)

                        override fun onFastForward() = Voice.step(1)

                        override fun onRewind() = Voice.step(-1)
                    }
                )
            }
        Voice.onChange = ::refresh
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TOGGLE -> Voice.toggle()
            BACK -> Voice.step(-1)
            ON -> Voice.step(1)
            STOP -> Voice.stop()
        }
        refresh()
        return START_NOT_STICKY
    }

    private fun refresh() {
        val from = Voice.source
        if (!Voice.speaking || from == null) {
            // Started in the background it must be in front for a moment before it may stop.
            runCatching { front(note("", "")) }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            session.isActive = false
            stopSelf()
            return
        }
        val now = from.title + from.part
        if (now != shown) {
            shown = now
            val cover = Shelf.coverFile(Voice.bookId).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, from.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, from.author.ifBlank { from.part })
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, from.part)
                    .apply { if (cover != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover) }
                    .build()
            )
        }
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_STOP
                )
                .setState(
                    if (Voice.paused) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    Voice.rate,
                )
                .build()
        )
        session.isActive = true
        val notice = note(from.title, from.part)
        runCatching { front(notice) }.onFailure { Report.note("reading aloud isn't kept going: " + it.message) }
        // Paused, the notice can be swiped away.
        if (Voice.paused) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
    }

    private fun front(notice: Notification) =
        ServiceCompat.startForeground(this, NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)

    private fun note(title: String, part: String): Notification {
        fun does(what: String) =
            PendingIntent.getService(
                this,
                what.hashCode(),
                Intent(this, ReadingService::class.java).setAction(what),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        fun button(icon: Int, name: String, what: String) =
            Notification.Action.Builder(Icon.createWithResource(this, icon), name, does(what)).build()
        val opens =
            PendingIntent.getActivity(
                this,
                NOTICE,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.kue_status)
            .setContentTitle(title)
            .setContentText(part)
            .setContentIntent(opens)
            .setDeleteIntent(does(STOP))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(button(R.drawable.read_back, "Back a sentence", BACK))
            .addAction(
                if (Voice.paused) button(R.drawable.read_play, "Read on", TOGGLE)
                else button(R.drawable.read_pause, "Pause", TOGGLE)
            )
            .addAction(button(R.drawable.read_on, "On a sentence", ON))
            .addAction(button(R.drawable.read_stop, "Stop", STOP))
            .setStyle(
                Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    /** KueBooks was swiped away from the recent apps: the reading ends with it. */
    override fun onTaskRemoved(rootIntent: Intent?) = Voice.stop()

    override fun onDestroy() {
        Voice.onChange = {}
        session.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "reading"
        private const val NOTICE = 41
        private const val TOGGLE = "art.kquinn.kuebooks.READ_TOGGLE"
        private const val BACK = "art.kquinn.kuebooks.READ_BACK"
        private const val ON = "art.kquinn.kuebooks.READ_ON"
        private const val STOP = "art.kquinn.kuebooks.READ_STOP"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ReadingService::class.java)) }
                .onFailure { Report.note("reading aloud isn't kept going: " + it.message) }
        }
    }
}
