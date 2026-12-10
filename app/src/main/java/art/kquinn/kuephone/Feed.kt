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
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The feed (v1, 10 December 2026): a page to the left of the home screen, like Microsoft Launcher's Glance. Cards in
 * the order the person chose: widgets, the calendar, to do, sticky notes, most used apps, recently opened apps and
 * screen time. Edit feed (top right) switches cards on and off and changes their order.
 */
object Feed {
    val ALL = listOf("widgets", "calendar", "todo", "notes", "frequent", "recent", "screentime")
    val NAMES = mapOf(
        "widgets" to "Widgets", "calendar" to "Calendar", "todo" to "To do", "notes" to "Sticky notes",
        "frequent" to "Most used apps", "recent" to "Recently opened", "screentime" to "Screen time",
    )

    /** Widget key for "put this widget on the feed". */
    const val KEY = "#feed"

    @Composable
    fun Page() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words("Your feed", 22, bold = true)
                    Words(SimpleDateFormat("EEEE d MMMM", Locale.UK).format(Date()), 14, K.Soft)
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

    private data class Event(val id: Long, val title: String, val begin: Long, val allDay: Boolean, val place: String)

    @Composable
    private fun CalendarCard() {
        val context = LocalContext.current
        val allowed = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val events by produceState<List<Event>?>(null, allowed, Nav.resumes) {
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

    private fun events(context: Context): List<Event> = runCatching {
        val now = System.currentTimeMillis()
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, now)
        ContentUris.appendId(b, now + 7L * 24 * 60 * 60 * 1000)
        val out = ArrayList<Event>()
        context.contentResolver.query(
            b.build(),
            arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION),
            null, null, CalendarContract.Instances.BEGIN + " ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 8) {
                out += Event(c.getLong(0), c.getString(1) ?: "(No title)", c.getLong(2), c.getInt(3) == 1, c.getString(4) ?: "")
            }
        }
        out
    }.getOrElse { Report.note("calendar: " + it.message); emptyList() }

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
