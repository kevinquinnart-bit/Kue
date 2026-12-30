// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * The diary, kept on this phone in one file (diary.json), with a copy as a calendar file each day for the last
 * fortnight (backups/). Every change is put into KueDiary's own calendar on the phone too ([PhoneCalendar]), so
 * KuePhone's card and any calendar app show it. Taken-off events are kept as markers, for sync to come.
 */
object Diary {
    var events by mutableStateOf<Map<String, Event>>(emptyMap())
        private set

    /** A line saying what just happened, shown for a moment. */
    var told by mutableStateOf("")

    /** An invite opened from mail or a file, waiting to be added or not. */
    var invite by mutableStateOf<Ics.Read?>(null)

    /** The month showing and the day picked on the front page. */
    var month by mutableStateOf(YearMonth.now())
    var picked by mutableStateOf(LocalDate.now())

    /** A new entry filled in by another app's "Add to calendar", waiting for the add page. */
    var draft by mutableStateOf<Event?>(null)

    /** Something asked for from KuePhone's panel: "add", "daily", or "day:2026-12-24"; or "edit:uid". */
    var asked by mutableStateOf<String?>(null)

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mirroring: Job? = null

    val live: List<Event>
        get() = events.values.filter { !it.deleted }

    /** What the pages show: the diaries that are on, without what was turned down unless that is asked for. */
    val shown: List<Event>
        get() =
            events.values.filter { !it.deleted && Shelf.shows(it) && (it.answer != "no" || Ways.declined) }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        Shelf.init(app)
        Ways.init(app)
        Away.init(app)
        Sky.init(app)
        Notices.init(app)
        // First, so today's copy has the journal in it.
        Journal.init(app)
        Sittings.init(app)
        events = runCatching { fromJson(file().readText()) }.getOrDefault(emptyMap())
        val tidied = Events.tidy(Events.renamed(events))
        if (tidied != events) {
            events = tidied
            save()
        } else keepDaily()
        Notices.started()
    }

    private fun file() = File(app.filesDir, "diary.json")

    fun newUid(): String = UUID.randomUUID().toString() + "@kuediary"

    /** Puts [e] in (new, or changed), stamped as changed now. */
    fun put(e: Event) {
        events = events + (e.uid to e.copy(updated = System.currentTimeMillis(), deleted = false))
        save()
    }

    /** Takes [uid] off; a repeating one entirely. */
    fun delete(uid: String) {
        val e = events[uid] ?: return
        events = events + (uid to e.copy(deleted = true, updated = System.currentTimeMillis()))
        save()
    }

    /** Puts one that was taken off back. */
    fun putBack(uid: String) = events[uid]?.let { put(it) }

    /** Those taken off in the last 30 days, newest first. */
    fun takenOff(now: Long = System.currentTimeMillis()): List<Event> =
        events.values.filter { it.deleted && now - it.updated < 30L * 86_400_000L }.sortedByDescending { it.updated }

    /** Ticks the time of a task starting [start], or takes the tick off. */
    fun tick(uid: String, start: Long, on: Boolean) {
        val e = events[uid] ?: return
        put(e.copy(done = if (on) e.done + start else e.done - start))
    }

    /** The time of task [uid] that starts at [start] moved to [day]; just that time when it repeats. */
    fun moveTask(uid: String, start: Long, day: LocalDate) {
        val e = events[uid] ?: return
        val at = Events.dayOf(Occurrence(e, start, start + e.length))
        move(uid, start, start + Duration.between(at.atStartOfDay(), day.atStartOfDay()).toMillis())
    }

    /** The time of [uid] that starts at [from] moved to start at [to]; just that time when it repeats. */
    fun move(uid: String, from: Long, to: Long) {
        val e = events[uid] ?: return
        if (from == to) return
        if (!e.repeats) return put(e.copy(start = to, end = to + e.length))
        val one = Events.alone(e, from, e.uid.substringBefore('@') + "-" + from + "@kuediary")
        events = events + (uid to e.copy(skips = e.skips + from, updated = System.currentTimeMillis()))
        put(one.copy(start = to, end = to + e.length))
    }

    /** What was in diary [book] goes to the person's own, when that one is taken away. */
    fun empty(book: String) {
        val now = System.currentTimeMillis()
        events = events.mapValues { (_, e) -> if (e.book == book) e.copy(book = "", updated = now) else e }
        save()
    }

    /** Whether an invite goes straight in, by the choice in Settings, without asking. */
    fun straightIn(read: Ics.Read): Boolean {
        if (read.cancels || read.events.isEmpty()) return false
        // Something already here only brings itself up to date.
        return when (Ways.invites) {
            1 -> read.events.all { e -> e.organizer.isNotBlank() && live.any { it.organizer == e.organizer || e.organizer in it.guests } }
            2 -> true
            else -> false
        }
    }

    /** Takes just the time starting [start] off a repeating event. */
    fun skipOne(uid: String, start: Long) {
        val e = events[uid] ?: return
        events = events + (uid to e.copy(skips = e.skips + start, updated = System.currentTimeMillis()))
        save()
    }

    /**
     * An invite's events into the diary (or out, when it cancels), with the [answer] given to it. Gives back what
     * happened, for saying.
     */
    fun take(read: Ics.Read, answer: String = ""): String {
        var now = events
        val said = ArrayList<String>()
        for (got in read.events) {
            val e = if (answer.isEmpty()) got else got.copy(answer = answer)
            val (next, what) = Events.merge(now, e, cancel = read.cancels || e.deleted)
            now = next
            said += e.title + ": " + what
        }
        events = now
        save()
        return said.joinToString(". ")
    }

    /**
     * Entries from another calendar put in: new ones added, ones brought in before updated. Gives back (added,
     * updated).
     */
    fun bringIn(list: List<Event>): Pair<Int, Int> {
        var now = events
        val added = HashSet<String>()
        val updated = HashSet<String>()
        for (e in list) {
            val (next, what) = Events.merge(now, e)
            now = next
            if (what == "added") added += e.uid else if (what == "updated" && e.uid !in added) updated += e.uid
        }
        now = Events.tidy(now)
        events = now
        save()
        // Counted after the ones kept twice are made one.
        return added.count { now[it]?.deleted == false } to updated.count { now[it]?.deleted == false }
    }

    /** What the diary already has of [e]: null, or a word on it ("in your diary", "an older version"). */
    fun already(e: Event): String? {
        val old = events[e.uid]?.takeIf { !it.deleted } ?: return null
        return if (e.sequence > old.sequence || (e.sequence == old.sequence && e.updated > old.updated))
            "An older version is in your diary"
        else "Already in your diary"
    }

    /** Shows [day] on every page: the month, the journal and Daily. */
    fun show(day: LocalDate) {
        picked = day
        month = YearMonth.from(day)
    }

    /** The whole diary and journal as a calendar file, for a backup any calendar can read. */
    fun backupText(): String = Ics.write(
            live,
            journal = Journal.days.values,
            sittings = Sittings.all.values,
            shelf = Shelf.toJson(Shelf.volumes),
        )

    /** A calendar file's events put in (a restore or an import): each added, or updated where it is newer. */
    fun restore(text: String): Int {
        val read = Ics.read(text)
        var now = events
        for (e in read.events) now = Events.merge(now, e).first
        Ics.readShelf(text).takeIf { it.isNotEmpty() }?.let { Shelf.putBack(it) }
        val journal = Ics.readJournal(text)
        Journal.putBack(journal)
        val sittings = Ics.readSittings(text)
        Sittings.putBack(sittings)
        val n = read.events.size + journal.size + sittings.size
        events = Events.tidy(now)
        save()
        return n
    }

    private fun save() {
        val snapshot = events
        scope.launch {
            runCatching {
                val f = file()
                val tmp = File(f.parentFile, f.name + ".new")
                tmp.writeText(toJson(snapshot))
                if (!tmp.renameTo(f)) {
                    f.delete()
                    tmp.renameTo(f)
                }
            }
                .onFailure { Report.note("diary save: " + it.message) }
            keepDaily()
        }
        // Into the phone's calendar a moment later, once a run of changes has settled.
        mirroring?.cancel()
        mirroring = scope.launch {
            delay(600)
            Notices.schedule()
            Widgets.refresh(app)
            PhoneCalendar.mirror(app, mirrored())
        }
    }

    /** Today's copy in backups/ (a calendar file), and only the last 14 kept. */
    internal fun keepDaily() {
        if (!::app.isInitialized) return
        scope.launch {
            runCatching {
                val dir = File(app.filesDir, "backups").apply { mkdirs() }
                File(dir, "KueDiary " + LocalDate.now() + ".ics").writeText(backupText())
                dir.listFiles().orEmpty().sortedByDescending { it.name }.drop(14).forEach { it.delete() }
            }
        }
    }

    /** The copies kept on the phone, newest first. */
    fun kept(): List<File> = File(app.filesDir, "backups").listFiles().orEmpty().sortedByDescending { it.name }

    /** Puts the phone's calendar right again now (after it is allowed). */
    fun mirrorNow() {
        scope.launch { PhoneCalendar.mirror(app, mirrored()) }
    }

    /** What other apps see through the phone's calendar: nothing at all when sharing is off. */
    private fun mirrored(): List<Event> = if (Ways.share) shown.filter { !it.someday } else emptyList()

    // Kept as JSON

    /** One entry as words and back, for a page to keep while the phone puts the app away. */
    fun pack(e: Event): String = toJson(mapOf(e.uid to e))

    fun unpack(text: String): Event = fromJson(text).values.first()

    private fun toJson(map: Map<String, Event>): String =
        JSONArray(
                map.values.map { e ->
                    JSONObject()
                        .put("uid", e.uid)
                        .put("title", e.title)
                        .put("start", e.start)
                        .put("end", e.end)
                        .put("allDay", e.allDay)
                        .put("place", e.place)
                        .put("notes", e.notes)
                        .put("freq", e.freq.name)
                        .put("interval", e.interval)
                        .put("until", e.until)
                        .put("count", e.count)
                        .put("skips", JSONArray(e.skips.toList()))
                        .put("reminder", e.reminder)
                        .put("organizer", e.organizer)
                        .put("sequence", e.sequence)
                        .put("updated", e.updated)
                        .put("deleted", e.deleted)
                        .apply {
                            // Only what is there, so a plain entry stays short.
                            if (e.also.isNotEmpty()) put("also", JSONArray(e.also))
                            if (e.book.isNotEmpty()) put("book", e.book)
                            if (e.colour != 0) put("colour", e.colour)
                            if (e.days.isNotEmpty()) put("days", JSONArray(e.days.toList()))
                            if (e.week != 0) put("week", e.week)
                            if (e.zone.isNotEmpty()) put("zone", e.zone)
                            if (e.answer.isNotEmpty()) put("answer", e.answer)
                            if (e.guests.isNotEmpty()) put("guests", JSONArray(e.guests))
                            if (e.link.isNotEmpty()) put("link", e.link)
                            if (e.free) put("free", true)
                            if (e.task) put("task", true)
                            if (e.done.isNotEmpty()) put("done", JSONArray(e.done.toList()))
                            if (e.travel != 0) put("travel", e.travel)
                            if (e.ready != 0) put("ready", e.ready)
                            if (e.bring.isNotEmpty()) put("bring", JSONArray(e.bring))
                            if (e.since != 0) put("since", e.since)
                            if (e.counting) put("counting", true)
                            if (e.sealed) put("sealed", true)
                            if (e.files.isNotEmpty()) put("files", JSONArray(e.files))
                        }
                }
            )
            .toString()

    private fun fromJson(text: String): Map<String, Event> {
        val a = JSONArray(text)
        return (0 until a.length())
            .map { i ->
                val o = a.getJSONObject(i)
                fun longs(name: String) =
                    o.optJSONArray(name)?.let { s -> (0 until s.length()).map { s.getLong(it) } }.orEmpty()
                fun words(name: String) =
                    o.optJSONArray(name)?.let { s -> (0 until s.length()).map { s.getString(it) } }.orEmpty()
                Event(
                    uid = o.getString("uid"),
                    title = o.optString("title"),
                    start = o.getLong("start"),
                    end = o.getLong("end"),
                    allDay = o.optBoolean("allDay"),
                    place = o.optString("place"),
                    notes = o.optString("notes"),
                    freq = runCatching { Freq.valueOf(o.optString("freq", "NONE")) }.getOrDefault(Freq.NONE),
                    interval = o.optInt("interval", 1),
                    until = o.optLong("until"),
                    count = o.optInt("count"),
                    skips = longs("skips").toSet(),
                    reminder = o.optInt("reminder", -1),
                    organizer = o.optString("organizer"),
                    sequence = o.optInt("sequence"),
                    updated = o.optLong("updated"),
                    deleted = o.optBoolean("deleted"),
                    also = longs("also").map { it.toInt() },
                    book = o.optString("book"),
                    colour = o.optInt("colour"),
                    days = longs("days").map { it.toInt() }.toSet(),
                    week = o.optInt("week"),
                    zone = o.optString("zone"),
                    answer = o.optString("answer"),
                    guests = words("guests"),
                    link = o.optString("link"),
                    free = o.optBoolean("free"),
                    task = o.optBoolean("task"),
                    done = longs("done").toSet(),
                    travel = o.optInt("travel"),
                    ready = o.optInt("ready"),
                    bring = words("bring"),
                    since = o.optInt("since"),
                    counting = o.optBoolean("counting"),
                    sealed = o.optBoolean("sealed"),
                    files = words("files"),
                )
            }
            .associateBy { it.uid }
    }
}
