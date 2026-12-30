// v2026.12.31
package art.kquinn.kuediary

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** What a notice is about. */
enum class Kind {
    ENTRY,
    TASK,
    OVERDUE,
    READY,
    LEAVE,
    OPENED,
    MORNING,
    EVENING,
}

/** One notice to come: when, what about, and the entry it is for (none for the day's own). */
data class Notice(val at: Long, val kind: Kind, val event: Event? = null, val start: Long = 0L, val minutes: Int = 0) {
    val key: String
        get() = kind.name + "|" + (event?.uid ?: "") + "|" + start + "|" + minutes
}

/**
 * The diary's notices: each reminder, time to get ready, time to go, tasks and late ones, and the day ahead. One alarm
 * is kept with Android, for the soonest (as KueHealth does), so nothing runs in between.
 */
object Notices {
    /** What is asked for, apart from the entries themselves. */
    data class Wants(
        val entries: Boolean = true,
        val tasks: Boolean = true,
        val late: Boolean = true,
        /** The hour, or -1. */
        val morning: Int = -1,
        val evening: Int = -1,
        /** Minutes sooner to say it is time to go ([Away]). */
        val sooner: Int = 0,
        /** Diaries that say nothing. */
        val quiet: Set<String> = emptySet(),
    )

    private const val DAY = 86_400_000L

    /** Every notice after [from] and up to [to], in order. Pure, tested on a computer. */
    fun plan(
        events: Collection<Event>,
        from: Long,
        to: Long,
        wants: Wants,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Notice> {
        val out = ArrayList<Notice>()
        fun add(n: Notice) {
            if (n.at > from && n.at <= to) out += n
        }
        for (e in events) {
            if (e.deleted || e.someday || e.answer == "no" || e.book in wants.quiet) continue
            if (if (e.task) !wants.tasks else !wants.entries) continue
            val before = ((e.reminders.maxOrNull() ?: 0) + e.travel + e.ready + wants.sooner) * 60_000L
            for (o in Events.between(listOf(e), from - DAY, to + before + 2 * DAY, zone)) {
                if (o.start in e.done) continue
                for (m in e.reminders) add(
                    Notice(Events.remindAt(o, m, zone), if (e.task) Kind.TASK else Kind.ENTRY, e, o.start, m)
                )
                if (e.sealed && e.notes.isNotBlank())
                    add(Notice(Events.remindAt(o, 0, zone), Kind.OPENED, e, o.start))
                if (e.allDay || e.task) continue
                val go = o.start - (e.travel + wants.sooner) * 60_000L
                if (e.travel > 0) add(Notice(go, Kind.LEAVE, e, o.start, e.travel))
                if (e.ready > 0) add(Notice(go - e.ready * 60_000L, Kind.READY, e, o.start, e.ready))
            }
        }
        // Once a day: what is late, the day ahead, and tomorrow.
        var day = Events.dayOf(Occurrence(Event("", "", from, from), from, from), zone).minusDays(1)
        while (day.atStartOfDay(zone).toInstant().toEpochMilli() <= to) {
            fun at(t: LocalTime) = day.atTime(t).atZone(zone).toInstant().toEpochMilli()
            if (wants.morning in 0..23) add(Notice(at(LocalTime.of(wants.morning, 0)), Kind.MORNING))
            if (wants.evening in 0..23) add(Notice(at(LocalTime.of(wants.evening, 0)), Kind.EVENING))
            val nine = at(Events.MORNING)
            if (wants.tasks && wants.late && nine > from && nine <= to) {
                // Said the morning after it was due, and once a week after that.
                val yesterday = Events.overdue(events.filter { it.book !in wants.quiet }, day, zone)
                for (o in yesterday) {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(Events.dayOf(o, zone), day)
                    if (days == 1L || days % 7 == 0L && days <= 28)
                        add(Notice(nine, Kind.OVERDUE, o.event, o.start, days.toInt()))
                }
            }
            day = day.plusDays(1)
        }
        return out.distinctBy { it.key + it.at }.sortedWith(compareBy({ it.at }, { it.kind.ordinal }))
    }

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("kue-notices", Context.MODE_PRIVATE)

    private fun wants() =
        Wants(
            Ways.noticeEntries,
            Ways.noticeTasks,
            Ways.noticeOverdue,
            Ways.morning,
            Ways.evening,
            Away.sooner,
            Shelf.volumes.filter { !it.notices }.map { it.id }.toSet(),
        )

    /** Whether Android shows KueDiary's notices. */
    fun allowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    /** Whether Android lets KueDiary wake at the exact minute. A calendar may; on some phones it has to be chosen. */
    fun exact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    fun openExactSetting(context: Context) {
        if (Build.VERSION.SDK_INT >= 31)
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
    }

    /** Those put off: "when|key". */
    private fun later(): Set<String> = prefs().getStringSet("later", emptySet()).orEmpty()

    /** The notices put off that come up after [from] and by [to], as they were. */
    private fun putOff(from: Long, to: Long): List<Notice> =
        later().mapNotNull { l ->
            val p = l.split('|')
            val at = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            if (p.size < 5 || at <= from || at > to) return@mapNotNull null
            val e = Diary.events[p[2]]?.takeIf { !it.deleted } ?: return@mapNotNull null
            Notice(at, Kind.valueOf(p[1]), e, p[3].toLongOrNull() ?: 0L, p[4].toIntOrNull() ?: 0)
        }

    private fun alarm() =
        PendingIntent.getBroadcast(
            app,
            1,
            Intent(app, NoticeReceiver::class.java).setAction("due"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Sets Android's alarm for the soonest notice, or clears it when there is none. */
    fun schedule(now: Long = System.currentTimeMillis()) {
        if (!::app.isInitialized) return
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val to = now + 45 * DAY
        // A phone's battery saver can hold an alarm back; whatever is missed then is shown with the next one.
        val next = (plan(Diary.live, now, to, wants()) + putOff(now, to)).minOfOrNull { it.at }
        val pi = alarm()
        if (next == null) {
            am.cancel(pi)
            return
        }
        runCatching {
            if (exact(app)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        }
            .onFailure { Report.note("couldn't set the next notice: " + it.message) }
    }

    /** Shows everything due since the last look, three hours at most, then sets the next. */
    fun show(now: Long = System.currentTimeMillis()) {
        val from = maxOf(prefs().getLong("shownTo", now - 60_000), now - 3 * 3_600_000L)
        val due = (plan(Diary.live, from, now, wants()) + putOff(from, now)).sortedBy { it.at }
        prefs()
            .edit()
            .putLong("shownTo", now)
            .putStringSet("later", later().filter { (it.substringBefore('|').toLongOrNull() ?: 0L) > now }.toSet())
            .apply()
        for (n in due) runCatching { notice(n) }.onFailure { Report.note("notice couldn't show: " + it.message) }
        schedule(now)
    }

    /** Up to now has been seen: nothing older comes up when the diary changes or is first put on. */
    fun started() {
        if (!prefs().contains("shownTo")) prefs().edit().putLong("shownTo", System.currentTimeMillis()).apply()
        schedule()
    }

    fun putOff(key: String, minutes: Int, now: Long = System.currentTimeMillis()) {
        prefs().edit().putStringSet("later", later() + ((now + minutes * 60_000L).toString() + "|" + key)).apply()
        schedule(now)
    }

    private fun act(what: String, key: String) =
        PendingIntent.getBroadcast(
            app,
            (what + key).hashCode(),
            Intent(app, NoticeReceiver::class.java)
                .setAction(what)
                .putExtra("key", key)
                .putExtra("told", System.currentTimeMillis()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun page(where: String) =
        PendingIntent.getActivity(
            app,
            where.hashCode(),
            Intent(app, MainActivity::class.java)
                .putExtra(KuePanelProvider.OPEN, where)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun web(address: String) =
        PendingIntent.getActivity(
            app,
            address.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private const val ENTRIES = "entries"
    private const val TASKS = "tasks"
    private const val AHEAD = "ahead"

    private fun channels(manager: NotificationManager) {
        for ((id, name, importance) in
            listOf(
                Triple(ENTRIES, "Entries", NotificationManager.IMPORTANCE_HIGH),
                Triple(TASKS, "Tasks", NotificationManager.IMPORTANCE_HIGH),
                Triple(AHEAD, "The day ahead", NotificationManager.IMPORTANCE_DEFAULT),
            )) manager.createNotificationChannel(NotificationChannel(id, name, importance))
    }

    /** What to say of [n]: its heading and its words. Pure, tested. */
    fun words(n: Notice, events: Collection<Event>, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
        val e = n.event
        val on = java.time.Instant.ofEpochMilli(n.at).atZone(zone).toLocalDate()
        if (e == null) {
            val day = if (n.kind == Kind.EVENING) on.plusDays(1) else on
            val list = Events.on(events, day, zone).filter { it.event.answer != "no" && !it.done }
            val head = if (n.kind == Kind.EVENING) "Tomorrow" else "Today"
            if (list.isEmpty()) return head to "Nothing on. The day is yours."
            val bring = list.flatMap { it.event.bring }.distinct()
            val text =
                list.joinToString("\n") { o ->
                    (if (o.event.allDay) "" else Say.time(o.start) + "  ") + o.event.title
                } + if (bring.isNotEmpty()) "\nTake: " + bring.joinToString(", ") else ""
            return head + ": " + list.size + (if (list.size == 1) " thing on" else " things on") to text
        }
        val o = Occurrence(e, n.start, n.start + e.length)
        val day = Events.dayOf(o, zone)
        val near =
            when (day) {
                on -> ""
                on.plusDays(1) -> "Tomorrow"
                else -> Say.day(day)
            }
        val whole =
            if (e.allDay) near.ifEmpty { "Today" }
            else (if (near.isEmpty()) "" else "$near, ") + Say.time(n.start) + if (e.length > 0) " to " + Say.time(o.end) else ""
        val take = if (e.bring.isEmpty()) "" else "Take: " + e.bring.joinToString(", ")
        val where = e.place.lines().first()
        return when (n.kind) {
            Kind.READY -> "Get ready: " + e.title to listOf("Leave at " + Say.time(n.at + n.minutes * 60_000L), take)
            Kind.LEAVE -> "Time to go: " + e.title to listOf("It's at " + Say.time(n.start), where, take)
            Kind.OPENED -> "Opened: " + e.title to listOf("What you sealed is ready to read.")
            Kind.OVERDUE ->
                e.title to listOf("Was due " + (if (n.minutes == 1) "yesterday" else Say.day(day)) + ". Done, or another day?")
            else ->
                e.title + age(e, day) to
                    listOf(whole, where, take, wetAt(e, n.start)).filterIndexed { i, _ -> i < 4 }
        }.let { (head, parts) -> head to parts.filter { it.isNotEmpty() }.joinToString(" · ") }
    }

    /** "Mum's birthday" is ": 88 today" when the year it began is known. */
    private fun age(e: Event, day: LocalDate): String {
        val n = day.year - e.since
        return if (e.since > 0 && n > 0) " ($n)" else ""
    }

    /** Rain when it starts, for somewhere to go. */
    private fun wetAt(e: Event, start: Long): String =
        if (e.allDay || e.task || e.place.isEmpty()) "" else Sky.wet(Say.local(start)).orEmpty()

    private fun notice(n: Notice) {
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        channels(manager)
        val e = n.event
        val channel = if (e == null) AHEAD else if (n.kind == Kind.TASK || n.kind == Kind.OVERDUE) TASKS else ENTRIES
        val (head, text) = words(n, Diary.shown)
        val b =
            NotificationCompat.Builder(app, channel)
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(app)
                .setContentTitle(head)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(page(if (e == null) "day:" + LocalDate.now() else "edit:" + e.uid))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // A locked phone that hides private notices shows only this.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    NotificationCompat.Builder(app, channel)
                        .setSmallIcon(R.drawable.kue_status)
                        .setContentTitle("KueDiary")
                        .setContentText("Something in your diary")
                        .build()
                )
        if (e != null)
            when (n.kind) {
                Kind.TASK,
                Kind.OVERDUE -> {
                    b.addAction(0, "Done", act("done", n.key))
                    b.addAction(0, "In an hour", act("later60", n.key))
                    b.addAction(0, "Tomorrow", act("tomorrow", n.key))
                }
                Kind.LEAVE -> {
                    b.addAction(0, "On my way", act("went", n.key))
                    if (e.place.isNotBlank()) b.addAction(0, "Directions", web(Reach.map(e.place)))
                    b.addAction(0, "In 5 minutes", act("later5", n.key))
                }
                Kind.READY -> b.addAction(0, "In 5 minutes", act("later5", n.key))
                Kind.ENTRY -> {
                    val call = Links.of(e)
                    if (call != null) b.addAction(0, if (call.first.isEmpty()) "Open link" else "Join", web(call.second))
                    else if (e.place.isNotBlank()) b.addAction(0, "Directions", web(Reach.map(e.place)))
                    b.addAction(0, "In 10 minutes", act("later10", n.key))
                }
                else -> {}
            }
        manager.notify(n.key.hashCode(), b.build())
    }

    /** A button on a notice was pressed. */
    fun answered(what: String, key: String, told: Long) {
        val p = key.split('|')
        val uid = p.getOrNull(1).orEmpty()
        val start = p.getOrNull(2)?.toLongOrNull() ?: 0L
        when {
            what == "done" -> Diary.tick(uid, start, true)
            what == "tomorrow" -> Diary.moveTask(uid, start, LocalDate.now().plusDays(1))
            what == "went" -> Away.went(((System.currentTimeMillis() - told) / 60_000L).toInt())
            what.startsWith("later") -> putOff(key, what.removePrefix("later").toIntOrNull() ?: 10)
        }
        app.getSystemService(NotificationManager::class.java)?.cancel(key.hashCode())
    }
}

/** A notice is due, one was answered, or the phone has restarted or changed its clock. */
class NoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        Report.init(app)
        Diary.init(app)
        val key = intent.getStringExtra("key")
        when (intent.action) {
            "due" -> Notices.show()
            Intent.ACTION_TIMEZONE_CHANGED -> {
                Ways.useZone()
                Notices.schedule()
            }
            else ->
                if (key != null)
                    Notices.answered(intent.action.orEmpty(), key, intent.getLongExtra("told", System.currentTimeMillis()))
                else Notices.show()
        }
        Widgets.refresh(app)
    }
}
