package art.kquinn.kuephone

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The feed (v11, 12 December 2026: the agenda's refresh; v10, 12 December 2026: the card's agenda can look a week ahead; v9, 11 December 2026: reads the calendar again as soon as it changes; calendars not active on the phone left out; v7 10 December 2026): a page to the left of the home screen, like Microsoft Launcher's Glance. Cards in
 * the order the person chose: widgets, the calendar, to do, sticky notes, most used apps, recently opened apps and
 * screen time. Edit feed (top right) switches cards on and off and changes their order.
 */
object Feed {
    /** In the order of Kevin's Microsoft Launcher feed (Glance), then KuePhone's own cards. */
    val ALL = listOf("widgets", "calendar", "todo", "notes", "frequent", "screentime", "recent", "countdowns", "battery")
    val NAMES = mapOf(
        "widgets" to "Widgets", "calendar" to "Calendar", "todo" to "To do", "notes" to "Sticky notes",
        "countdowns" to "Countdowns", "battery" to "Battery",
        "frequent" to "Most used apps", "recent" to "Recently opened", "screentime" to "Screen time",
    )

    /** Widget key for "put this widget on the feed". */
    const val KEY = "#feed"

    @Composable
    fun Page() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // A greeting for the time of day (blueprint: "contextual greetings").
                val hour = remember(Nav.resumes) { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
                Column(Modifier.weight(1f)) {
                    Words(
                        when (hour) {
                            in 5..11 -> "Good morning"
                            in 12..17 -> "Good afternoon"
                            in 18..22 -> "Good evening"
                            else -> "Good night"
                        },
                        22, bold = true,
                    )
                    Words(SimpleDateFormat("EEEE d MMMM", Locale.UK).format(Date()), 14, K.Soft)
                    if (Phone.profiles.size > 1) Words(Phone.activeProfile + " profile", 13, K.KueBlue)
                }
                IconButton(KueSettings.Icons.EDIT, "Edit feed") { Nav.sheet = Sheet.FeedEdit }
            }
            for (card in Phone.feedCards) {
                if (card in Phone.feedHidden) continue
                androidx.compose.runtime.key(card) {
                    when (card) {
                        "widgets" -> WidgetsCard()
                        "calendar" -> CalendarCard()
                        "todo" -> TodoCard()
                        "notes" -> NotesCard()
                        "frequent" -> AppsCard("Most used apps", Apps.all.filter { Phone.usesOf(it.key) > 0 }.sortedByDescending { Phone.usesOf(it.key) }.take(Phone.columns).map { it.key })
                        "recent" -> AppsCard("Recently opened", Phone.recent().filter { Apps.byKey[it] != null || Pins.isPin(it) }.take(Phone.columns))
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
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(K.Panel.copy(alpha = Phone.panelAlpha))
                .border(1.dp, K.Edge, RoundedCornerShape(20.dp)).padding(14.dp),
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
        if (feedWidgets.isNotEmpty()) Home.WidgetArea(feedWidgets)
        Button("Add a widget to the feed", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.WIDGET) { Nav.sheet = Sheet.ShutterPicker(KEY) }
    }

    private data class Event(val id: Long, val title: String, val begin: Long, val allDay: Boolean, val place: String, val end: Long = 0L)

    fun calendarAllowed(context: Context): Boolean = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /**
     * Today's events, all of them (those already over too: Kevin, 10 December 2026, "show entries from today
     * calendar"), then tomorrow's, up to [n], for the Kue card. Each says whether it is all day and whether it is over.
     */
    fun nextEvents(context: Context, n: Int, days: Int = 2): List<Found> {
        if (!calendarAllowed(context)) return emptyList()
        val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        val until = today + days * 24L * 60 * 60 * 1000
        val found = events(context, today).filter { it.begin < until }
        val now = System.currentTimeMillis()
        val dayOf = { t: Long -> java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.UK).format(java.util.Date(t)) }
        val todayKey = dayOf(now)
        val list = found.map { Found(it.id, it.title, it.begin, it.allDay, !it.allDay && it.end in 1 until now, if (it.allDay) dayOfAllDay(it.begin) == todayKey else dayOf(it.begin) == todayKey) }
        Report.note(
            "calendar for the Kue card: " + found.size + " events today and tomorrow (" + list.count { it.today } + " today). Calendars on the phone: " +
                calendars(context).joinToString("; ") { c ->
                    c.account + " › " + c.name + (if (c.id.toString() in Phone.hiddenCalendars) " (off in KuePhone)" else "") +
                        (if (!c.syncs) " (not syncing)" else "") + (if (!c.visible) " (hidden in Calendar)" else "") +
                        (if (!calendarOn(c)) " (left out)" else "")
                }.ifEmpty { "none" },
        )
        return list.take(n)
    }

    /**
     * A calendar on the phone: its account (the Google address it belongs to), its name, whether Android shows it and
     * syncs it. KuePhone reads every calendar Android holds, from every account on the phone, unless switched off in
     * Settings › Kue card (Kevin, 10 December 2026: "Is it tied to the correct Google account diary").
     */
    data class Cal(val id: Long, val account: String, val name: String, val visible: Boolean, val syncs: Boolean, val accountType: String = "")

    /**
     * Whether KuePhone reads calendar [c]: not if switched off in KuePhone; otherwise only if the phone has it on (shown
     * in the Calendar app and syncing), unless switched on in KuePhone anyway.
     */
    fun calendarOn(c: Cal): Boolean {
        val id = c.id.toString()
        return id !in Phone.hiddenCalendars && (id in Phone.shownCalendars || (c.visible && c.syncs))
    }

    /**
     * Every calendar on the phone with a switch each, those with entries soonest first (Settings › Kue card, and the
     * card's own hold menu: Kevin, 11 December 2026, "better to have the option to show or not there").
     */
    @Composable
    fun CalendarChoices(look: KueSettings.Look) {
        val context = LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val cals by produceState(emptyList<Cal>(), Nav.resumes) { value = withContext(Dispatchers.IO) { calendars(context) } }
        var synced by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val counts by produceState(emptyMap<Long, Int>(), Nav.resumes, synced) { value = withContext(Dispatchers.IO) { countsByCalendar(context) } }
        val month by produceState(emptyMap<Long, Int>(), Nav.resumes, synced) { value = withContext(Dispatchers.IO) { countsByCalendar(context, 30) } }
        if (cals.isEmpty()) {
            KueSettings.Note(if (calendarAllowed(context)) "No calendars on this phone. Add your Google account's calendar in the phone's Settings › Accounts." else "Calendar not allowed yet: allow it on the feed.", look)
            return
        }
        KueSettings.GroupLabel("Calendars it reads", look)
        KueSettings.Note("A calendar hidden or not syncing on the phone is left out unless you switch it on here.", look)
        // Asks the phone to fetch every account's calendar now; the counts look again a few seconds later.
        Sheets.LinkRow("Ask the phone to sync calendars now", picture = { KueSettings.Icon(KueSettings.Icons.SORT, 22.dp, K.KueBlue) }) {
            val n = syncNow(context)
            Ui.say("Asked $n accounts to sync. The counts look again in 10 seconds.")
            scope.launch { kotlinx.coroutines.delay(10_000); synced++ }
        }
        for (c in cals.sortedWith(compareByDescending<Cal> { counts[it.id] ?: 0 }.thenByDescending { month[it.id] ?: 0 })) KueSettings.Toggle(
            c.name.ifEmpty { "Calendar" },
            c.account + " · " + (counts[c.id] ?: 0) + " today and tomorrow, " + (month[c.id] ?: 0) + " in 30 days" +
                (if (!c.syncs) " · not syncing to this phone" else "") + (if (!c.visible) " · hidden in the Calendar app" else "") +
                (if (accountSyncs(c.account, c.accountType) == false) " · this account's calendar sync is off in the phone's Settings › Accounts" else ""),
            calendarOn(c), look,
        ) { on -> Phone.chooseCalendarShown(c.id, on) }
    }

    fun calendars(context: Context): List<Cal> = if (!calendarAllowed(context)) emptyList() else runCatching {
        val out = ArrayList<Cal>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.VISIBLE, CalendarContract.Calendars.SYNC_EVENTS, CalendarContract.Calendars.ACCOUNT_TYPE),
            null, null, CalendarContract.Calendars.ACCOUNT_NAME + " ASC",
        )?.use { c -> while (c.moveToNext()) out += Cal(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getInt(3) == 1, c.getInt(4) == 1, c.getString(5) ?: "") }
        out
    }.getOrElse { Report.note("calendars: " + it.message); emptyList() }

    /**
     * Counts each change to the phone's calendar store (an entry or calendar added, changed or removed, a sync), so the
     * Kue card and the feed read it again at once (Kevin, 11 December 2026: a calendar "DELETED, NEED TO REFRESH").
     */
    var calendarChanges by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    private var watching = false

    /** Starts watching the phone's calendar store, once (when calendar reading is allowed). */
    fun watchCalendar(context: Context) {
        if (watching || !calendarAllowed(context)) return
        runCatching {
            context.applicationContext.contentResolver.registerContentObserver(
                CalendarContract.CONTENT_URI, true,
                object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) { calendarChanges++ }
                },
            )
            watching = true
        }.onFailure { Report.note("calendar watch: " + it.message) }
    }

    /**
     * Reads the calendar again now and asks every account on the phone to bring its calendar up to date (the agenda's
     * refresh; Kevin, 12 December 2026: "agenda is not refreshing for new entries").
     */
    fun refreshCalendar(context: Context) {
        runCatching {
            val extras = android.os.Bundle().apply {
                putBoolean(android.content.ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(android.content.ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            // The accounts the phone's calendars belong to (read from the calendars themselves).
            for (c in calendars(context).filter { it.accountType.isNotEmpty() }.distinctBy { it.account + "|" + it.accountType }) {
                android.content.ContentResolver.requestSync(android.accounts.Account(c.account, c.accountType), CalendarContract.AUTHORITY, extras)
            }
        }.onFailure { Report.note("calendar sync ask: " + it.message) }
        calendarChanges++
        Ui.say("Agenda read again")
    }

    /** Why the calendar last couldn't be read ("" when it could), shown on the Kue card. */
    var calendarProblem by androidx.compose.runtime.mutableStateOf("")
        private set

    /**
     * Whether the phone syncs this account's calendar by itself: null when it can't be told. Kevin's card read 37
     * calendars and found no entry today, while Google Calendar showed "Test entry" (10 December 2026): an account whose
     * calendar sync is off on the phone never hands its entries to other apps.
     */
    fun accountSyncs(name: String, type: String): Boolean? = runCatching {
        android.content.ContentResolver.getMasterSyncAutomatically() &&
            android.content.ContentResolver.getSyncAutomatically(android.accounts.Account(name, type), CalendarContract.AUTHORITY)
    }.getOrNull()

    /** Asks the phone to sync every account's calendar now. Gives back how many accounts were asked. */
    fun syncNow(context: Context): Int {
        val accounts = calendars(context).filter { it.accountType.isNotEmpty() && it.accountType != CalendarContract.ACCOUNT_TYPE_LOCAL }.map { it.account to it.accountType }.distinct()
        for ((name, type) in accounts) runCatching {
            android.content.ContentResolver.requestSync(
                android.accounts.Account(name, type), CalendarContract.AUTHORITY,
                android.os.Bundle().apply { putBoolean(android.content.ContentResolver.SYNC_EXTRAS_MANUAL, true); putBoolean(android.content.ContentResolver.SYNC_EXTRAS_EXPEDITED, true) },
            )
        }.onFailure { Report.note("calendar sync ask: " + it.message) }
        Report.note("asked " + accounts.size + " accounts to sync their calendars")
        return accounts.size
    }

    /** How many entries each calendar (Android's number) has from the start of today for [days] days, all of them. */
    fun countsByCalendar(context: Context, days: Int = 2): Map<Long, Int> = if (!calendarAllowed(context)) emptyMap() else runCatching {
        val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, today)
        ContentUris.appendId(b, today + days * 24L * 60 * 60 * 1000)
        val out = HashMap<Long, Int>()
        context.contentResolver.query(b.build(), arrayOf(CalendarContract.Instances.CALENDAR_ID), null, null, null)?.use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = (out[c.getLong(0)] ?: 0) + 1
        }
        out
    }.getOrElse { calendarProblem = it.message ?: it.toString(); emptyMap() }

    /** An all-day event's day: Android keeps it at midnight UTC. */
    private fun dayOfAllDay(begin: Long): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.UK).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(begin))

    /** A calendar event found by search. */
    data class Found(val id: Long, val title: String, val begin: Long, val allDay: Boolean = false, val over: Boolean = false, val today: Boolean = false)

    /** Calendar events in the past month and the coming year whose name holds [text] (none without the calendar yes). */
    fun findEvents(context: Context, text: String): List<Found> {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return runCatching {
            val now = System.currentTimeMillis()
            val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(b, now - 30L * 24 * 60 * 60 * 1000)
            ContentUris.appendId(b, now + 365L * 24 * 60 * 60 * 1000)
            val out = ArrayList<Found>()
            context.contentResolver.query(
                b.build(),
                arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN),
                CalendarContract.Instances.TITLE + " LIKE ?", arrayOf("%" + text.trim() + "%"), CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext() && out.size < 12) out += Found(c.getLong(0), c.getString(1) ?: "", c.getLong(2))
            }
            // The next ones first, then the most recent past ones.
            val (coming, past) = out.partition { it.begin >= now }
            (coming + past.reversed()).take(3)
        }.getOrElse { Report.note("calendar search: " + it.message); emptyList() }
    }

    @Composable
    private fun CalendarCard() {
        val context = LocalContext.current
        val allowed = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        LaunchedEffect(allowed) { watchCalendar(context) }
        val events by produceState<List<Event>?>(null, allowed, Nav.resumes, calendarChanges, Phone.hiddenCalendars, Phone.shownCalendars) {
            value = if (!allowed) emptyList() else withContext(Dispatchers.IO) { events(context) }
        }
        Card("Calendar") {
            when {
                !allowed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Words("Show your next week's events here?", 14, K.Soft, modifier = Modifier.weight(1f))
                    Button("Allow") { Host.askCalendar() }
                }
                events == null -> Working("Reading the calendar")
                events!!.isEmpty() -> Words("Nothing in the next 7 days.", 14, K.Soft)
                else -> events!!.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(width = 4.dp, height = 34.dp).clip(RoundedCornerShape(2.dp)).background(K.Accent))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.width(92.dp)) {
                            Words(SimpleDateFormat("EEE d MMM", Locale.UK).format(Date(e.begin)), 12, K.Soft)
                            Words(if (e.allDay) "All day" else SimpleDateFormat("HH:mm", Locale.UK).format(Date(e.begin)), 13)
                        }
                        Column(Modifier.weight(1f)) {
                            Words(e.title, 14)
                            if (e.place.isNotEmpty()) Words(e.place, 12, K.Soft)
                        }
                    }
                }
            }
        }
    }

    private fun events(context: Context, from: Long = System.currentTimeMillis()): List<Event> = runCatching {
        val now = from
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, now)
        ContentUris.appendId(b, now + 7L * 24 * 60 * 60 * 1000)
        val out = ArrayList<Event>()
        context.contentResolver.query(
            b.build(),
            arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.END, CalendarContract.Instances.CALENDAR_ID),
            null, null, CalendarContract.Instances.BEGIN + " ASC",
        )?.use { c ->
            // Only calendars that are on (Kevin, 11 December 2026: an old add-in calendar "I don't have active" showed).
            val off = calendars(context).filter { !calendarOn(it) }.map { it.id }.toSet()
            while (c.moveToNext() && out.size < 20) {
                if (c.getLong(6).toString() in Phone.hiddenCalendars || c.getLong(6) in off) continue
                out += Event(c.getLong(0), c.getString(1) ?: "(No title)", c.getLong(2), c.getInt(3) == 1, c.getString(4) ?: "", c.getLong(5))
            }
        }
        calendarProblem = ""
        out
    }.getOrElse { calendarProblem = it.message ?: it.toString(); Report.note("calendar: " + it.message); emptyList() }

    @Composable
    private fun TodoCard() {
        var typed by remember { mutableStateOf("") }
        val add = { if (typed.isNotBlank()) { Phone.chooseTodos(Phone.todos + typed.trim()); typed = "" } }
        Card("To do") {
            for ((i, t) in Phone.todos.withIndex()) androidx.compose.runtime.key(i, t) {
                val done = t.startsWith("1|")
                val words = t.removePrefix("1|")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Checkbox) {
                            Phone.chooseTodos(Phone.todos.toMutableList().also { it[i] = if (done) words else "1|$words" })
                        },
                        contentAlignment = Alignment.Center,
                    ) { KueSettings.Icon(if (done) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 22.dp, if (done) K.Accent else K.Soft) }
                    Words(words, 14, if (done) K.Soft else K.Ink, modifier = Modifier.weight(1f))
                    IconButton(PhoneIcons.CLEAR, "Remove") { Phone.chooseTodos(Phone.todos.filterIndexed { j, _ -> j != i }) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(K.Raised).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (typed.isEmpty()) Words("Add a to do", 14, K.Soft)
                    BasicTextField(
                        value = typed, onValueChange = { typed = it }, singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(KueSettings.Icons.PLUS, "Add") { add() }
            }
        }
    }

    @Composable
    private fun NotesCard() {
        Card("Sticky notes", end = { IconButton(KueSettings.Icons.PLUS, "New note") { Nav.sheet = Sheet.Note(-1) } }) {
            if (Phone.notes.isEmpty()) Words("Tap + to write a note.", 14, K.Soft)
            for ((i, n) in Phone.notes.withIndex()) androidx.compose.runtime.key(i, n) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Accent)
                        .clickable(role = Role.Button) { Nav.sheet = Sheet.Note(i) }.padding(12.dp),
                ) { Words(n, 14, K.Dark) }
            }
        }
    }

    @Composable
    private fun AppsCard(title: String, keys: List<String>) {
        if (keys.isEmpty()) return
        Card(title) {
            Row(Modifier.fillMaxWidth()) {
                for (k in keys) androidx.compose.runtime.key(k) { Home.Cell(AppItem(k), null, 0, labels = true, modifier = Modifier.weight(1f)) }
                repeat(Phone.columns - keys.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    /** The battery: how full, and whether it is charging (blueprint: "charging indicators"). Read each minute. */
    @Composable
    private fun BatteryCard() {
        val context = LocalContext.current
        var tick by remember { mutableStateOf(0) }
        androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); tick++ } }
        val state = remember(tick, Nav.resumes) {
            runCatching {
                val i = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                val level = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
                val status = i?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
                val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL
                val left = if (charging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    context.getSystemService(android.os.BatteryManager::class.java)?.computeChargeTimeRemaining() ?: -1L
                } else -1L
                Triple(if (level >= 0 && scale > 0) level * 100 / scale else -1, charging, left)
            }.getOrDefault(Triple(-1, false, -1L))
        }
        val (pct, charging, left) = state
        if (pct < 0) return
        Card("Battery") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words("$pct%", 26, if (pct <= 15 && !charging) androidx.compose.ui.graphics.Color(0xFFE24B4A) else K.Accent, bold = true)
                Spacer(Modifier.width(12.dp))
                Words(
                    when {
                        charging && pct >= 100 -> "Full"
                        charging && left > 0 -> "Charging · full in " + time(left)
                        charging -> "Charging"
                        else -> "On battery"
                    },
                    14, K.Soft,
                )
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 8.dp, max = 8.dp).clip(RoundedCornerShape(4.dp)).background(K.Raised)) {
                Box(Modifier.fillMaxWidth(pct.coerceIn(1, 100) / 100f).heightIn(min = 8.dp, max = 8.dp).clip(RoundedCornerShape(4.dp)).background(if (charging) K.KueBlue else K.Accent))
            }
        }
    }

    /** Countdowns to dates the person chose, soonest first (blueprint: "countdowns"). */
    @Composable
    private fun CountdownsCard() {
        val context = LocalContext.current
        var naming by remember { mutableStateOf("") }
        var adding by remember { mutableStateOf(false) }
        val today = remember(Nav.resumes) {
            Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        }
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.UK)
        Card("Countdowns", end = { IconButton(KueSettings.Icons.PLUS, "New countdown") { adding = !adding } }) {
            if (Phone.countdowns.isEmpty() && !adding) Words("Tap + to count down to a day: a holiday, a birthday, a match.", 14, K.Soft)
            for (c in Phone.countdowns) androidx.compose.runtime.key(c) {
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
                        16, if (days in 0..7) K.Accent else K.Ink, bold = true,
                    )
                    IconButton(PhoneIcons.CLEAR, "Remove") { Phone.chooseCountdowns(Phone.countdowns - c) }
                }
            }
            if (adding) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(K.Raised).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (naming.isEmpty()) Words("What is it?", 14, K.Soft)
                    BasicTextField(
                        value = naming, onValueChange = { naming = it }, singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button("Pick the day", main = true) {
                    val name = naming.trim().ifEmpty { "Countdown" }
                    val c = Calendar.getInstance()
                    runCatching {
                        android.app.DatePickerDialog(context, { _, y, m, d ->
                            Phone.chooseCountdowns(Phone.countdowns + (String.format(Locale.UK, "%04d-%02d-%02d", y, m + 1, d) + "|" + name))
                            naming = ""
                            adding = false
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                    }
                }
            }
        }
    }

    /** Whether KuePhone may read how long apps were used (the phone's "usage access"). */
    fun usageAllowed(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    @Composable
    private fun ScreenTimeCard() {
        val context = LocalContext.current
        val allowed = remember(Nav.resumes) { usageAllowed(context) }
        val today by produceState<List<Pair<String, Long>>?>(null, allowed, Nav.resumes) {
            value = if (!allowed) emptyList() else withContext(Dispatchers.IO) {
                runCatching {
                    val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                    context.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(start, System.currentTimeMillis())
                        .map { (pkg, u) -> pkg to u.totalTimeInForeground }
                        .filter { it.second > 60_000 && it.first != context.packageName }
                        .sortedByDescending { it.second }
                }.getOrDefault(emptyList())
            }
        }
        Card("Screen time today") {
            val list = today
            when {
                !allowed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Words("See how long you've used your apps today?", 14, K.Soft, modifier = Modifier.weight(1f))
                    Button("Allow") {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        Ui.say("Switch KuePhone on in the list that opens")
                    }
                }
                list == null -> Working("Adding up today")
                list.isEmpty() -> Words("No app used for more than a minute yet today.", 14, K.Soft)
                else -> {
                    Words("Total " + time(list.sumOf { it.second }), 20, K.Accent, bold = true)
                    for ((pkg, ms) in list.take(5)) {
                        val e = Apps.all.firstOrNull { it.pkg == pkg && !it.otherProfile }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (e != null) AppIcon(e.key, 28.dp) else Spacer(Modifier.size(28.dp))
                            Spacer(Modifier.width(10.dp))
                            Words(e?.label ?: pkg, 14, modifier = Modifier.weight(1f))
                            Words(time(ms), 14, K.Soft)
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
