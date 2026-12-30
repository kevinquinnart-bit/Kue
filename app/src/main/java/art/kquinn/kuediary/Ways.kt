// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

/** How the person likes their diary: Settings › KueDiary and Notifications, kept on this phone. */
object Ways {
    val VIEWS = listOf("month" to "Month", "week" to "Week", "three" to "3 days", "day" to "Day") +
        listOf("list" to "List", "year" to "Year", "tasks" to "Tasks")
    val STARTS = listOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    val INVITES = listOf("Ask me first", "Add from people I know", "Add them all")
    val VIDEO = listOf("Don't add", "My own link", "A new Jitsi room")
    val CLOCKS = listOf("24-hour", "12-hour")
    val LENGTHS = listOf(15, 30, 45, 60, 90, 120)

    var view by mutableStateOf("month")
        private set

    var weekStart by mutableStateOf(DayOfWeek.MONDAY)
        private set

    /** The zone chosen in place of the phone's, or "". */
    var zone by mutableStateOf("")
        private set

    /** Another zone's times beside the hours, or "". */
    var second by mutableStateOf("")
        private set

    /** The other calendar whose dates show too ([OtherDates]), or "". */
    var other by mutableStateOf("")
        private set

    var weekNumbers by mutableStateOf(false)
        private set

    var declined by mutableStateOf(false)
        private set

    var doneTasks by mutableStateOf(true)
        private set

    /** Short entries drawn as tall as half an hour. */
    var roomy by mutableStateOf(true)
        private set

    var pictures by mutableStateOf(true)
        private set

    /** The page lit as the sky is, hour by hour. */
    var daylight by mutableStateOf(true)
        private set

    var clock by mutableStateOf(0)
        private set

    /** Minutes a new entry lasts. */
    var length by mutableStateOf(60)
        private set

    var invites by mutableStateOf(0)
        private set

    /** The person's own address, for invites they send. */
    var email by mutableStateOf("")
        private set

    var video by mutableStateOf(0)
        private set

    var videoLink by mutableStateOf("")
        private set

    var share by mutableStateOf(true)
        private set

    /** Whose bank holidays show ([Holidays]), or "". */
    var holidays by mutableStateOf("")
        private set

    var noticeEntries by mutableStateOf(true)
        private set

    var noticeTasks by mutableStateOf(true)
        private set

    var noticeOverdue by mutableStateOf(true)
        private set

    /** The hour of the notice with the day ahead, or -1; and of the one with tomorrow. */
    var morning by mutableStateOf(-1)
        private set

    var evening by mutableStateOf(-1)
        private set

    /** Time to go comes earlier by as long as they usually take to go ([Away]). */
    var learns by mutableStateOf(true)
        private set

    var rhythms by mutableStateOf(true)
        private set

    /** Quick words to send to the people in an entry. */
    var quick by mutableStateOf(QUICK)
        private set

    val QUICK: List<String>
        get() =
            listOf(
                "I'll be there in about 10 minutes.",
                "Running a little late, start without me.",
                "I'm here.",
                "Sorry, I can't make it. Can we find another time?",
            )

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("kue-ways", Context.MODE_PRIVATE)
        prefs = p
        view = p.getString("view", "month").orEmpty().takeIf { v -> VIEWS.any { it.first == v } } ?: "month"
        weekStart = STARTS.firstOrNull { it.value == p.getInt("weekStart", 1) } ?: DayOfWeek.MONDAY
        zone = p.getString("zone", "").orEmpty()
        second = p.getString("second", "").orEmpty()
        other = p.getString("other", "").orEmpty()
        weekNumbers = p.getBoolean("weekNumbers", false)
        declined = p.getBoolean("declined", false)
        doneTasks = p.getBoolean("doneTasks", true)
        roomy = p.getBoolean("roomy", true)
        pictures = p.getBoolean("pictures", true)
        daylight = p.getBoolean("daylight", true)
        clock = p.getInt("clock", 0).coerceIn(0, 1)
        length = p.getInt("length", 60)
        invites = p.getInt("invites", 0).coerceIn(0, INVITES.size - 1)
        email = p.getString("email", "").orEmpty()
        video = p.getInt("video", 0).coerceIn(0, VIDEO.size - 1)
        videoLink = p.getString("videoLink", "").orEmpty()
        share = p.getBoolean("share", true)
        holidays = p.getString("holidays", null) ?: Holidays.near(ZoneId.systemDefault().id)
        noticeEntries = p.getBoolean("noticeEntries", true)
        noticeTasks = p.getBoolean("noticeTasks", true)
        noticeOverdue = p.getBoolean("noticeOverdue", true)
        morning = p.getInt("morning", -1)
        evening = p.getInt("evening", -1)
        learns = p.getBoolean("learns", true)
        rhythms = p.getBoolean("rhythms", true)
        quick = p.getString("quick", null)?.split('\n')?.filter { it.isNotBlank() } ?: QUICK
        useZone()
    }

    /**
     * The zone chosen is the whole app's, so today, every time shown and every time typed go by it; with none chosen it
     * is the phone's again. Android puts the phone's back whenever that changes, so this is done each time it opens.
     */
    fun useZone() {
        TimeZone.setDefault(if (zone.isEmpty()) null else TimeZone.getTimeZone(zone))
    }

    private fun edit(what: SharedPreferences.Editor.() -> Unit) {
        prefs?.edit()?.apply(what)?.apply()
    }

    fun chooseView(to: String) {
        view = to
        edit { putString("view", to) }
    }

    fun chooseWeekStart(to: DayOfWeek) {
        weekStart = to
        edit { putInt("weekStart", to.value) }
    }

    fun chooseZone(to: String) {
        zone = to
        edit { putString("zone", to) }
        useZone()
        Notices.schedule()
    }

    fun chooseSecond(to: String) {
        second = to
        edit { putString("second", to) }
    }

    fun chooseOther(to: String) {
        other = to
        edit { putString("other", to) }
    }

    fun chooseWeekNumbers(on: Boolean) {
        weekNumbers = on
        edit { putBoolean("weekNumbers", on) }
    }

    fun chooseDeclined(on: Boolean) {
        declined = on
        edit { putBoolean("declined", on) }
    }

    fun chooseDoneTasks(on: Boolean) {
        doneTasks = on
        edit { putBoolean("doneTasks", on) }
    }

    fun chooseRoomy(on: Boolean) {
        roomy = on
        edit { putBoolean("roomy", on) }
    }

    fun choosePictures(on: Boolean) {
        pictures = on
        edit { putBoolean("pictures", on) }
    }

    fun chooseDaylight(on: Boolean) {
        daylight = on
        edit { putBoolean("daylight", on) }
    }

    fun chooseClock(to: Int) {
        clock = to
        edit { putInt("clock", to) }
    }

    fun chooseLength(to: Int) {
        length = to
        edit { putInt("length", to) }
    }

    fun chooseInvites(to: Int) {
        invites = to
        edit { putInt("invites", to) }
    }

    fun chooseEmail(to: String) {
        email = to
        edit { putString("email", to.trim()) }
    }

    fun chooseVideo(to: Int) {
        video = to
        edit { putInt("video", to) }
    }

    fun chooseVideoLink(to: String) {
        videoLink = to
        edit { putString("videoLink", to.trim()) }
    }

    fun chooseShare(on: Boolean) {
        share = on
        edit { putBoolean("share", on) }
        Diary.mirrorNow()
    }

    fun chooseHolidays(to: String) {
        holidays = to
        edit { putString("holidays", to) }
    }

    fun chooseNotices(entries: Boolean = noticeEntries, tasks: Boolean = noticeTasks, late: Boolean = noticeOverdue) {
        noticeEntries = entries
        noticeTasks = tasks
        noticeOverdue = late
        edit {
            putBoolean("noticeEntries", entries)
            putBoolean("noticeTasks", tasks)
            putBoolean("noticeOverdue", late)
        }
        Notices.schedule()
    }

    fun chooseMorning(to: Int) {
        morning = to
        edit { putInt("morning", to) }
        Notices.schedule()
    }

    fun chooseEvening(to: Int) {
        evening = to
        edit { putInt("evening", to) }
        Notices.schedule()
    }

    fun chooseLearns(on: Boolean) {
        learns = on
        edit { putBoolean("learns", on) }
        Notices.schedule()
    }

    fun chooseRhythms(on: Boolean) {
        rhythms = on
        edit { putBoolean("rhythms", on) }
    }

    fun chooseQuick(to: List<String>) {
        quick = to
        edit { putString("quick", to.joinToString("\n")) }
    }

    /** [t] on the clock chosen: "19:30" or "7:30pm". */
    fun say(t: LocalTime): String {
        val m = t.minute.toString().padStart(2, '0')
        if (clock == 0) return t.hour.toString().padStart(2, '0') + ":" + m
        val h = (t.hour + 11) % 12 + 1
        return h.toString() + (if (t.minute == 0) "" else ":$m") + if (t.hour < 12) "am" else "pm"
    }

    /** The name of a zone for showing: "New York" out of "America/New_York". */
    fun city(zone: String): String = zone.substringAfterLast('/').replace('_', ' ')
}
