// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.accounts.Account
import android.app.AppOpsManager
import android.app.DatePickerDialog
import android.app.usage.UsageStatsManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueSettings.field
import art.kquinn.kuephone.KueSettings.surface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The feed: a page to the left of the home screen. Cards in the order the person chose: widgets, the calendar, to do,
 * sticky notes, most used apps, recently opened apps and screen time. Edit feed (top right) switches cards on and off
 * and changes their order.
 */
object Feed {
    /** The cards, in the order they start in. */
    val ALL =
        listOf("widgets", "calendar", "todo", "notes", "frequent", "screentime", "recent", "countdowns", "battery")
    val NAMES =
        mapOf(
            "widgets" to "Widgets",
            "calendar" to "Calendar",
            "todo" to "To do",
            "notes" to "Sticky notes",
            "countdowns" to "Countdowns",
            "battery" to "Battery",
            "frequent" to "Most used apps",
            "recent" to "Recently opened",
            "screentime" to "Screen time",
        )

    /** Widget key for "put this widget on the feed". */
    const val KEY = "#feed"

    @Composable
    fun Page() {
        // Its cards on the same line down each side as the boxes on the pages; its heading in as far as their words.
        val gap = Phone.widgetGapDp / 2f
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = (Phone.sideDp + gap).dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(Phone.gapUnderDp.coerceAtLeast(6).dp),
        ) {
            Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // A greeting for the time of day.
                val hour = remember(Nav.resumes) { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
                Column(Modifier.weight(1f)) {
                    Words(
                        when (hour) {
                            in 5..11 -> "Good morning"
                            in 12..17 -> "Good afternoon"
                            in 18..22 -> "Good evening"
                            else -> "Good night"
                        },
                        20,
                        bold = true,
                    )
                    Words(SimpleDateFormat("EEEE d MMMM", Locale.UK).format(Date()), 13, K.Soft)
                    if (Phone.profiles.size > 1) Words(Phone.activeProfile + " profile", 13, K.KueBlue)
                }
                IconButton(KueSettings.Icons.EDIT, "Edit feed") { Nav.sheet = Sheet.FeedEdit }
            }
            for (card in Phone.feedCards) {
                if (card in Phone.feedHidden) continue
                key(card) {
                    when (card) {
                        "widgets" -> WidgetsCard()
                        "calendar" -> CalendarCard()
                        "todo" -> TodoCard()
                        "notes" -> NotesCard()
                        "frequent" ->
                            AppsCard(
                                "Most used apps",
                                Apps.all
                                    .filter { Phone.usesOf(it.key) > 0 }
                                    .sortedByDescending { Phone.usesOf(it.key) }
                                    .take(Phone.columns)
                                    .map { it.key },
                            )
                        "recent" ->
                            AppsCard(
                                "Recently opened",
                                Phone.recent().filter { Apps.byKey[it] != null || Pins.isPin(it) }.take(Phone.columns),
                            )
                        "screentime" -> ScreenTimeCard()
                        "battery" -> BatteryCard()
                        "countdowns" -> CountdownsCard()
                    }
                }
            }
            Spacer(Modifier.heightIn(min = 40.dp))
        }
    }

    /** One card: a Kue box with a title. */
    @Composable
    private fun Card(title: String, end: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
        Column(
            Modifier.fillMaxWidth().surface(K.look, fill = Styles.boxFill()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(title, 15, bold = true, modifier = Modifier.weight(1f))
                end?.invoke()
            }
            content()
        }
    }

    @Composable
    private fun WidgetsCard() {
        val feedWidgets = Store.layout.widgets.filter { it.page == Layout.FEED_PAGE }
        // Each brings its own half gap at the sides, so together they are drawn that much wider.
        if (feedWidgets.isNotEmpty())
            Box(Modifier.outset((Phone.widgetGapDp / 2f).dp)) {
                Home.WidgetArea(feedWidgets)
            }
        Button("Add a widget to the feed", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.WIDGET) {
            Nav.sheet = Sheet.ShutterPicker(KEY)
        }
    }

    private data class Event(
        val id: Long,
        val title: String,
        val begin: Long,
        val allDay: Boolean,
        val place: String,
        val end: Long = 0L,
    )

    fun calendarAllowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /**
     * Today's events, all of them, then tomorrow's, up to [n], for the Kue card. Each says whether it is all day and
     * whether it is over.
     */
    fun nextEvents(context: Context, n: Int, days: Int = 2): List<Found> {
        if (!calendarAllowed(context)) return emptyList()
        val today =
            Calendar.getInstance()
                .apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                .timeInMillis
        val until = today + days * 24L * 60 * 60 * 1000
        val found = events(context, today, maxOf(20, n)).filter { it.begin < until }
        val now = System.currentTimeMillis()
        val dayOf = { t: Long -> SimpleDateFormat("yyyyMMdd", Locale.UK).format(Date(t)) }
        val todayKey = dayOf(now)
        val list = found.map {
            Found(
                it.id,
                it.title,
                it.begin,
                it.allDay,
                !it.allDay && it.end in 1 until now,
                if (it.allDay) dayOfAllDay(it.begin) == todayKey else dayOf(it.begin) == todayKey,
                it.end,
            )
        }
        Report.note(
            "calendar for the dashboard: " +
                found.size +
                " events today and tomorrow (" +
                list.count { it.today } +
                " today). Calendars on the phone: " +
                calendars(context)
                    .joinToString("; ") { c ->
                        c.account +
                            " › " +
                            c.name +
                            (if (c.id.toString() in Phone.hiddenCalendars) " (off in KuePhone)" else "") +
                            (if (!c.syncs) " (not syncing)" else "") +
                            (if (!c.visible) " (hidden in Calendar)" else "") +
                            (if (!calendarOn(c)) " (left out)" else "")
                    }
                    .ifEmpty { "none" }
        )
        return list.take(n)
    }

    /**
     * A calendar on the phone: its account (the Google address it belongs to), its name, whether Android shows it and
     * syncs it. KuePhone reads every calendar Android holds, from every account on the phone, unless switched off in
     * Settings › Kue card.
     */
    data class Cal(
        val id: Long,
        val account: String,
        val name: String,
        val visible: Boolean,
        val syncs: Boolean,
        val accountType: String = "",
    )

    /**
     * Whether KuePhone reads calendar [c]: not if switched off in KuePhone; otherwise only if the phone has it on
     * (shown in the Calendar app and syncing), unless switched on in KuePhone anyway.
     */
    fun calendarOn(c: Cal): Boolean {
        val id = c.id.toString()
        return id !in Phone.hiddenCalendars && (id in Phone.shownCalendars || (c.visible && c.syncs))
    }

    /** Every calendar on the phone with a switch each, those with entries soonest first. */
    @Composable
    fun CalendarChoices(look: KueSettings.Look) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val cals by
            produceState(emptyList<Cal>(), Nav.resumes) { value = withContext(Dispatchers.IO) { calendars(context) } }
        var synced by remember { mutableIntStateOf(0) }
        val counts by
            produceState(emptyMap<Long, Int>(), Nav.resumes, synced) {
                value = withContext(Dispatchers.IO) { countsByCalendar(context) }
            }
        val month by
            produceState(emptyMap<Long, Int>(), Nav.resumes, synced) {
                value = withContext(Dispatchers.IO) { countsByCalendar(context, 30) }
            }
        if (cals.isEmpty()) {
            KueSettings.Note(
                if (calendarAllowed(context))
                    "No calendars on this phone. Add your Google account's calendar in the phone's Settings › Accounts."
                else "Calendar not allowed yet: Settings › Privacy and storage.",
                look,
            )
            return
        }
        // Asks the phone to fetch every account's calendar now; the counts look again a few seconds later.
        KueSettings.Go("Sync now", "", look) {
            val n = syncNow(context)
            Ui.say("Asked $n accounts to sync. The counts look again in 10 seconds.")
            scope.launch {
                delay(10_000)
                synced++
            }
        }
        for (c in
            cals.sortedWith(
                compareByDescending<Cal> { counts[it.id] ?: 0 }.thenByDescending { month[it.id] ?: 0 }
            )) KueSettings.Toggle(
            c.name.ifEmpty { "Calendar" },
            c.account +
                " · " +
                (month[c.id] ?: 0) +
                " in 30 days" +
                (if (!c.syncs) " · not syncing" else "") +
                (if (!c.visible) " · hidden" else "") +
                (if (accountSyncs(c.account, c.accountType) == false)
                    " · sync is off in the phone's Settings › Accounts"
                else ""),
            calendarOn(c),
            look,
        ) { on ->
            Phone.chooseCalendarShown(c.id, on)
        }
    }

    fun calendars(context: Context): List<Cal> =
        if (!calendarAllowed(context)) emptyList()
        else
            runCatching {
                val out = ArrayList<Cal>()
                context.contentResolver
                    .query(
                        CalendarContract.Calendars.CONTENT_URI,
                        arrayOf(
                            CalendarContract.Calendars._ID,
                            CalendarContract.Calendars.ACCOUNT_NAME,
                            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                            CalendarContract.Calendars.VISIBLE,
                            CalendarContract.Calendars.SYNC_EVENTS,
                            CalendarContract.Calendars.ACCOUNT_TYPE,
                        ),
                        null,
                        null,
                        CalendarContract.Calendars.ACCOUNT_NAME + " ASC",
                    )
                    ?.use { c ->
                        while (c.moveToNext()) out +=
                            Cal(
                                c.getLong(0),
                                c.getString(1) ?: "",
                                c.getString(2) ?: "",
                                c.getInt(3) == 1,
                                c.getInt(4) == 1,
                                c.getString(5) ?: "",
                            )
                    }
                out
            }
                .getOrElse {
                    Report.note("calendars: " + it.message)
                    emptyList()
                }

    /**
     * Counts each change to the phone's calendar store (an entry or calendar added, changed or removed, a sync), so the
     * Kue card and the feed read it again at once.
     */
    var calendarChanges by mutableIntStateOf(0)
        private set

    private var watching = false

    /** Starts watching the phone's calendar store, once (when calendar reading is allowed). */
    fun watchCalendar(context: Context) {
        if (watching || !calendarAllowed(context)) return
        runCatching {
            context.applicationContext.contentResolver.registerContentObserver(
                CalendarContract.CONTENT_URI,
                true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        calendarChanges++
                    }
                },
            )
            watching = true
        }
            .onFailure { Report.note("calendar watch: " + it.message) }
    }

    /** Reads the calendar again now and asks every account on the phone to bring its calendar up to date. */
    fun refreshCalendar(context: Context) {
        runCatching {
            val extras =
                Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                }
            // The accounts the phone's calendars belong to (read from the calendars themselves).
            for (c in
                calendars(context)
                    .filter { it.accountType.isNotEmpty() }
                    .distinctBy { it.account + "|" + it.accountType }) {
                ContentResolver.requestSync(
                    Account(c.account, c.accountType),
                    CalendarContract.AUTHORITY,
                    extras,
                )
            }
        }
            .onFailure { Report.note("calendar sync ask: " + it.message) }
        calendarChanges++
        Ui.say("Agenda read again")
    }

    /** Why the calendar last couldn't be read ("" when it could), shown on the Kue card. */
    var calendarProblem by mutableStateOf("")
        private set

    /**
     * Whether the phone syncs this account's calendar by itself: null when it can't be told. The card read 37 calendars
     * and found no entry today, while Google Calendar showed "Test entry": an account whose calendar sync is off on the
     * phone never hands its entries to other apps.
     */
    fun accountSyncs(name: String, type: String): Boolean? = runCatching {
        ContentResolver.getMasterSyncAutomatically() &&
            ContentResolver.getSyncAutomatically(
                Account(name, type),
                CalendarContract.AUTHORITY,
            )
    }
        .getOrNull()

    /** Asks the phone to sync every account's calendar now. Gives back how many accounts were asked. */
    fun syncNow(context: Context): Int {
        val accounts =
            calendars(context)
                .filter { it.accountType.isNotEmpty() && it.accountType != CalendarContract.ACCOUNT_TYPE_LOCAL }
                .map { it.account to it.accountType }
                .distinct()
        for ((name, type) in accounts) runCatching {
            ContentResolver.requestSync(
                Account(name, type),
                CalendarContract.AUTHORITY,
                Bundle().apply {
                    putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                    putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                },
            )
        }
            .onFailure { Report.note("calendar sync ask: " + it.message) }
        Report.note("asked " + accounts.size + " accounts to sync their calendars")
        return accounts.size
    }

    /** How many entries each calendar (Android's number) has from the start of today for [days] days, all of them. */
    fun countsByCalendar(context: Context, days: Int = 2): Map<Long, Int> =
        if (!calendarAllowed(context)) emptyMap()
        else
            runCatching {
                val today =
                    Calendar.getInstance()
                        .apply {
                            set(Calendar.HOUR_OF_DAY, 0)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        .timeInMillis
                val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(b, today)
                ContentUris.appendId(b, today + days * 24L * 60 * 60 * 1000)
                val out = HashMap<Long, Int>()
                context.contentResolver
                    .query(b.build(), arrayOf(CalendarContract.Instances.CALENDAR_ID), null, null, null)
                    ?.use { c ->
                        while (c.moveToNext()) out[c.getLong(0)] = (out[c.getLong(0)] ?: 0) + 1
                    }
                out
            }
                .getOrElse {
                    calendarProblem = it.message ?: it.toString()
                    emptyMap()
                }

    /** An all-day event's day: Android keeps it at midnight UTC. */
    private fun dayOfAllDay(begin: Long): String =
        SimpleDateFormat("yyyyMMdd", Locale.UK).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(begin))

    /** A calendar event found by search. */
    data class Found(
        val id: Long,
        val title: String,
        val begin: Long,
        val allDay: Boolean = false,
        val over: Boolean = false,
        val today: Boolean = false,
        val end: Long = 0L,
    )

    /**
     * Calendar events in the past month and the coming year whose name holds [text] (none without the calendar yes).
     */
    fun findEvents(context: Context, text: String): List<Found> {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED)
            return emptyList()
        return runCatching {
            val now = System.currentTimeMillis()
            val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(b, now - 30L * 24 * 60 * 60 * 1000)
            ContentUris.appendId(b, now + 365L * 24 * 60 * 60 * 1000)
            val out = ArrayList<Found>()
            context.contentResolver
                .query(
                    b.build(),
                    arrayOf(
                        CalendarContract.Instances.EVENT_ID,
                        CalendarContract.Instances.TITLE,
                        CalendarContract.Instances.BEGIN,
                    ),
                    CalendarContract.Instances.TITLE + " LIKE ?",
                    arrayOf("%" + text.trim() + "%"),
                    CalendarContract.Instances.BEGIN + " ASC",
                )
                ?.use { c ->
                    while (c.moveToNext() && out.size < 12) out +=
                        Found(c.getLong(0), c.getString(1) ?: "", c.getLong(2))
                }
            // The next ones first, then the most recent past ones.
            val (coming, past) = out.partition { it.begin >= now }
            (coming + past.reversed()).take(3)
        }
            .getOrElse {
                Report.note("calendar search: " + it.message)
                emptyList()
            }
    }

    @Composable
    private fun CalendarCard() {
        val context = LocalContext.current
        val allowed =
            context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        LaunchedEffect(allowed) { watchCalendar(context) }
        val events by
            produceState<List<Event>?>(
                null,
                allowed,
                Nav.resumes,
                calendarChanges,
                Phone.hiddenCalendars,
                Phone.shownCalendars,
            ) {
                value = if (!allowed) emptyList() else withContext(Dispatchers.IO) { events(context) }
            }
        Card("Calendar") {
            when {
                !allowed ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words("Show your next week's events here?", 13, K.Soft, modifier = Modifier.weight(1f))
                        Button("Allow") { Host.askCalendar() }
                    }
                events == null -> Working("Reading the calendar")
                events!!.isEmpty() -> Words("Nothing in the next 7 days.", 13, K.Soft)
                else ->
                    events!!.forEach { e ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) {
                                    DiaryOpen.openEvent(context, e.id, e.begin)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(width = 4.dp, height = 34.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(K.Accent)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.width(92.dp)) {
                                Words(SimpleDateFormat("EEE d MMM", Locale.UK).format(Date(e.begin)), 12, K.Soft)
                                Words(if (e.allDay) "All day" else Clocks.at(Date(e.begin)), 13)
                            }
                            Column(Modifier.weight(1f)) {
                                Words(e.title, 15)
                                if (e.place.isNotEmpty()) Words(e.place, 12, K.Soft)
                            }
                        }
                    }
            }
        }
    }

    private fun events(context: Context, from: Long = System.currentTimeMillis(), most: Int = 20): List<Event> =
        runCatching {
            val now = from
            val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(b, now)
            ContentUris.appendId(b, now + 7L * 24 * 60 * 60 * 1000)
            val out = ArrayList<Event>()
            context.contentResolver
                .query(
                    b.build(),
                    arrayOf(
                        CalendarContract.Instances.EVENT_ID,
                        CalendarContract.Instances.TITLE,
                        CalendarContract.Instances.BEGIN,
                        CalendarContract.Instances.ALL_DAY,
                        CalendarContract.Instances.EVENT_LOCATION,
                        CalendarContract.Instances.END,
                        CalendarContract.Instances.CALENDAR_ID,
                    ),
                    null,
                    null,
                    CalendarContract.Instances.BEGIN + " ASC",
                )
                ?.use { c ->
                    // Only calendars that are on.
                    val off = calendars(context).filter { !calendarOn(it) }.map { it.id }.toSet()
                    // Android hands back anything whose end touches [from], so yesterday's all-day event (ending at
                    // midnight) showed as today. An all-day one's end is midnight UTC after its last day, so it is
                    // compared by date; a timed one must end after [from].
                    val fromKey = SimpleDateFormat("yyyyMMdd", Locale.UK).format(Date(now))
                    // The same entry in more than one calendar (Google's holidays, KueDiary's copy, the phone's own)
                    // shows once: same name, same day for an all-day one, same start for a timed one.
                    val seen = HashSet<String>()
                    while (c.moveToNext() && out.size < most) {
                        if (c.getLong(6).toString() in Phone.hiddenCalendars || c.getLong(6) in off) continue
                        val ends = c.getLong(5)
                        if (ends > 0 && (if (c.getInt(3) == 1) dayOfAllDay(ends) <= fromKey else ends <= now)) continue
                        val title = (c.getString(1) ?: "").trim().lowercase(Locale.UK).replace(Regex("\\s+"), " ")
                        if (
                            !seen.add(
                                title +
                                    "|" +
                                    (if (c.getInt(3) == 1) dayOfAllDay(c.getLong(2)) else c.getLong(2).toString())
                            )
                        )
                            continue
                        out +=
                            Event(
                                c.getLong(0),
                                c.getString(1) ?: "(No title)",
                                c.getLong(2),
                                c.getInt(3) == 1,
                                c.getString(4) ?: "",
                                c.getLong(5),
                            )
                    }
                }
            calendarProblem = ""
            out
        }
        .getOrElse {
            calendarProblem = it.message ?: it.toString()
            Report.note("calendar: " + it.message)
            emptyList()
        }

    @Composable
    private fun TodoCard() {
        var typed by remember { mutableStateOf("") }
        val add = {
            if (typed.isNotBlank()) {
                Phone.chooseTodos(Phone.todos + typed.trim())
                typed = ""
            }
        }
        Card("To do") {
            for ((i, t) in Phone.todos.withIndex()) key(i, t) {
                val done = t.startsWith("1|")
                val words = t.removePrefix("1|")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Checkbox) {
                            Phone.chooseTodos(
                                Phone.todos.toMutableList().also { it[i] = if (done) words else "1|$words" }
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(
                            if (done) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
                            22.dp,
                            if (done) K.Accent else K.Soft,
                        )
                    }
                    Words(words, 15, if (done) K.Soft else K.Ink, modifier = Modifier.weight(1f))
                    IconButton(PhoneIcons.CLEAR, "Remove") {
                        Phone.chooseTodos(Phone.todos.filterIndexed { j, _ -> j != i })
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) {
                    Typed(typed, "Add a to do", onDone = { add() }) { typed = it }
                }
                Spacer(Modifier.width(8.dp))
                IconButton(KueSettings.Icons.PLUS, "Add") { add() }
            }
        }
    }

    @Composable
    private fun NotesCard() {
        Card("Sticky notes", end = { IconButton(KueSettings.Icons.PLUS, "New note") { Nav.sheet = Sheet.Note(-1) } }) {
            if (Phone.notes.isEmpty()) Words("Tap + to write a note.", 13, K.Soft)
            for ((i, n) in Phone.notes.withIndex()) key(i, n) {
                Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(K.Accent)
                        .clickable(role = Role.Button) { Nav.sheet = Sheet.Note(i) }
                        .padding(12.dp)
                ) {
                    Words(n, 15, K.Dark)
                }
            }
        }
    }

    @Composable
    private fun AppsCard(title: String, keys: List<String>) {
        if (keys.isEmpty()) return
        Card(title) {
            Row(Modifier.fillMaxWidth()) {
                for (k in keys) key(k) {
                    Home.Cell(AppItem(k), null, 0, labels = true, modifier = Modifier.weight(1f))
                }
                repeat(Phone.columns - keys.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    /** The battery: how full, and whether it is charging. Read each minute. */
    @Composable
    private fun BatteryCard() {
        val context = LocalContext.current
        var tick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000)
                tick++
            }
        }
        val state =
            remember(tick, Nav.resumes) {
                runCatching {
                        val i =
                            context.registerReceiver(
                                null,
                                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                            )
                        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                        val charging =
                            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                                status == BatteryManager.BATTERY_STATUS_FULL
                        val left =
                            if (charging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining()
                                    ?: -1L
                            } else -1L
                        Triple(if (level >= 0 && scale > 0) level * 100 / scale else -1, charging, left)
                    }
                    .getOrDefault(Triple(-1, false, -1L))
            }
        val (pct, charging, left) = state
        if (pct < 0) return
        Card("Battery") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(
                    "$pct%",
                    24,
                    if (pct <= 15 && !charging) K.Bad else K.Accent,
                    bold = true,
                )
                Spacer(Modifier.width(12.dp))
                Words(
                    when {
                        charging && pct >= 100 -> "Full"
                        charging && left > 0 -> "Charging · full in " + time(left)
                        charging -> "Charging"
                        else -> "On battery"
                    },
                    13,
                    K.Soft,
                )
            }
            Box(
                Modifier.fillMaxWidth()
                    .heightIn(min = 8.dp, max = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(K.Raised)
            ) {
                Box(
                    Modifier.fillMaxWidth(pct.coerceIn(1, 100) / 100f)
                        .heightIn(min = 8.dp, max = 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (charging) K.KueBlue else K.Accent)
                )
            }
        }
    }

    /** Countdowns to dates the person chose, soonest first. */
    @Composable
    private fun CountdownsCard() {
        val context = LocalContext.current
        var naming by remember { mutableStateOf("") }
        var adding by remember { mutableStateOf(false) }
        val today =
            remember(Nav.resumes) {
                Calendar.getInstance()
                    .apply {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    .timeInMillis
            }
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.UK)
        Card("Countdowns", end = { IconButton(KueSettings.Icons.PLUS, "New countdown") { adding = !adding } }) {
            if (Phone.countdowns.isEmpty() && !adding)
                Words("Tap + to count down to a day: a holiday, a birthday, a match.", 13, K.Soft)
            for (c in Phone.countdowns) key(c) {
                val date = runCatching { day.parse(c.substringBefore('|'))?.time }.getOrNull() ?: today
                val name = c.substringAfter('|')
                val days = Math.round((date - today) / 86_400_000.0).toInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Words(name, 15)
                        Words(SimpleDateFormat("EEEE d MMMM yyyy", Locale.UK).format(Date(date)), 12, K.Soft)
                    }
                    Words(
                        when {
                            days > 1 -> "$days days"
                            days == 1 -> "Tomorrow"
                            days == 0 -> "Today"
                            else -> "Passed"
                        },
                        15,
                        if (days in 0..7) K.Accent else K.Ink,
                        bold = true,
                    )
                    IconButton(PhoneIcons.CLEAR, "Remove") { Phone.chooseCountdowns(Phone.countdowns - c) }
                }
            }
            if (adding)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) {
                        Typed(naming, "What is it?") { naming = it }
                    }
                    Spacer(Modifier.width(16.dp))
                    Button("Pick the day", main = true) {
                        val name = naming.trim().ifEmpty { "Countdown" }
                        val c = Calendar.getInstance()
                        runCatching {
                            DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        Phone.chooseCountdowns(
                                            Phone.countdowns +
                                                (String.format(Locale.UK, "%04d-%02d-%02d", y, m + 1, d) + "|" + name)
                                        )
                                        naming = ""
                                        adding = false
                                    },
                                    c.get(Calendar.YEAR),
                                    c.get(Calendar.MONTH),
                                    c.get(Calendar.DAY_OF_MONTH),
                                )
                                .show()
                        }
                    }
                }
        }
    }

    /** Whether KuePhone may read how long apps were used (the phone's "usage access"). */
    fun usageAllowed(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            else
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }
        .getOrDefault(false)

    @Composable
    private fun ScreenTimeCard() {
        val context = LocalContext.current
        val allowed = remember(Nav.resumes) { usageAllowed(context) }
        val today by
            produceState<List<Pair<String, Long>>?>(null, allowed, Nav.resumes) {
                value =
                    if (!allowed) emptyList()
                    else
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    val start =
                                        Calendar.getInstance()
                                            .apply {
                                                set(Calendar.HOUR_OF_DAY, 0)
                                                set(Calendar.MINUTE, 0)
                                                set(Calendar.SECOND, 0)
                                                set(Calendar.MILLISECOND, 0)
                                            }
                                            .timeInMillis
                                    context
                                        .getSystemService(UsageStatsManager::class.java)
                                        .queryAndAggregateUsageStats(start, System.currentTimeMillis())
                                        .map { (pkg, u) -> pkg to u.totalTimeInForeground }
                                        .filter { it.second > 60_000 && it.first != context.packageName }
                                        .sortedByDescending { it.second }
                                }
                                .getOrDefault(emptyList())
                        }
            }
        Card("Screen time today") {
            val list = today
            when {
                !allowed ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words("See how long you've used your apps today?", 13, K.Soft, modifier = Modifier.weight(1f))
                        Button("Allow") {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            Ui.say("Switch KuePhone on in the list that opens")
                        }
                    }
                list == null -> Working("Adding up today")
                list.isEmpty() -> Words("No app used for more than a minute yet today.", 13, K.Soft)
                else -> {
                    Words("Total " + time(list.sumOf { it.second }), 20, K.Accent, bold = true)
                    for ((pkg, ms) in list.take(5)) {
                        val e = Apps.all.firstOrNull { it.pkg == pkg && !it.otherProfile }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (e != null) AppIcon(e.key, 28.dp) else Spacer(Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Words(e?.label ?: pkg, 15, modifier = Modifier.weight(1f))
                            Words(time(ms), 13, K.Soft)
                        }
                    }
                }
            }
        }
    }

    private fun time(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
    }
}
