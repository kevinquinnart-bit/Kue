// v2027.1.1.1
package art.kquinn.kuephone

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat

/**
 * Notifications for the home screen: the counts on icons, each app's notifications in its hold menu (open or clear them
 * there), and what is playing for the Now playing panel. Android runs it only once the person has allowed KuePhone
 * "notification access". Nothing is kept or sent anywhere.
 */
class Dots : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        connected = true
        Voice.load(this)
        refresh()
        Messages.seen()
        Media.start(this)
    }

    override fun onListenerDisconnected() {
        instance = null
        connected = false
        counts = emptyMap()
        notes = emptyMap()
        Messages.waiting = emptyList()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
        // Only while the home screen is there to say what is locked and who is on quick dial.
        if (sbn != null && Apps.loaded) Voice.arrived(this, sbn.key)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        Messages.look(this, list.toList())
        AppCall.look(this, list.toList())
        val shown = list.filter { !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        counts = tally(shown.map { Triple(it.packageName, it.notification.category, it.notification.number) })
        notes =
            shown
                .sortedByDescending { it.postTime }
                .groupBy { it.packageName }
                .mapValues { (_, l) ->
                    l.take(6).map { sbn ->
                        val x = sbn.notification.extras
                        Note(
                            key = sbn.key,
                            title = x?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                            text =
                                (x?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                                        ?: x?.getCharSequence(Notification.EXTRA_TEXT))
                                    ?.toString()
                                    .orEmpty(),
                            time = sbn.postTime,
                            open = sbn.notification.contentIntent,
                            clearable = sbn.isClearable,
                            missed = sbn.notification.category == Notification.CATEGORY_MISSED_CALL,
                            count = worth(sbn.notification.category, sbn.notification.number),
                        )
                    }
                }
    }

    /** One notification as shown in an app's hold menu. */
    data class Note(
        val key: String,
        val title: String,
        val text: String,
        val time: Long,
        val open: PendingIntent?,
        val clearable: Boolean,
        /** It tells of missed calls. */
        val missed: Boolean = false,
        /** How many it adds to the count on its icon. */
        val count: Int = 1,
    )

    companion object {
        private var instance: Dots? = null

        /** How many notifications each app (by package) has now. */
        var counts by mutableStateOf<Map<String, Int>>(emptyMap())
            internal set

        /** Android itself, which tells of missed calls on phones whose calling app leaves that to it. */
        const val TELECOM = "com.android.server.telecom"

        /** Notifications by app, from each one's app, kind and own number: one for "3 missed calls" counts as 3. */
        fun tally(shown: List<Triple<String, String?, Int>>): Map<String, Int> =
            shown.groupBy { it.first }.mapValues { (_, l) -> l.sumOf { worth(it.second, it.third) } }

        /** How many a notification of kind [category] with its own [number] counts as. */
        private fun worth(category: String?, number: Int): Int =
            if (category == Notification.CATEGORY_MISSED_CALL) number.coerceIn(1, 99) else 1

        /** What app [pkg]'s circle says: its notifications, and for the calling app Android's own missed calls too. */
        fun countOf(pkg: String?): Int {
            if (pkg == null || pkg in Phone.noDots) return 0
            return (counts[pkg] ?: 0) + (if (pkg == dialer) counts[TELECOM] ?: 0 else 0)
        }

        /** The notifications app [pkg]'s circle counts. */
        fun of(pkg: String): List<Note> =
            if (pkg in Phone.noDots) emptyList()
            else notes[pkg].orEmpty() + (if (pkg == dialer) notes[TELECOM].orEmpty() else emptyList())

        /** The apps whose notifications are behind a button that opens [pkgs]. */
        fun behind(pkgs: List<String>): List<String> = if (dialer in pkgs) pkgs + TELECOM else pkgs

        /** The phone's calling app. */
        internal var dialer by mutableStateOf<String?>(null)

        fun look(context: Context) {
            dialer =
                runCatching {
                    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                }
                    .getOrNull()
        }

        /** Each app's newest notifications. */
        var notes by mutableStateOf<Map<String, List<Note>>>(emptyMap())
            internal set

        var connected by mutableStateOf(false)
            private set

        fun allowed(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        /**
         * Looks at the notifications again. After an update Android can leave a listener it allows unconnected, and the
         * phone then seems to have none: it is asked to connect it.
         */
        fun wake(context: Context) {
            val here = instance
            if (here != null) here.refresh()
            else if (allowed(context))
                runCatching { requestRebind(ComponentName(context, Dots::class.java)) }
                    .onFailure { Report.note("notifications: " + it.message) }
        }

        /** Opens what the notification points to (the chat, the email). */
        fun open(context: Context, note: Note) {
            val pi = note.open ?: return
            runCatching { send(context, pi) }.onFailure { Report.note("notification open: " + it.message) }
        }

        /**
         * Opens the page another app gave as [pi]. From Android 14 it opens only when the app that asks says it may;
         * without that nothing happens, and nothing says so.
         */
        fun send(context: Context, pi: PendingIntent) {
            if (Build.VERSION.SDK_INT >= 34) {
                val o =
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                pi.send(context, 0, null, null, null, null, o.toBundle())
            } else pi.send()
        }

        /** Clears the notification from the phone. */
        fun clear(note: Note) = clear(note.key)

        fun clear(key: String) {
            runCatching { instance?.cancelNotification(key) }
        }

        /** Clears all there are from the apps [pkgs], the ones too many to be listed as well. */
        fun clearAll(pkgs: Collection<String>) {
            val here = instance ?: return
            runCatching {
                for (n in here.activeNotifications) if (n.packageName in pkgs && n.isClearable) clear(n.key)
            }
        }

        /** Opens the phone's page where KuePhone's notification access is switched on. */
        fun ask(context: Context) {
            val own = ComponentName(context, Dots::class.java)
            val detail =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, own.flattenToString())
                } else null
            val general = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            for (i in listOfNotNull(detail, general)) {
                if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
            }
        }
    }
}

/**
 * What is playing (KueSounds, Spotify, YouTube...), for the Now playing panel: title, artist, picture and play, pause
 * and skip. Read through Android's media sessions, which it shares with apps that have notification access.
 */
object Media {
    var controller by mutableStateOf<MediaController?>(null)
        private set

    var title by mutableStateOf("")
        private set

    var artist by mutableStateOf("")
        private set

    var art by mutableStateOf<Bitmap?>(null)
        private set

    var playing by mutableStateOf(false)
        private set

    /** What the playing app's controls allow (its own list of actions). */
    private var actions by mutableStateOf(0L)
    /** It has tracks to move between. */
    val skips: Boolean
        get() = actions and (PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L

    private val seeks: Boolean
        get() =
            actions and
                (PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND) != 0L

    val canBack: Boolean
        get() = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L || seeks

    val canOn: Boolean
        get() = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L || seeks

    private var started = false
    private val main = Handler(Looper.getMainLooper())

    private val watch =
        object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) = read()

            override fun onPlaybackStateChanged(state: PlaybackState?) = read()

            override fun onSessionDestroyed() {
                pick(null)
            }
        }

    /** Starts listening for what plays. Needs notification access. */
    fun start(context: Context) {
        if (started) return
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return
        val me = ComponentName(context, Dots::class.java)
        runCatching {
            msm.addOnActiveSessionsChangedListener({ list -> pick(list) }, me, main)
            pick(msm.getActiveSessions(me))
            started = true
        }
            .onFailure { Report.note("media sessions: " + it.message) }
    }

    /** The session to show: the one playing, otherwise the newest. */
    private fun pick(list: List<MediaController>?) {
        val chosen = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (chosen?.sessionToken == controller?.sessionToken && chosen != null) return
        controller?.unregisterCallback(watch)
        controller = chosen
        chosen?.registerCallback(watch, main)
        read()
    }

    private fun read() {
        val c = controller
        val m = c?.metadata
        title = m?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        artist =
            (m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
                .orEmpty()
        art = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
        actions = c?.playbackState?.actions ?: 0L
    }

    fun playPause() {
        val t = controller?.transportControls ?: return
        if (playing) t.pause() else t.play()
    }

    fun next() {
        move(PlaybackState.ACTION_SKIP_TO_NEXT, 10_000L)
    }

    fun previous() {
        move(PlaybackState.ACTION_SKIP_TO_PREVIOUS, -10_000L)
    }

    /** A track on or back when the app allows it; otherwise [byMs] through what is playing. */
    private fun move(skip: Long, byMs: Long) {
        val c = controller ?: return
        val t = c.transportControls
        val s = c.playbackState
        when {
            actions and skip != 0L ->
                if (skip == PlaybackState.ACTION_SKIP_TO_NEXT) t.skipToNext() else t.skipToPrevious()
            actions and PlaybackState.ACTION_SEEK_TO != 0L && s != null -> {
                // Where it is now: its last position plus the time since, at its speed.
                val now =
                    s.position +
                        if (s.state == PlaybackState.STATE_PLAYING)
                            ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
                        else 0L
                val end = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: Long.MAX_VALUE
                t.seekTo((now + byMs).coerceIn(0L, end))
            }
            byMs > 0 && actions and PlaybackState.ACTION_FAST_FORWARD != 0L -> t.fastForward()
            byMs < 0 && actions and PlaybackState.ACTION_REWIND != 0L -> t.rewind()
        }
    }

    /** Opens the app that is playing: its player when it gives it, or else the app as it was left. */
    fun openApp(context: Context) {
        val c = controller ?: return
        val pi = c.sessionActivity
        val opened =
            pi != null &&
                runCatching { Dots.send(context, pi) }.onFailure { Report.note("media open: " + it.message) }.isSuccess
        if (opened) return
        runCatching {
            context.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
            .onFailure { Report.note("media open: " + it.message) }
    }
}
