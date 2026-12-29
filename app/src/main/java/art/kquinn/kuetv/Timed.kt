// v2026.12.29
package art.kquinn.kuetv

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Request

/**
 * One programme set to be recorded when it comes on: the channel, its address, and when. [whole]: a past programme
 * saved from the provider's catch-up, copied from start to end as fast as the provider sends it.
 */
data class Timed(
    val id: Int,
    val channel: String,
    val title: String,
    val url: String,
    val startMs: Long,
    val stopMs: Long,
    val whole: Boolean = false,
    /** Which device records it: [RecordOn.TV], [RecordOn.PHONE] or [RecordOn.BOTH]; empty for the one it was set on. */
    val where: String = "",
    /** Which episode it is, as [Episodes.key] tells; empty when the guide doesn't say. */
    val ep: String = "",
    /** Set by "every showing", so an episode already recorded is left out; one picked by itself is always recorded. */
    val series: Boolean = false,
    /** What the guide says about it, kept with the recording. */
    val about: String = "",
) {
    fun toJson(): String =
        JsonObject()
            .apply {
                addProperty("id", id)
                addProperty("channel", channel)
                addProperty("title", title)
                addProperty("url", url)
                addProperty("start", startMs)
                addProperty("stop", stopMs)
                if (whole) addProperty("whole", true)
                if (where.isNotEmpty()) addProperty("where", where)
                if (ep.isNotEmpty()) addProperty("ep", ep)
                if (series) addProperty("series", true)
                if (about.isNotEmpty()) addProperty("about", about)
            }
            .toString()

    companion object {
        fun fromJson(text: String): Timed? = runCatching {
            val o = JsonParser.parseString(text).asJsonObject
            Timed(
                o.get("id").asInt,
                o.get("channel").asString,
                o.get("title").asString,
                o.get("url").asString,
                o.get("start").asLong,
                o.get("stop").asLong,
                o.get("whole")?.asBoolean ?: false,
                o.get("where")?.asString.orEmpty(),
                o.get("ep")?.asString.orEmpty(),
                o.get("series")?.asBoolean ?: false,
                o.get("about")?.asString.orEmpty(),
            )
        }
            .getOrNull()

        /**
         * A past programme to save from catch-up, starting now. It is given its length and half an hour more to arrive,
         * in case the provider only sends it as fast as it plays.
         */
        fun whole(channel: String, title: String, url: String, airedMs: Long, lengthMs: Long, now: Long): Timed =
            Timed(
                ((url.hashCode() * 31L + airedMs / 1000).toInt()) and 0x7fffffff,
                channel,
                title,
                url,
                now,
                now + lengthMs + 30 * 60_000L,
                whole = true,
            )

        /**
         * The same programme on the same channel always gets the same number, so setting it twice is setting it once.
         */
        fun make(
            channel: String,
            title: String,
            url: String,
            startMs: Long,
            stopMs: Long,
            where: String = RecordOn.newWhere,
        ): Timed =
            Timed(
                ((url.hashCode() * 31L + startMs / 1000).toInt()) and 0x7fffffff,
                channel,
                title,
                url,
                startMs,
                stopMs,
                where = where,
            )

        /** Whether [a] is this showing, whichever of the channel's versions it was set from. */
        fun sameShowing(a: Timed, channel: String, startMs: Long): Boolean =
            !a.whole &&
                a.channel.trim().equals(channel.trim(), ignoreCase = true) &&
                a.startMs / 60_000 == startMs / 60_000

        /** What is still worth keeping at [now]: anything that hasn't finished. */
        fun stillToCome(all: List<Timed>, now: Long): List<Timed> =
            all.filter { it.stopMs > now }.sortedBy { it.startMs }
    }
}

/** The programmes set to record, kept on this TV or phone, and the alarms that start them. */
object TimedStore {
    var changes by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("timed", Context.MODE_PRIVATE)

    /** The list as last read, with the text it came from: asked for often, and a slow TV took a second to read it. */
    @Volatile private var read: Pair<String, List<Timed>>? = null

    fun all(context: Context): List<Timed> {
        val text = prefs(context).getString("list", "").orEmpty()
        val list =
            read?.takeIf { it.first == text }?.second
                ?: text
                    .split('\n')
                    .filter { it.isNotBlank() }
                    .mapNotNull { Timed.fromJson(it) }
                    .also { read = text to it }
        return Timed.stillToCome(list, System.currentTimeMillis())
    }

    private fun save(context: Context, list: List<Timed>) {
        prefs(context)
            .edit()
            .putString("list", list.joinToString("\n") { it.toJson() })
            .putLong("at", System.currentTimeMillis())
            .apply()
        changes++
    }

    /** When the list was last changed on this device, for the cloud recorder. */
    fun changedAt(context: Context): Long = prefs(context).getLong("at", 0)

    fun add(context: Context, timed: Timed) {
        save(context, all(context).filter { it.id != timed.id } + timed)
        if (RecordOn.forHere(context, timed.where)) arm(context, timed)
    }

    /**
     * The plans set on the other device, kept in step. This device's catch-up saves stay its own. Alarms are set for
     * the ones this device records, and taken off the rest.
     */
    fun replaceAll(context: Context, theirs: List<Timed>) {
        val mine = all(context)
        val kept = mine.filter { it.whole } + theirs.filter { !it.whole && mine.none { m -> m.whole && m.id == it.id } }
        save(context, kept)
        val alarms = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (t in mine) if (kept.none { it.id == t.id } || !RecordOn.forHere(context, t.where))
            runCatching { alarms.cancel(alarm(context, t.id)) }
        for (t in kept) if (RecordOn.forHere(context, t.where) && t.id !in TimedService.running) arm(context, t)
    }

    fun remove(context: Context, timed: Timed) {
        save(context, all(context).filter { it.id != timed.id })
        runCatching {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(alarm(context, timed.id))
        }
    }

    /** Called when the recording has been made, or its time has gone. */
    fun finished(context: Context, id: Int) = save(context, all(context).filter { it.id != id })

    private fun alarm(context: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context.applicationContext,
            id,
            Intent(context.applicationContext, TimedReceiver::class.java)
                .setAction(TimedReceiver.START)
                .putExtra("id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Sets the alarm that starts [timed] a few seconds before it comes on. One already on is started now. */
    private fun arm(context: Context, timed: Timed) {
        val app = context.applicationContext
        val at = timed.startMs - 20_000
        if (at <= System.currentTimeMillis()) {
            TimedService.start(app, timed.id)
            return
        }
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exact = Build.VERSION.SDK_INT < 31 || runCatching { alarms.canScheduleExactAlarms() }.getOrDefault(false)
        val set =
            exact &&
                runCatching {
                    alarms.setAlarmClock(
                        AlarmManager.AlarmClockInfo(at, alarm(app, timed.id)),
                        alarm(app, timed.id),
                    )
                }
                    .isSuccess
        // Without leave to be exact, Android may start it some minutes late; better late than not at all.
        if (!set) runCatching { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(app, timed.id)) }
    }

    /** Sets every alarm again. Android forgets them when the device restarts or the app is updated. */
    fun arm(context: Context) {
        for (timed in all(context)) if (timed.id !in TimedService.running && RecordOn.forHere(context, timed.where))
            arm(context, timed)
    }
}

/**
 * Which device records what is set to record. The plans are kept in step between the paired TV and phone; each records
 * only the ones meant for it. The choice is this device's own.
 */
object RecordOn {
    const val TV = "tv"
    const val PHONE = "phone"
    const val BOTH = "both"
    /** The choice "this device": the TV on a TV, the phone on a phone. */
    const val HERE = "here"
    /** The cloud recorder: neither device records; [CloudRecorder] does. */
    const val CLOUD = "cloud"
    /** The four chips in Settings › Recording: Cloud first, then TV, Phone, Both. */
    val choices = listOf(CLOUD, TV, PHONE, BOTH)

    /** Where a plan made now on this device records; set when the app opens and when changed. */
    @Volatile var newWhere: String = TV

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("choices", Context.MODE_PRIVATE)

    fun kind(context: Context): String = if (isTv(context)) TV else PHONE

    /** The cloud recorder when one is set, else the TV. */
    fun choice(context: Context): String =
        prefs(context).getString("recordOn", null) ?: if (CloudRecorder.isSet(context)) CLOUD else TV

    fun load(context: Context) {
        // Once, as soon as a cloud recorder is set: this device records there from now on.
        val p = prefs(context)
        if (!p.getBoolean("cloudDefault", false) && CloudRecorder.isSet(context))
            p.edit().putString("recordOn", CLOUD).putBoolean("cloudDefault", true).apply()
        newWhere = resolve(choice(context), kind(context))
    }

    fun set(context: Context, value: String) {
        prefs(context).edit().putString("recordOn", value).apply()
        load(context)
        Choices.touch()
    }

    internal fun resolve(choice: String, kind: String): String =
        when (choice) {
            HERE -> kind
            PHONE -> PHONE
            BOTH -> BOTH
            CLOUD -> CLOUD
            else -> TV
        }

    /**
     * Whether this device records a plan meant for [where]. One set before devices were named (none given) goes where
     * the setting says, the TV unless changed, as a new one would.
     */
    fun forHere(context: Context, where: String): Boolean =
        meantFor(where.ifEmpty { resolve(choice(context), kind(context)) }, kind(context))

    internal fun meantFor(where: String, kind: String): Boolean = where.isEmpty() || where == BOTH || where == kind

    /** Where a plan records, in words: "on the TV", "on the phone", "on the TV and the phone". */
    fun words(where: String): String =
        when (where) {
            PHONE -> "on the phone"
            BOTH -> "on the TV and the phone"
            TV -> "on the TV"
            CLOUD -> "in the cloud"
            else -> "here"
        }

    /** A chip's word. */
    fun shortWords(choice: String, kind: String): String =
        when (resolve(choice, kind)) {
            PHONE -> "Phone"
            BOTH -> "Both"
            CLOUD -> "Cloud"
            else -> "TV"
        }
}

/** Woken by the alarm for a programme, and after a restart or an update to set the alarms again. */
class TimedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Written to the report even with KueTV's screens closed.
        if (Report.file == null) Report.keepIn(File(context.filesDir, "report.txt"))
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Report.note(
                "Home",
                "the TV started up (Android's start-up message); Home button watcher " +
                    (if (HomeGuard.running != null) "running" else "not running yet"),
            )
            if (isTv(context)) {
                HomeGuard.startedUp(context)
                // Kept running until KueTV has its place as the TV's home screen, where that is to be put right.
                val done = goAsync()
                Thread {
                    runCatching { TvHome.lookNow(context.applicationContext, "the TV started up", 40_000) }
                    done.finish()
                }
                    .start()
            }
        }
        // The phone goes on lending the TV its connection after a restart or an update.
        if (intent.action != START && !isTv(context)) PhoneLink.resume(context)
        if (intent.action == START) {
            // Only what is meant for this device is recorded here: an alarm set before the plans named their device
            // could otherwise start one meant for the TV on the phone.
            val id = intent.getIntExtra("id", 0)
            val plan = TimedStore.all(context).firstOrNull { it.id == id }
            if (plan == null || RecordOn.forHere(context, plan.where))
                TimedService.start(context.applicationContext, id)
            else
                Report.note(
                    "Recordings",
                    "not recording " + plan.title + " here: it is meant " + RecordOn.words(plan.where),
                )
        } else {
            TimedStore.arm(context)
            Reminders.arm(context)
            if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Reopen.afterUpdate(context.applicationContext)
        }
    }

    companion object {
        const val START = "art.kquinn.kuetv.TIMED_START"
    }
}

/**
 * Records a programme that was set to record, with KueTV's screens closed. It takes the channel straight from the
 * provider into a file, on a connection of its own, from a few seconds before the programme until a minute after,
 * joining again if the stream drops. The file then goes the way of every recording: into Recordings, and from there to
 * Google Drive.
 */
class TimedService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { Notices.hold(this, 42, "Recording a programme") }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra("id", 0) ?: 0
        val timed = TimedStore.all(this).firstOrNull { it.id == id }
        if (timed == null || !running.add(id)) {
            if (running.isEmpty()) stopSelf()
            return START_NOT_STICKY
        }
        Thread(
                {
                    val lock = runCatching {
                        (getSystemService(Context.POWER_SERVICE) as PowerManager)
                            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kuetv:timed")
                            .apply {
                                acquire(timed.stopMs - System.currentTimeMillis() + 5 * 60_000)
                            }
                    }
                        .getOrNull()
                    try {
                        // Saved programmes and downloads go one at a time, so they don't take every screen the provider
                        // allows.
                        if (timed.whole) {
                            synchronized(ONE_AT_A_TIME) {
                                wholeNow = timed.id
                                try {
                                    record(timed)
                                } finally {
                                    wholeNow = 0
                                }
                            }
                        } else {
                            record(timed)
                        }
                    } finally {
                        runCatching { lock?.release() }
                        running.remove(id)
                        TimedStore.finished(applicationContext, id)
                        Recordings.changed()
                        Recordings.wake(applicationContext)
                        if (running.isEmpty()) stopSelf()
                    }
                },
                "kuetv-timed-$id",
            )
            .start()
        return START_NOT_STICKY
    }

    private fun record(timed: Timed) {
        val file = Recordings.newFile(this, timed.channel + " " + timed.title)
        val end = timed.stopMs + 60_000
        val http = Provider.http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()
        Recordings.timedNow += file
        Report.note("Timed recording", "started: " + timed.channel + " · " + timed.title)
        // Said on screen too, so a recording set earlier (or every showing of a series) doesn't go unnoticed.
        val app = applicationContext
        Handler(Looper.getMainLooper()).post {
            if (Screen.visible)
                kueToast(
                    app,
                    "● Recording now: " +
                        timed.channel +
                        (if (timed.title.isNotBlank()) " · " + timed.title else "") +
                        ". It uses one of your provider's screens.",
                )
        }
        var failures = 0
        var lastFailure = ""
        var written = 0L
        var checkedAt = 0L
        try {
            BufferedOutputStream(FileOutputStream(file), 64 * 1024).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (System.currentTimeMillis() < end && failures < 40 && timed.id !in stopping) {
                    try {
                        http
                            .newCall(Request.Builder().url(timed.url).header("User-Agent", Provider.USER_AGENT).build())
                            .execute()
                            .use { response ->
                                if (!response.isSuccessful) throw IOException("The provider answered " + response.code)
                                val input = response.body.byteStream()
                                while (System.currentTimeMillis() < end) {
                                    // Stopped from the warning before watching a channel: what was recorded is kept.
                                    if (timed.id in stopping) return
                                    val count = input.read(buffer)
                                    // A saved catch-up programme is finished when the provider's copy of it ends.
                                    if (count < 0 && timed.whole && written > 0) return
                                    if (count < 0) break
                                    out.write(buffer, 0, count)
                                    written += count
                                    failures = 0
                                    if (written - checkedAt >= 16L * 1024 * 1024) {
                                        checkedAt = written
                                        // Stop cleanly rather than fill the storage.
                                        if ((file.parentFile?.usableSpace ?: Long.MAX_VALUE) < 200L * 1024 * 1024)
                                            return
                                    }
                                }
                            }
                    } catch (e: IOException) {
                        failures++
                        lastFailure = e.message.orEmpty()
                    }
                    // The stream ended or dropped before the programme did: join again after a short wait.
                    if (System.currentTimeMillis() < end) runCatching { Thread.sleep(3_000) }
                }
            }
        } catch (e: IOException) {
            // The file couldn't be written. What was written is kept.
        } finally {
            Recordings.timedNow -= file
            val stopped = stopping.remove(timed.id)
            Report.note(
                "Timed recording",
                (if (stopped) "stopped early: " else "ended: ") +
                    timed.title +
                    ", " +
                    file.length() / (1024 * 1024) +
                    " MB" +
                    if (lastFailure.isEmpty()) "" else ", last problem: $lastFailure",
            )
            if (file.length() == 0L) file.delete()
        }
    }

    companion object {
        private val ONE_AT_A_TIME = Any()

        /** The download or saved programme being fetched now (the others wait their turn); 0 when none. */
        @Volatile var wholeNow: Int = 0

        /** The recordings being made right now, by their number. */
        val running: MutableSet<Int> = ConcurrentHashMap.newKeySet()

        /** Recordings asked to stop early, by their number. */
        private val stopping: MutableSet<Int> = ConcurrentHashMap.newKeySet()

        /** The programmes being recorded right now. */
        fun now(context: Context): List<Timed> = TimedStore.all(context).filter { it.id in running }

        /** Stops a recording being made; what it has recorded so far is kept and goes to Recordings. */
        fun stop(id: Int) {
            if (id in running) stopping += id
        }

        fun start(context: Context, id: Int) {
            runCatching { context.startForegroundService(Intent(context, TimedService::class.java).putExtra("id", id)) }
        }
    }
}

/**
 * Downloads: a film or episode from the provider's own copy, saved whole into Recordings to watch with no internet.
 * Made by [TimedService] one at a time, with the app closed if need be.
 */
object Downloads {
    /** Room kept free on the device: a download isn't started with less than this. */
    private const val ROOM_BYTES = 2L * 1024 * 1024 * 1024

    /** Says why it can't be downloaded, or null when it has been set going. */
    fun start(context: Context, name: String, url: String): String? {
        val address = url.substringBefore('?')
        return when {
            url.isBlank() -> "This one has no copy from your provider to download."
            address.endsWith(".m3u8", ignoreCase = true) || address.endsWith(".mpd", ignoreCase = true) ->
                "This one comes in pieces as it plays, so it can't be downloaded."
            Recordings.folder(context).usableSpace < ROOM_BYTES ->
                "Not enough storage here: " +
                    Recordings.folder(context).usableSpace / (1024 * 1024) +
                    " MB free, and a download needs at least 2 GB."
            else -> {
                TimedStore.add(context, Timed.whole(name, "", url, 0L, 8 * 3_600_000L, System.currentTimeMillis()))
                null
            }
        }
    }
}

/**
 * Taking off what is set to record, and stopping what is being recorded. Taking off "every showing" takes off the
 * showings already set too.
 */
object RecordPlans {
    fun find(context: Context, channel: String, startMs: Long): Timed? =
        TimedStore.all(context).firstOrNull { Timed.sameShowing(it, channel, startMs) }

    /**
     * Takes [plan] off; one of a series set to every showing isn't put back. What is recording now is stopped, and kept
     * if [keep].
     */
    fun takeOff(context: Context, plan: Timed, keep: Boolean = true) {
        if (SeriesLinks.has(context, plan.channel, plan.title) || plan.series) SeriesLinks.skip(context, plan)
        val mine =
            TimedStore.all(context).filter { it.id == plan.id || Timed.sameShowing(it, plan.channel, plan.startMs) }
        for (t in mine) if (t.id in TimedService.running) TimedService.stop(t.id) else TimedStore.remove(context, t)
        // The server is told at once about one it may be recording this minute.
        if (plan.startMs - 60_000 <= System.currentTimeMillis())
            for (id in (mine + plan).map { it.id }.distinct()) cancel(context, id, keep)
    }

    /** No more showings of [title] on [channel]: the ones already set come off too. */
    fun stopEvery(context: Context, channel: String, title: String) {
        SeriesLinks.remove(context, channel, title)
        for (t in ofSeries(TimedStore.all(context), channel, title)) TimedStore.remove(context, t)
    }

    internal fun ofSeries(all: List<Timed>, channel: String, title: String): List<Timed> = all.filter {
        !it.whole &&
            it.id !in TimedService.running &&
            it.channel.trim().equals(channel.trim(), true) &&
            it.title.trim().equals(title.trim(), true)
    }

    /** Set by "every showing" of something no longer set that way. */
    internal fun orphans(
        all: List<Timed>,
        links: List<SeriesLinks.Link>,
        wishes: List<String> = emptyList(),
    ): List<Timed> = all.filter { t ->
        t.series &&
            !t.whole &&
            wishes.none { Wishes.fits(t.title, it) } &&
            links.none {
                it.channelName.trim().equals(t.channel.trim(), true) && it.title.trim().equals(t.title.trim(), true)
            }
    }

    fun set(context: Context, plan: Timed) {
        SeriesLinks.unskip(context, plan)
        TimedStore.add(context, plan)
        val app = context.applicationContext
        if (plan.where == RecordOn.CLOUD && plan.startMs - 60_000 <= System.currentTimeMillis())
            Thread { CloudRecorder.again(app, plan.id) }.start()
    }

    private fun cancel(context: Context, id: Int, keep: Boolean) {
        if (!CloudRecorder.isSet(context)) return
        val app = context.applicationContext
        Thread {
            val answer = CloudRecorder.cancel(app, id, keep)
            CloudRecorder.look(app)
            if (answer != 200)
                Handler(Looper.getMainLooper()).post {
                    kueToast(
                        app,
                        if (answer == 404) "The recorder is updating itself. Try again in an hour."
                        else "The recorder didn't answer. Try again.",
                    )
                }
        }
            .start()
    }
}
