package art.kquinn.kuephone

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * Profiles (v3, 16 December 2026: new apps caught up with when the first profile is back; v2, 12 December 2026: the ready-made Simple profile; v1, 10 December 2026, from Kevin's launcher blueprint: "separate Home, Work, Travel, Gaming and other
 * home-screen profiles" and "automatic switching by time"). Each profile is its own home screen: apps, folders, pages,
 * widgets and dock. One is showing; the others are kept. A profile can have a time ("Work 9:00 to 17:30 on weekdays")
 * and is switched to by itself in that time, checked each time KuePhone comes to the front (no background job eating
 * the battery). Switching by hand stays until the next timed change. The first profile is where it goes back to.
 */
object Profiles {
    const val EVERY_DAY = 127
    const val WEEKDAYS = 31
    const val WEEKENDS = 96

    /** [layout] is the home screen saved while another profile shows ("" before it has ever been left). [from] and
     * [to] are minutes of the day (-1: no time), [days] one bit a day, Monday first. */
    data class Profile(val name: String, val layout: String = "", val from: Int = -1, val to: Int = -1, val days: Int = EVERY_DAY) {
        val timed: Boolean get() = from in 0..1439 && to in 0..1439 && from != to && days != 0
    }

    val SUGGESTED = listOf("Home", "Work", "Weekend", "Driving", "Travel", "Gaming", "Bedtime", "Focus")
    val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun toJson(list: List<Profile>): String = JSONArray(list.map {
        JSONObject().put("n", it.name).put("l", it.layout).put("f", it.from).put("t", it.to).put("d", it.days)
    }).toString()

    fun fromJson(text: String?): List<Profile> = runCatching {
        val a = JSONArray(text ?: "[]")
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Profile(o.getString("n"), o.optString("l", ""), o.optInt("f", -1), o.optInt("t", -1), o.optInt("d", EVERY_DAY))
        }
    }.getOrDefault(emptyList())

    /**
     * The timed profile for [day] (0 Monday … 6 Sunday) at [minute] of the day, or null when none. A time running past
     * midnight ("Bedtime 22:00 to 7:00") belongs to the day it started on.
     */
    fun due(list: List<Profile>, day: Int, minute: Int): String? = list.firstOrNull { p ->
        when {
            !p.timed -> false
            p.from < p.to -> minute >= p.from && minute < p.to && on(p.days, day)
            else -> (minute >= p.from && on(p.days, day)) || (minute < p.to && on(p.days, (day + 6) % 7))
        }
    }?.name

    private fun on(days: Int, day: Int) = days and (1 shl day) != 0

    fun clock(minute: Int): String = String.format(Locale.UK, "%d:%02d", minute / 60, minute % 60)

    fun daysText(d: Int): String = when (d) {
        EVERY_DAY -> "every day"
        WEEKDAYS -> "weekdays"
        WEEKENDS -> "weekends"
        else -> DAY_NAMES.filterIndexed { i, _ -> d and (1 shl i) != 0 }.joinToString(" ")
    }

    fun describe(p: Profile): String = if (!p.timed) "By hand only" else clock(p.from) + " to " + clock(p.to) + ", " + daysText(p.days)

    // ---- On the phone ---------------------------------------------------------------------------------------------

    /** The first time: the home screen there is becomes the "Home" profile. */
    fun start() {
        if (Phone.profiles.isEmpty()) Phone.chooseProfiles(listOf(Profile("Home")), "Home", "")
    }

    /** Shows profile [name]; the home screen showing now is kept in its own profile first. */
    fun switchTo(name: String, why: String) {
        start()
        val list = Phone.profiles
        val target = list.firstOrNull { it.name == name } ?: return
        if (name == Phone.activeProfile) return
        val kept = list.map { if (it.name == Phone.activeProfile) it.copy(layout = Store.layout.toJson()) else it }
        val next = Layout.fromJson(target.layout) ?: Store.layout
        Phone.chooseProfiles(kept, name, why)
        // Apps taken off the phone since the profile was last shown come off it (only once the apps are read).
        val shown = if (Apps.loaded && Apps.all.isNotEmpty()) next.prune((Apps.byKey.keys + next.keys().filter { Pins.isPin(it) }).toSet()) else next
        Store.update { shown }
        Report.note("profile: $name" + if (why.isNotEmpty()) " ($why)" else " (by hand)")
        Nav.home()
        Ui.say("$name profile")
        Host.settleApps()
    }

    /** A new profile, starting with the apps, folders, pages and dock of the home screen showing now. */
    fun add(name: String): Boolean {
        start()
        val n = name.trim()
        if (n.isEmpty() || Phone.profiles.any { it.name.equals(n, true) }) return false
        // Widgets aren't copied: each belongs to one home screen, so taking one off never empties another profile's.
        val copy = Store.layout.copy(widgets = emptyList(), shutters = emptyMap())
        Phone.chooseProfiles(Phone.profiles + Profile(n, copy.toJson()), Phone.activeProfile, Phone.profileWhy)
        return true
    }

    /**
     * Simple (Kevin, 12 December 2026, 23:21: "absolute minimal for elderly ... the clock, contacts on the panel for quick
     * dial, phone dialer and WhatsApp, SMS, that would be about it"): one page, the Kue card with a big clock and quick
     * dial (the phone's favourite contacts until some are picked), and the phone, WhatsApp and messages apps in it. No
     * dock, no other pages. Made once, then switched to; it is a profile like any other, so Home is one tap away.
     */
    fun addSimple(context: android.content.Context) {
        start()
        val name = "Simple"
        if (Phone.profiles.none { it.name == name }) {
            val pkgs = listOfNotNull(
                runCatching { context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage }.getOrNull(),
                "com.whatsapp",
                runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull(),
            ).distinct()
            val apps = pkgs.mapNotNull { p -> Apps.all.firstOrNull { it.pkg == p }?.key }.map { AppItem(it) }
            val card = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }?.copy(page = 0, row = -1, col = -1)
                ?: WidgetSlot(KueCard.ID, KueCard.FULL_DP, 100, 0)
            val simple = Layout(
                widgets = listOf(card), home = apps, cardItems = apps.map { it.id }, pageCount = 1, gridded = true,
                panels = listOf("time", "dial"),
            )
            Phone.chooseProfiles(Phone.profiles + Profile(name, simple.toJson()), Phone.activeProfile, Phone.profileWhy)
        }
        if (!Phone.cardApps) Phone.chooseCardApps(true)
        switchTo(name, "")
    }

    /** Takes profile [name] away (not the one showing), and the widgets only it had. */
    fun remove(name: String): Boolean {
        if (name == Phone.activeProfile) return false
        val gone = Phone.profiles.firstOrNull { it.name == name } ?: return false
        val left = Phone.profiles - gone
        val stillUsed = (left.mapNotNull { Layout.fromJson(it.layout) } + Store.layout)
            .flatMap { l -> l.widgets.map { it.widgetId } + l.shutters.values }.toSet()
        Layout.fromJson(gone.layout)?.let { l -> (l.widgets.map { it.widgetId } + l.shutters.values).filter { it !in stillUsed }.forEach { Widgets.delete(it) } }
        Phone.chooseProfiles(left, Phone.activeProfile, Phone.profileWhy)
        return true
    }

    fun setTime(name: String, from: Int, to: Int, days: Int) {
        Phone.chooseProfiles(Phone.profiles.map { if (it.name == name) it.copy(from = from, to = to, days = days) else it }, Phone.activeProfile, Phone.profileWhy)
        Phone.chooseProfileDue("-")
    }

    /** Coming to the front: when the timed profile for now has changed, it is switched to (or back to the first). */
    fun check(now: Calendar = Calendar.getInstance()) {
        val list = Phone.profiles
        if (list.size < 2 || list.none { it.timed }) return
        val day = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val due = due(list, day, minute) ?: ""
        if (due == Phone.profileDue) return
        Phone.chooseProfileDue(due)
        val target = due.ifEmpty { list.first().name }
        if (target == Phone.activeProfile) return
        val why = if (due.isNotEmpty()) "its time: " + describe(list.first { it.name == due }) else "the timed profile ended"
        switchTo(target, why)
    }
}
