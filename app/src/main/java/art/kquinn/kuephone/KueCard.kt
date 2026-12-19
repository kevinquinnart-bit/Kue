package art.kquinn.kuephone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * The Kue card (v75, 19 December 2026: Now playing, and panels from the other Kue apps; v74, 19 December 2026: Search, Camera and Settings each a panel of their own; v73, 19 December 2026: a reset on the panel being sized; a tap outside it finishes; v72, 19 December 2026: any panel on a page on its own ([Standalone]); v71, 19 December 2026: hold a panel to size it by hand: handles for width and height, pinch for size, drag
 * to move, ✕ to take off; widths in quarters of a line; v70, 19 December 2026: hold a panel for its own menu; panels that don't fit scroll, never cut, and the
 * growing one takes only the spare room; v69, 19 December 2026: each panel its own piece, in the order, box, width, height and size chosen in
 * Settings › Kue card › Panels, the card as it was to start; v68, 19 December 2026: each health reading opens the data behind it, in KueHealth when it is on the phone;
 * v67, 18 December 2026, 15:51: an app held on the middle of a folder in the rows goes in it; v66, 18 December
 * 2026, 15:23: while one is dragged along the rows, the others move along to make room;
 * v65, 18 December 2026: A to Z follows a new name; v64, 16 December 2026, 23:19: one dragged to a row's first or last place is put there and shown; v63, 16 December 2026, 22:45: the rows sort themselves, the most used first to start, and each holds any
 * number; a new app has its own icon first in the last row until it is opened; v62, 16 December 2026, 02:43, to Kevin's two pictures: each health reading in its own pill; Search, Camera
 * and Settings in one bar with lines between; v61, 16 December 2026: the weather on its own at the top; the time, date, health and diary together in one
 * panel under it; a Most used folder first in the apps; v60, 14 December 2026, 01:01: health numbers turn amber or red outside normal ranges, steps yellow at
 * the goal; v59, 14 December 2026, 00:43: Settings offers the phone's settings and KuePhone's; v58, 14 December 2026, 00:04: the solid trainer for steps; v57, 13 December 2026, 23:44: a tilted trainer for steps, drawn from Kevin's picture; v56, 13 December 2026, 18:56: more room above each row of apps for the badges; v55, 13 December 2026, 18:39: the "Playing" line taken off the card; v54, 13 December 2026, 17:49: a health reading too wide for its quarter steps down in size instead of
 * being cut; v53, 13 December 2026, 17:08: the card fills down to the dock, the apps panel at its foot and the time
 * panel taking the rest of the height, its contents centred; v52, 13 December 2026, 16:04: more room above each row of apps for the badges now further out; v51, 13 December 2026, 00:45: the place name gets the room in the heading, not cut to "Wh…"; v50, 13 December 2026, 00:38: the health square less bunched: each reading centred in its quarter, more
 * room above and below; v49, 13 December 2026, 00:32: the diary's heading is the weather's place, swiped sideways through the
 * saved places; places saved and taken off in the weather's place page; v48, 13 December 2026, 00:27: Search opens a web and AI search first; v47, 13 December 2026, 00:17: the weather and agenda panels become one Diary panel (each day's weather
 * and appointments, tap a day to see it), with search and the camera on their own labelled line under it; v46, 12 December 2026, 23:38: a row of apps slides along while something is dragged near its ends, so
 * it can go first or last; v45, 12 December 2026, 23:21: each panel its own switch, kept with the home screen (so per profile);
 * the quick-dial panel for the Simple profile; the clock bigger when the health square is off; v44, 12 December 2026, 23:15: the rows of apps in a panel with the same edge as the three above, and
 * their ends fade where more of a row is off to that side; v43, 12 December 2026, 23:01: the alarm clock and its time are given their room first and the time
 * shrinks to what is left, so the alarm time can never be cut; v42, 12 December 2026, 21:38: the alarm's time has its own set room beside the time so it shows whole;
 * v41, 12 December 2026, 21:14: the panels are a fixed height and don't scroll unless the agenda is opened
 * out; a little less room round each so they fit; the date sized to fit; v40, 12 December 2026, 17:35: the time's room worked out from the screen's width, not measured (the
 * measuring kind can't sit in a row that sizes to its tallest part, and KuePhone stopped at start); v39, 12 December 2026, 17:28: Kevin's shelf spec: the app rows sit on their own lighter shelf with a
 * soft top edge, and a fade at the foot of the panels while more of them is below; v38, 12 December 2026, 17:23: time, date and alarm size themselves to the room left so nothing is cut;
 * the health square a set width that fits "3h 54"; v37, 12 December 2026, 17:11: Kevin's mock-up: three rounded panels with a Kue-blue edge (time and
 * health, weather, agenda), the apps under them on the page; v36, 12 December 2026, 16:47: the health square at the top right, four readings from Health Connect
 * (watch included); v35, 12 December 2026, 16:44: search and camera moved under the agenda's refresh, in a column under
 * the steps behind the same divider; v34, 12 December 2026, 15:15: footprint back for steps; the next alarm's time under the alarm clock,
 * both in Kue yellow while an alarm is set; search and camera icons at the top left in place of the full-width search bar; v33, 12 December 2026, 14:54: steps level with the time, an alarm clock beside the time, a drawn
 * trainer, the agenda shows only as many as fit with "+N more" always in view; v32, 12 December 2026, 14:17: agenda never cut (top part scrolls if it must); rows five across at
 * the dock's size, one-line names, closer; trainer for steps. v31, 12 December 2026, 14:01: time and date centred with steps in the top right (Health Connect
 * first); the 5 days across under the time; agenda with a refresh; search bar under the agenda above the rows; v30, 12 December 2026: the camera at the end of the search bar in the card; v29, 12 December 2026: steps and camera left out for now, time on one line, "Weather outlook" heading
 * with a drawn icon; v28, 12 December 2026: agenda under a line across, full width; steps and camera beside the time;
 * picture for now by the outlook heading; the search bar inside the card at its foot. v27: Kevin's layout - time, date and agenda left, Kue divider, 5 day outlook right,
 * fixed height; v26, 12 December 2026: steps say "No steps yet today" when the counter has sent nothing; footprint
 * drawn bigger; v25: week sheet rows without boxes; v24, 11 December 2026: all the weather in the top right, 7 days behind the drop-down, calendar under the
 * date, drawn pictures instead of emoji, rows back to the start on leaving; v23: square edge to edge when it runs its page; v22: no edge line; status line only when the phone's own bar is off; one long row of apps
 * while the player strip shows. v21: most used first in its rows; calendar read again as soon as it changes; v19 10 December 2026; Kevin: "make our own widget with what I like, local weather, date, time, calendar,
 * maybe steps", then "location of phone, maybe an override to pick"). KuePhone draws it itself, so it sits on a page,
 * the feed or the dock like any widget: hold to move it, Resize to size it. Taller, it shows more:
 * time and date and the weather; then the next events; then steps and the extras chosen in Settings.
 * Weather: the Met Office's own models (the source BBC Weather uses since its Met Office partnership), through
 * Open-Meteo (free, no key); Open-Meteo's usual mix if the Met Office answer can't be read. Credited on the card.
 */
object KueCard {
    /** Its number among the widgets: below any number Android gives a real widget. */
    const val ID = -100

    /** Tall enough for everything it shows. */
    /** The height it starts at; it then fits itself to what it shows. */
    const val FULL_DP = 300

    /** The panel the finger last went down on in the card (null: between panels), so a hold opens that panel's menu. */
    var pressedPanel: String? = null

    /** Marks the panel under the finger as it goes down, without taking the touch (see [pressedPanel]). */
    private fun Modifier.panelPress(key: String): Modifier = pointerInput(key) {
        awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial); pressedPanel = key }
    }

    /** Set once (MainActivity): the apps on the card's page go into its rows when it is next drawn. */
    var fillPending by mutableStateOf(false)

    /** Set once (MainActivity): the card goes back to the first page with that page's apps in it. */
    var homePending by mutableStateOf(false)

    /** Where the weather last came from, for the credit line. */
    var source by mutableStateOf("Open-Meteo")
        private set

    /**
     * A new app or shortcut on the home screen (installed, or sent by Chrome's "Add to home screen" or "Install app"):
     * into the Kue card's rows when the card holds apps, so it is on page 1 where it is seen (Kevin, 10 December 2026:
     * "the install app and shortcut from web goes to the phone launcher"); else the first free place. One in a folder
     * stays in it too. First in the second row, where it is seen; rows that sort themselves show it there anyway.
     */
    fun addNew(l: Layout, key: String): Layout {
        if (l.hasIcon(key)) return l
        val item = AppItem(key)
        if (!holdsApps(l)) return l.addApp(key)
        return l.intoCard(item.id, item, before = l.cardItems.getOrNull(l.cardSplit.coerceAtLeast(0)))
    }

    /** Whether the card is on a home page with apps in it. */
    fun holdsApps(l: Layout = Store.layout): Boolean = Phone.cardApps && l.widgets.any { it.widgetId == ID && it.page >= 0 }

    /** The one just let go in the rows: its row slides so it is seen where it was put. */
    var reveal by mutableStateOf<String?>(null)

    /** The one being dragged along the rows and the place the others have made for it; null when none is. */
    var moving by mutableStateOf<CardMove?>(null)

    /** The folder in the rows that takes the app being dragged if it is let go now (outlined in yellow); null when none. */
    var into by mutableStateOf<String?>(null)

    /** The row the finger came over last, and when. */
    private var cameOver: Pair<Int, Long>? = null

    /** How long an app waits over the other row before that row makes room, so a folder there can be reached first. */
    private const val SETTLE_MS = 300L

    /** Nothing is being dragged along the rows (any more). */
    fun stopMoving() { moving = null; into = null; cameOver = null }

    /** Each row's sliding state (0 the first), and how many places at its start aren't apps (the Most used folder). */
    private val sliding = HashMap<Int, Pair<androidx.compose.foundation.lazy.LazyListState, Int>>()

    /** What one place in a row shows: the app itself; the one being dragged, gone to the other row; or its place there. */
    private enum class Place { HERE, AWAY, GAP }
    private const val GAP = "gap:"

    /**
     * The finger holding [id] is over row [row], [x] from its left edge: it gets the place there and the others move
     * along. An [app] held on the middle of a folder is going in it, so that folder keeps still. Goes by where each
     * place in the row ends up, not by icons still on their way there.
     */
    fun makeRoom(id: String, row: Int, x: Float, app: Boolean, letGo: Boolean = false) {
        val (state, lead) = sliding[row] ?: return
        val clock = android.os.SystemClock.uptimeMillis()
        if (cameOver?.first != row) cameOver = row to clock
        val from = shownRows.indexOfFirst { id in it }
        val rest = shownRows.getOrNull(row)?.filter { it != id } ?: return
        if (from < 0) return
        val was = moving?.takeIf { it.id == id } ?: CardMove(id, from, shownRows[from].indexOf(id))
        val info = state.layoutInfo
        val seen = info.visibleItemsInfo.filter { it.size > 0 && it.offset < info.viewportEndOffset && it.offset + it.size > info.viewportStartOffset }
        if (seen.isEmpty()) { if (rest.isEmpty() && was.row != row) moving = CardMove(id, row, 0); return }
        // The row hasn't been laid out since the last move yet: looked at again in a moment.
        val now = was.index.takeIf { was.row == row }
        val at = seen.firstOrNull { it.key == id || it.key == GAP + id }?.index?.minus(lead)
        if (now != null && at != null && at != now || now == null && at != null) return
        val inside = x.coerceIn(info.viewportStartOffset + 1f, info.viewportEndOffset - 1f)
        val under = seen.firstOrNull { inside >= it.offset && inside < it.offset + it.size }
        val key = under?.key
        val wait = app && now == null && !letGo && clock - (cameOver?.second ?: 0L) < SETTLE_MS
        // At the very end of a row with more to come, the row slides on and no folder going by takes the app.
        val slides = under != null && (state.canScrollForward && inside > info.viewportEndOffset - under.size * CardMove.SIDE ||
            state.canScrollBackward && inside < info.viewportStartOffset + under.size * CardMove.SIDE)
        if (app && !slides && key is String && Store.layout.item(key) is FolderItem) {
            val (beside, takes) = CardMove.byFolder(rest, key, now, (inside - under.offset) / under.size)
            into = if (takes) key else null
            if (wait) return
            move(was, beside?.let { CardMove(id, row, it) } ?: was)
            return
        }
        into = null
        if (wait) return
        val place = when (key) {
            null -> if (inside < seen.first().offset) 0 else rest.size
            id, GAP + id -> now ?: return
            "most-used" -> 0
            else -> CardMove.place(rest, key as String, now) ?: return
        }
        move(was, CardMove(id, row, place))
    }

    private fun move(was: CardMove, next: CardMove) {
        if (next == was) { if (moving == null) moving = was; return }
        // The rows stay where they are slid to: left alone, a row follows its first icon when that one moves.
        for ((s, _) in sliding.values) s.requestScrollToItem(s.firstVisibleItemIndex, s.firstVisibleItemScrollOffset)
        moving = next
    }

    /** The card's rows as they show now, by id: what "My own order" starts from when something is moved by hand. */
    var shownRows: List<List<String>> = emptyList()
        private set

    /** Where the app or shortcut [key] ended up, in words, for the notice and the report. */
    fun whereIs(key: String): String {
        val id = AppItem(key).id
        val l = Store.layout
        return when {
            id in l.cardItems -> "in the Kue card"
            l.spots[id] != null -> "on page " + (l.spots[id]!!.page + 1)
            l.contains(key) -> "on your KuePhone home screen"
            else -> "not on the home screen"
        }
    }

    /** Where a widget on [page] is, in words. */
    fun where(page: Int): String = when (page) {
        Layout.FEED_PAGE -> "on the feed"
        Layout.DOCK_PAGE -> "in the dock"
        else -> "on page " + (page + 1)
    }

    // ---- Weather ------------------------------------------------------------------------------------------------

    var weather by mutableStateOf<Forecast.Weather?>(null)
        private set
    var weatherProblem by mutableStateOf("")
        private set

    fun describe(code: Int, day: Boolean = true) = Forecast.describe(code, day)
    private fun read(json: String, place: String, nowHour: String, at: Long) = Forecast.read(json, place, nowHour, at)

    /** Places matching [name] from Open-Meteo's place search: (shown name, latitude, longitude). */
    fun searchPlaces(name: String): List<Triple<String, Double, Double>> = runCatching {
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&format=json&name=" + android.net.Uri.encode(name.trim())
        val body = Net.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body.string() }
        val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
        (0 until a.length()).map { i ->
            val r = a.getJSONObject(i)
            // The county (admin2) tells the two Whetstones apart: Greater London and Leicestershire (seen 10 Dec 2026).
            val area = r.optString("admin2").ifEmpty { r.optString("admin1") }.ifEmpty { null }
            Triple(listOfNotNull(r.optString("name"), area, r.optString("country").ifEmpty { null }).joinToString(", "), r.getDouble("latitude"), r.getDouble("longitude"))
        }
    }.getOrElse { Report.note("place search: " + it.message); emptyList() }

    /** Where the weather is for: the place picked, or the phone's last known place (null when neither). */
    private fun where(context: Context): Triple<String, Double, Double>? {
        Phone.weatherPlace.split('|').takeIf { it.size == 3 }?.let { p ->
            val lat = p[1].toDoubleOrNull()
            val lon = p[2].toDoubleOrNull()
            if (lat != null && lon != null) return Triple(p[0], lat, lon)
        }
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val fix = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } ?: return null
        // The place's name: the most local name the phone's lookup gives. Kevin's card showed "Here" (10 December 2026),
        // so neither district nor town came back; which names do come back goes in the report.
        val name = runCatching {
            @Suppress("DEPRECATION")
            val a = android.location.Geocoder(context, Locale.UK).getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull()
            Report.note(
                "weather place names: " + (if (a == null) "none came back" else listOf(
                    "district" to a.subLocality, "town" to a.locality, "area" to a.subAdminArea, "county" to a.adminArea, "postcode" to a.postalCode,
                ).joinToString(", ") { (k, v) -> k + (if (v.isNullOrBlank()) " no" else " yes") }),
            )
            a?.subLocality ?: a?.locality ?: a?.subAdminArea ?: a?.postalCode?.substringBefore(' ')
        }.getOrNull() ?: "Here"
        return Triple(name, fix.latitude, fix.longitude)
    }

    /** Each place's weather as last fetched, so swiping between places shows it straight away. */
    private val byPlace = java.util.concurrent.ConcurrentHashMap<String, Forecast.Weather>()

    /** Every place the card can show: where the phone is (""), then the saved ones. */
    private val allPlaces: List<String> get() = listOf("") + Phone.weatherPlaces

    /** Shows the weather for place [p] (one of [allPlaces]); what is kept for it shows straight away. */
    fun showPlace(p: String) {
        Phone.chooseWeatherPlace(p)
        weather = byPlace[p]
    }

    /** Fetches the weather when it is older than half an hour (or [now] asks). Call off the main thread. */
    fun refresh(context: Context, now: Boolean = false) {
        // Which place this fetch is for: a swipe to another place meanwhile doesn't get this one's weather.
        val key = Phone.weatherPlace
        val have = weather
        if (!now && have != null && System.currentTimeMillis() - have.at < 30 * 60 * 1000L) return
        val place = where(context)
        if (place == null) {
            weatherProblem = if (Phone.weatherPlace.isEmpty()) "Allow location, or pick a place" else "Couldn't read the place"
            return
        }
        runCatching {
            val base = "https://api.open-meteo.com/v1/forecast?latitude=" + place.second + "&longitude=" + place.third +
                "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,precipitation_probability,is_day,wind_speed_10m,wind_direction_10m&wind_speed_unit=mph" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max&timezone=auto&forecast_days=7"
            val hour = SimpleDateFormat("yyyy-MM-dd'T'HH:00", Locale.UK).format(Date())
            fun get(url: String) = runCatching { Net.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body.string() } }.getOrNull()
            // The Met Office first (Kevin, 10 December 2026: hour by hour "like the BBC app"); if its answer can't be read,
            // Open-Meteo's usual mix.
            var body = get("$base&models=ukmo_seamless")
            var w = body?.let { read(it, place.first, hour, System.currentTimeMillis()) }
            var from = "Met Office via Open-Meteo"
            if (w == null || w.hours.isEmpty()) {
                Report.note("weather: the Met Office answer couldn't be read; using Open-Meteo's usual mix")
                body = get(base)
                w = body?.let { read(it, place.first, hour, System.currentTimeMillis()) }
                from = "Open-Meteo"
            }
            if (w != null && body != null) {
                byPlace[key] = w
                if (Phone.weatherPlace != key) return
                weather = w
                source = from
                weatherProblem = ""
                context.getSharedPreferences("kuecard", Context.MODE_PRIVATE).edit().putString("w", body).putString("wp", place.first).putString("ws", from).apply()
            } else weatherProblem = "No weather: check the internet"
        }.onFailure { weatherProblem = "No weather: check the internet"; Report.note("weather: " + it.message) }
    }

    /** The last weather kept, shown straight away while a newer one is fetched. */
    fun restore(context: Context) {
        if (weather != null) return
        val p = context.getSharedPreferences("kuecard", Context.MODE_PRIVATE)
        val body = p.getString("w", null) ?: return
        source = p.getString("ws", null) ?: "Open-Meteo"
        weather = read(body, p.getString("wp", "") ?: "", SimpleDateFormat("yyyy-MM-dd'T'HH:00", Locale.UK).format(Date()), 0L)
    }

    // ---- Steps --------------------------------------------------------------------------------------------------

    /** Whether the phone has a step counter inside it. */
    fun hasStepCounter(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun stepsAllowed(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /**
     * Steps today. The phone's counter counts from when it was last switched on; KuePhone keeps the count it saw at the
     * start of each day (the last count from the day before), so today's steps are the difference. Null when it can't
     * be read. Call off the main thread.
     */
    suspend fun stepsToday(context: Context): Int? {
        if (!hasStepCounter(context) || !stepsAllowed(context)) return null
        val sm = context.getSystemService(SensorManager::class.java) ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        val count = withTimeoutOrNull(4000) {
            suspendCancellableCoroutine<Float> { c ->
                val l = object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) { sm.unregisterListener(this); if (c.isActive) c.resume(e.values[0]) }
                    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                }
                sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                c.invokeOnCancellation { sm.unregisterListener(l) }
            }
        } ?: return null
        return countToday(context, count)
    }

    /** Today's steps as last worked out (null when nothing has been read today). */
    fun savedToday(context: Context): Int? {
        val p = context.getSharedPreferences("kuecard", Context.MODE_PRIVATE)
        if (p.getString("stepsDay", "") != SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date())) return null
        val last = p.getFloat("stepsLast", -1f)
        val base = p.getFloat("stepsBase", -1f)
        return if (last < 0f || base < 0f) null else (last - base).toInt().coerceAtLeast(0)
    }

    /** Today's steps from the counter's reading [count] (see [stepsToday]); keeps the day's starting count. */
    fun countToday(context: Context, count: Float): Int {
        val p = context.getSharedPreferences("kuecard", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date())
        val last = p.getFloat("stepsLast", -1f)
        var base = p.getFloat("stepsBase", -1f)
        if (p.getString("stepsDay", "") != today || base < 0f || count < base) {
            // A new day: counted from the last count seen yesterday (or now, the first time; or after a restart, 0).
            base = when {
                count < base || (last >= 0f && count < last) -> 0f
                last >= 0f && p.getString("stepsDay", "") != today -> last
                else -> count
            }
            p.edit().putString("stepsDay", today).putFloat("stepsBase", base).apply()
        }
        p.edit().putFloat("stepsLast", count).apply()
        return (count - base).toInt().coerceAtLeast(0)
    }

    // ---- The card -----------------------------------------------------------------------------------------------

    /** Steps are back (Kevin, 12 December 2026, 14:01: "put steps back in ... in the newly created top right"). */
    const val SHOW_STEPS = true
    /** The camera is at the end of the search bar in the card, so its own card switch stays hidden. */
    const val SHOW_CAMERA = false

    /** Today's steps came from Health Connect (the day's true total), not the phone's counter. */
    private var stepsFromHealth by mutableStateOf(false)

    /**
     * The day's steps in the card's top right: the ring, the count, and where it comes from. Tap: allow Health Connect if
     * it isn't allowed yet, otherwise the steps behind it (KueHealth's steps page, or the week here: [Health.show]).
     */
    @Composable
    private fun StepsCorner(steps: Int?, context: Context) {
        // Level with the time and date beside it (Kevin, 12 December 2026, 14:51: "LEVEL"): the ring is the height of
        // the time, and the count is one line, the height of the date.
        Column(
            Modifier.width(SIDE).clip(RoundedCornerShape(12.dp)).cardTap("Steps") {
                when {
                    Steps.available(context) && !stepsFromHealth -> Host.askSteps()
                    stepsFromHealth -> Health.show(context, "steps")
                    else -> Steps.open(context)
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(TIME_LINE), contentAlignment = Alignment.Center) { StepsRing(steps, Modifier.size(TIME_LINE)) }
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = K.Ink, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) {
                        append(if (steps == null) "0" else "%,d".format(Locale.UK, steps))
                    }
                    withStyle(androidx.compose.ui.text.SpanStyle(color = K.Soft, fontSize = 12.sp)) {
                        append(
                            when {
                                stepsFromHealth -> " steps"
                                Steps.available(context) -> " tap to allow"
                                else -> " steps"
                            },
                        )
                    }
                },
                fontSize = 16.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false,
            )
        }
    }

    /**
     * The health square (Kevin, 12 December 2026, 16:47, with his watch's list): the four picked readings two by two,
     * each in its own pill (Kevin's picture, 16 December 2026): a drawn icon on a round of its colour, the number, and its
     * unit under it. Each pill is its own tap (19 December 2026): allow what isn't allowed yet, otherwise the data behind
     * that reading ([Health.show]).
     */
    @Composable
    private fun HealthSquare(steps: Int?, values: Map<String, String?>, ok: Boolean, context: Context) {
        val tap = { k: Health.Kind -> if (!ok && Steps.available(context)) Host.askSteps() else Health.show(context, k.key) }
        Column(Modifier.fillMaxWidth()) {
            for ((r, row) in Health.chosen.take(4).chunked(2).withIndex()) {
                if (r > 0) Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (k in row) {
                        val value = if (k.key == "steps") steps?.let { if (it > 9_999) String.format(Locale.UK, "%.1fk", it / 1000.0) else "%,d".format(Locale.UK, it) } else values[k.key]
                        HealthCell(k, value, Modifier.weight(1f).clip(RoundedCornerShape(50)).cardTap(k.name) { tap(k) }, healthInk(k.key, value, steps))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (!ok && Steps.available(context)) Text("Tap to allow", color = K.Soft, fontSize = 10.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false, modifier = Modifier.cardTap("Allow health readings") { Host.askSteps() })
        }
    }

    /** Amber: worth a look. Red: well outside normal. */
    private val AMBER = androidx.compose.ui.graphics.Color(0xFFFFA62B)
    private val RED = androidx.compose.ui.graphics.Color(0xFFF0505A)

    /**
     * The colour of a health number (Kevin, 14 December 2026, 01:01, "yes" to): heart rate normal 50 to 100, amber outside,
     * red below 40 or above 130; blood oxygen normal from 95%, amber 92 to 94, red below 92; sleep amber under 6 hours;
     * steps Kue yellow once the day's goal is reached; calories never coloured. Only the number changes, never the icon.
     */
    private fun healthInk(key: String, value: String?, steps: Int?): androidx.compose.ui.graphics.Color {
        val ink = K.Ink
        return when (key) {
            "heart" -> value?.toIntOrNull()?.let { if (it < 40 || it > 130) RED else if (it < 50 || it > 100) AMBER else ink } ?: ink
            "oxygen" -> value?.removeSuffix("%")?.toIntOrNull()?.let { if (it < 92) RED else if (it < 95) AMBER else ink } ?: ink
            "sleep" -> value?.let { v ->
                val h = v.substringBefore('h').trim().toIntOrNull() ?: return ink
                val m = v.substringAfter('h', "0").trim().toIntOrNull() ?: 0
                if (h * 60 + m < 360) AMBER else ink
            } ?: ink
            "steps" -> if (steps != null && steps >= Phone.stepGoal) K.Accent else ink
            else -> ink
        }
    }

    /** A pill: fully round ends, a shade lighter than its panel, its edge a Kue-blue line brighter at the top. */
    private fun Modifier.pill(): Modifier {
        val shape = RoundedCornerShape(50)
        return clip(shape)
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(K.Panel, K.Raised.copy(alpha = 0.55f).compositeOver(K.Panel))))
            .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(K.KueBlue.copy(alpha = 0.6f), K.KueBlue.copy(alpha = 0.18f))), shape)
    }

    @Composable
    private fun HealthCell(k: Health.Kind, value: String?, modifier: Modifier, ink: androidx.compose.ui.graphics.Color = K.Ink) {
        Row(modifier.pill().padding(start = 4.dp, end = 5.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape).background(k.colour.copy(alpha = 0.28f)), contentAlignment = Alignment.Center) {
                if (k.key == "steps") WeatherPics.Footprints(19.dp, k.colour) else KueSettings.Icon(k.icon, 17.dp, k.colour, 2.2f, filled = k.filled)
            }
            Spacer(Modifier.width(5.dp))
            Column(Modifier.weight(1f)) {
                // Never cut (Kevin, 13 December 2026, 17:49: "10,000 steps or more ... don't want it truncated"): over
                // 9,999 steps it reads "10.2k", and anything still too wide for its quarter steps down in size until it fits.
                var fit by remember(value) { mutableFloatStateOf(1f) }
                Text(
                    value ?: "-", color = ink, fontSize = (14f * fit).sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 1, softWrap = false, lineHeight = 18.sp,
                    onTextLayout = { if (it.didOverflowWidth && fit > 0.6f) fit -= 0.05f },
                )
                var unitFit by remember(k.unit) { mutableFloatStateOf(1f) }
                Text(
                    k.unit, color = K.Soft, fontSize = (11f * unitFit).sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false, lineHeight = 13.sp,
                    onTextLayout = { if (it.didOverflowWidth && unitFit > 0.6f) unitFit -= 0.05f },
                )
            }
        }
    }

    /** The right-hand column's width: the steps above, refresh, search and the camera beside the agenda; the same, so the
     * two dividers make one line. */
    private val SIDE = 124.dp

    /** The health square's width: room for four readings such as "3h 54" and "12.3k" without cutting them. */
    private val HEALTH_W = 160.dp

    /** The height of the time's line; the steps ring matches it so the two sit level. */
    private val TIME_LINE = 52.dp

    /** The alarm's set room beside the time: wide enough for "07:30" and "Mon". */
    private val ALARM_W = 36.dp

    /** An alarm clock, drawn in lines (Kevin, 12 December 2026, 14:51: "ALARM", drawn beside the time). */
    private const val ALARM = "M12 20.5a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM12 10v3.5l2.5 1.5M3.5 6.5l3-2.5M20.5 6.5l-3-2.5M7.5 19l-1.5 2M16.5 19l1.5 2"


    /** Whether the card's panel [name] shows on this home screen (each a switch in Settings › Kue card). */
    fun on(name: String): Boolean = name in Store.layout.panels

    /**
     * Quick dial (Kevin, 12 December 2026, 23:21, for the Simple profile: "contacts on the panel for quick dial"): up to six
     * people, three across, each a big round photo (or their initials) and first name. Tap rings them (straight away once
     * allowed, else the dialer opens with the number ready); hold takes one off. The phone's own favourites show until
     * some are picked; "Add" picks from the contacts.
     */
    @Composable
    private fun QuickDial(context: Context) {
        val picked = Store.layout.dial
        var people by remember { mutableStateOf(emptyList<Pair<Contacts.Person, androidx.compose.ui.graphics.ImageBitmap?>>()) }
        LaunchedEffect(picked, Nav.resumes) {
            people = withContext(Dispatchers.IO) {
                val ids = picked.ifEmpty { Contacts.starred(context, 6) }
                ids.mapNotNull { id -> Contacts.person(context, id)?.let { it to Contacts.photo(context, id) } }
            }
        }
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(PHONE, 22.dp, K.Ink, 2f)
                Spacer(Modifier.width(10.dp))
                Text("Quick dial", color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(10.dp))
            if (!Contacts.allowed(context)) {
                Words("Tap to allow contacts", 15, K.KueBlue, modifier = Modifier.cardTap("Allow contacts") { Host.askContacts() }.padding(vertical = 8.dp))
                return@Column
            }
            val cells: List<Pair<Contacts.Person, androidx.compose.ui.graphics.ImageBitmap?>?> = people + if (people.size < 6) listOf(null) else emptyList()
            for (row in cells.chunked(3)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    for (cell in row) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).pointerInput(cell?.first?.id) {
                                detectTapGestures(
                                    onTap = {
                                        if (cell == null) Host.pickContact()
                                        else cell.first.number?.let { Contacts.callNow(context, it) } ?: Ui.say(cell.first.name + " has no number")
                                    },
                                    onLongPress = {
                                        if (cell != null && cell.first.id in Store.layout.dial) {
                                            Store.update { l -> l.copy(dial = l.dial - cell.first.id) }
                                            Ui.say(cell.first.name + " is off quick dial")
                                        }
                                    },
                                )
                            }.padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(60.dp).clip(androidx.compose.foundation.shape.CircleShape).then(if (cell == null) Modifier else Modifier.background(K.KueBlue.copy(alpha = 0.25f))), contentAlignment = Alignment.Center) {
                                when {
                                    cell == null -> KueSettings.Icon(KueSettings.Icons.PLUS, 30.dp, K.Accent, 2f)
                                    cell.second != null -> androidx.compose.foundation.Image(cell.second!!, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                    else -> Text(cell.first.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase(Locale.UK) }, color = K.Ink, fontSize = 22.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(if (cell == null) "Add" else cell.first.name.substringBefore(' '), color = if (cell == null) K.Accent else K.Ink, fontSize = 15.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }


    /**
     * The time and date, the next alarm and (with the status line off) the battery. [room]: its width in dp, so the time
     * sizes itself to it; [beside]: another panel shares its line, so it stays a little smaller.
     */
    @Composable
    private fun Clock(modifier: Modifier, now: Date, minute: Int, room: Float, beside: Boolean, context: Context) {
        Box(
            modifier.clip(RoundedCornerShape(12.dp)).cardTap("Clock") {
                runCatching { context.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
            contentAlignment = Alignment.Center,
        ) {
            val alarm = nextAlarmShort(context)
            val battery = !Phone.cardStatus && Phone.cardBattery
            // With no alarm set the clock sign needs only its own width, so the time gets the rest. Five
            // characters such as "20:08" are 2.85 times the letter size across.
            val alarmW = if (alarm != null) ALARM_W else 24.dp
            val timeSp = ((room - 2f - alarmW.value - 4f - (if (battery) 40f else 0f)) / 2.85f).coerceIn(30f, if (beside) 50f else 76f)
            val dateSp = (room / 10f).coerceIn(12f, if (beside) 18f else 24f)
            // The alarm (and battery) are laid out first and the time takes what is left; if the time
            // still doesn't fit, it steps down in size until it does (Kevin, 12 December 2026, 23:01:
            // "make the alarm time visible", the third time of asking: before, the time took its room
            // first and the alarm got what was left).
            var timeFit by remember(room) { mutableFloatStateOf(1f) }
            var dateFit by remember(room) { mutableFloatStateOf(1f) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        SimpleDateFormat("HH:mm", Locale.UK).format(now), color = K.Ink, fontSize = (timeSp * timeFit).sp, fontFamily = K.Poppins,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, softWrap = false, lineHeight = (timeSp * timeFit * 1.08f).sp,
                        modifier = Modifier.weight(1f, fill = false),
                        onTextLayout = { if (it.didOverflowWidth && timeFit > 0.6f) timeFit -= 0.05f },
                    )
                    if (battery) { Spacer(Modifier.width(6.dp)); BatteryRing(minute) }
                    // The alarm clock Kevin asked for at 15:15 (not in the mock-up): its day and time
                    // under it on separate lines, so it stays narrow.
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.width(alarmW), horizontalAlignment = Alignment.CenterHorizontally) {
                        KueSettings.Icon(ALARM, 22.dp, if (alarm != null) K.Accent else K.Ink, 1.8f)
                        if (alarm != null) for (part in alarm.split(' ')) {
                            Text(part, color = K.Accent, fontSize = 11.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false, lineHeight = 12.sp)
                        }
                    }
                }
                Text(
                    SimpleDateFormat("EEE d MMMM", Locale.UK).format(now), color = K.KueBlue, fontSize = (dateSp * dateFit).sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false,
                    onTextLayout = { if (it.didOverflowWidth && dateFit > 0.6f) dateFit -= 0.05f },
                )
            }
        }
    }

    /** A panel drawn at its chosen size: everything in it, words and pictures, larger or smaller together. */
    @Composable
    private fun Sized(size: Float, content: @Composable () -> Unit) {
        if (size == 1f) { content(); return }
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * size, d.fontScale),
        ) { content() }
    }

    // ---- Sizing a panel by hand ---------------------------------------------------------------------------------------

    /**
     * The panel being sized by hand on the card, or null (Kevin, 19 December 2026: "the individual boxes should be able to
     * be resized etc from press and hold, pinch in corners etc"). Held, a panel gets a yellow outline: its right edge,
     * bottom edge and corner drag its width (in quarters of the line) and height; a pinch sizes everything in it; dragged
     * up or down it moves past the others; its ✕ takes it off, its cog opens its settings, its tick (or Back, or a tap
     * elsewhere on the card) finishes.
     */
    var editing by mutableStateOf<String?>(null)

    /** While a handle or pinch is moving: the width, height and size shown, kept when the finger lifts. */
    private var liveWidth by mutableStateOf<Int?>(null)
    private var liveHeight by mutableStateOf<Int?>(null)
    private var liveSize by mutableStateOf<Float?>(null)

    /** How far the panel being sized has been dragged up or down, in pixels. */
    private var liveMove by mutableFloatStateOf(0f)

    /** The panel being sized, its size on screen in pixels, and where it is on the screen. */
    private var editPx = androidx.compose.ui.unit.IntSize.Zero
    var editBounds: androidx.compose.ui.geometry.Rect? = null
        private set

    /** How panel [k] is drawn now: as saved, or as a handle or pinch has it while it moves. */
    private fun lookNow(l: Layout, k: String): PanelLook {
        var p = l.look(k)
        if (k == editing) {
            liveWidth?.let { p = p.copy(width = it) }
            liveHeight?.let { p = p.copy(height = it) }
            liveSize?.let { p = p.copy(size = it) }
        }
        return p
    }

    /** Where the handles and buttons sit, so a drag that starts there is theirs and not the panel's. */
    private val HANDLE = 30.dp
    private val TOP_BAND = 34.dp

    /**
     * The panel being sized: one finger drags it up or down past the others; two pinch it bigger or smaller. Taken
     * before what the panel shows, so nothing in it opens while it is being sized.
     */
    private fun Modifier.editGestures(k: String): Modifier = pointerInput(k) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val w = size.width
            val h = size.height
            // The handles at the right and bottom and the buttons along the top are theirs.
            if (down.position.x > w - HANDLE.toPx() || down.position.y > h - HANDLE.toPx() || down.position.y < TOP_BAND.toPx()) return@awaitEachGesture
            down.consume()
            val base = Store.layout.look(k).size
            var zoom = 1f
            var dy = 0f
            var pinched = false
            while (true) {
                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (ev.changes.count { it.pressed } >= 2) {
                    pinched = true
                    zoom *= ev.calculateZoom()
                    liveSize = Panels.sized(base * zoom)
                } else if (!pinched) {
                    dy += ev.calculatePan().y
                    liveMove = dy
                }
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
            // Each step past about half its height moves it one place.
            val step = maxOf(64.dp.toPx(), h * 0.55f)
            val moves = if (pinched) 0 else Math.round(dy / step)
            val sizeNow = liveSize
            liveMove = 0f
            if (sizeNow != null || moves != 0) Store.update { l ->
                var m = l
                if (sizeNow != null) m = m.withLook(k) { it.copy(size = sizeNow) }
                repeat(kotlin.math.abs(moves)) { m = m.movePanel(k, if (moves > 0) 1 else -1) }
                m
            }
            liveSize = null
        }
    }

    /**
     * A handle on the panel being sized: [across] drags its width in quarters of the line, [down] its height. Saved when
     * the finger lifts.
     */
    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.Handle(k: String, align: Alignment, across: Boolean, down: Boolean, label: String) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val quarter = with(density) { ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 40) / 4f).dp.toPx() }
        Box(
            Modifier.align(align).size(HANDLE).semantics { contentDescription = label }.pointerInput(k, across, down) {
                var dx = 0f
                var dyy = 0f
                var w0 = 4
                var h0 = 0f
                detectDragGestures(
                    onDragStart = {
                        dx = 0f; dyy = 0f
                        val l = Store.layout.look(k)
                        w0 = l.width
                        h0 = maxOf(l.height.toFloat(), editPx.height / density.density)
                    },
                    onDragEnd = {
                        val w = liveWidth
                        val ht = liveHeight
                        if (w != null || ht != null) Store.update { l -> l.withLook(k) { it.copy(width = w ?: it.width, height = ht ?: it.height) } }
                        liveWidth = null; liveHeight = null
                    },
                    onDragCancel = { liveWidth = null; liveHeight = null },
                ) { change, amount ->
                    change.consume()
                    dx += amount.x; dyy += amount.y
                    if (across) liveWidth = (w0 + Math.round(dx / quarter)).coerceIn(1, 4)
                    if (down) liveHeight = Math.round(h0 + dyy / density.density).coerceAtLeast(Panels.MIN_HEIGHT)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(K.Accent).border(2.dp, K.Panel, androidx.compose.foundation.shape.CircleShape))
        }
    }

    /** A small round button along the top of the panel being sized. */
    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.EditButton(align: Alignment, path: String, label: String, onTap: () -> Unit) {
        Box(
            Modifier.align(align).size(TOP_BAND).cardTap(label) { onTap() },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(26.dp).clip(androidx.compose.foundation.shape.CircleShape).background(K.Accent), contentAlignment = Alignment.Center) {
                KueSettings.Icon(path, 16.dp, K.Dark, 2.4f)
            }
        }
    }

    /** The outline, handles and buttons over the panel being sized, and what it is now set to. */
    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.EditMarks(k: String) {
        val p = lookNow(Store.layout, k)
        Box(Modifier.matchParentSize().border(2.dp, K.Accent, RoundedCornerShape(10.dp)))
        EditButton(Alignment.TopStart, KueSettings.Icons.GEAR, Panels.name(k) + " settings") { editing = null; Nav.sheet = Sheet.CardPanels(k) }
        EditButton(Alignment.TopCenter, KueSettings.Icons.TICK, "Done") { editing = null }
        EditButton(Alignment.TopEnd, KueSettings.Icons.CROSS, "Take " + Panels.name(k) + " off") {
            editing = null
            Store.update { it.withPanel(k, false) }
            Ui.say(Panels.name(k) + " is off. Settings › Kue card › Panels puts it back")
        }
        // Back as it started: width, height, size and box.
        EditButton(Alignment.BottomStart, PhoneIcons.UNDO, "Reset " + Panels.name(k)) { Store.update { it.copy(panelLooks = it.panelLooks - k) } }
        Handle(k, Alignment.CenterEnd, across = true, down = false, label = "Width")
        Handle(k, Alignment.BottomCenter, across = false, down = true, label = "Height")
        Handle(k, Alignment.BottomEnd, across = true, down = true, label = "Width and height")
        // What it is set to, while a handle or pinch moves.
        if (liveWidth != null || liveHeight != null || liveSize != null) Text(
            Panels.WIDTH_NAMES[p.width - 1] + (if (p.height > 0) " · " + p.height + " high" else "") + " · " + Math.round(p.size * 100) + "%",
            color = K.Dark, fontSize = 12.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false,
            modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(8.dp)).background(K.Accent).padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }

    /**
     * One panel in its line: marked for a hold, drawn at its size, and, while it is being sized, outlined with its handles
     * and following the finger up or down.
     */
    @Composable
    private fun Cell(k: String, modifier: Modifier, content: @Composable () -> Unit) {
        val here = editing == k
        Box(
            modifier.panelPress(k)
                .then(if (here) Modifier.zIndex(1f).graphicsLayer { translationY = liveMove }.onSizeChanged { editPx = it }.onGloballyPositioned { editBounds = it.boundsInRoot() }.editGestures(k) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.then(if (here) Modifier.padding(top = 4.dp) else Modifier), contentAlignment = Alignment.Center) {
                Sized(lookNow(Store.layout, k).size) { content() }
            }
            if (here) EditMarks(k)
        }
    }

    /**
     * The card's panels as chosen ([Panels.boxes]): each box rounded with a Kue-blue edge, a level line between the lines
     * in it and an upright line between panels side by side, which share their line by their widths. A line is at least as
     * tall as the tallest height set in it. The first box with a growing panel takes the spare height when the card runs
     * its page ([growMin]), never less than it needs. Search, Camera and Settings is a bar, not a box.
     */
    @Composable
    private fun androidx.compose.foundation.layout.ColumnScope.PanelBoxes(
        fill: Boolean, growMin: androidx.compose.ui.unit.Dp?, onGrowH: (Int) -> Unit, now: Date, minute: Int, steps: Int?, health: Map<String, String?>, healthOk: Boolean, coming: List<Feed.Found>, context: Context,
    ) {
        val layout = Store.layout
        // Finished whenever KuePhone is come back to, or with Back.
        LaunchedEffect(Nav.resumes) { editing = null }
        androidx.activity.compose.BackHandler(enabled = editing != null) { editing = null }
        // The width inside a box: the screen less the card's sides and the box's own.
        val inner = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 16f - 24f
        // Laid out as saved, so a line doesn't change under a moving handle; widths, heights and sizes show as they move.
        val all = Panels.boxes(layout.panels) { layout.look(it) }
        val grower = all.indexOfFirst { it.grow }
        for ((n, box) in all.withIndex()) {
            if (box.keys == listOf(Panels.TOOLS)) {
                if (fill && Home.searchInCard) Cell(Panels.TOOLS, Modifier.fillMaxWidth()) { Tools(context) }
                continue
            }
            Panel(
                if (n == grower && growMin != null) Modifier.heightIn(min = maxOf(96.dp, growMin)).onSizeChanged { onGrowH(it.height) } else Modifier,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    box.lines.forEachIndexed { i, line ->
                        if (i > 0) { Spacer(Modifier.height(7.dp)); Across(); Spacer(Modifier.height(7.dp)) }
                        val looks = line.keys.map { lookNow(layout, it) }
                        val tall = looks.maxOf { it.height }
                        val lineMod = Modifier.fillMaxWidth().then(if (tall > 0) Modifier.heightIn(min = tall.dp) else Modifier)
                        val one = line.keys.singleOrNull()
                        if (one != null) {
                            val s = looks[0].size
                            Cell(one, lineMod) { Body(one, inner / s, false, now, minute, steps, health, healthOk, coming, context) }
                        } else Row(lineMod.height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                            val total = looks.sumOf { it.width }.toFloat()
                            val free = inner - 13f * (line.keys.size - 1)
                            line.keys.forEachIndexed { j, k ->
                                if (j > 0) Upright(Modifier.padding(horizontal = 6.dp))
                                val s = looks[j].size
                                val room = free * looks[j].width / total / s
                                Cell(k, Modifier.weight(looks[j].width.toFloat()).fillMaxHeight()) {
                                    Body(k, room, true, now, minute, steps, health, healthOk, coming, context)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** What panel [key] shows. [room]: the width it has, in its own sized dp; [beside]: it shares its line. */
    @Composable
    private fun Body(
        key: String, room: Float, beside: Boolean, now: Date, minute: Int, steps: Int?, health: Map<String, String?>, healthOk: Boolean,
        coming: List<Feed.Found>, context: Context,
    ) {
        when (key) {
            Panels.WEATHER -> WeatherAcross(context)
            Panels.TIME -> Clock(Modifier.fillMaxWidth(), now, minute, room, beside, context)
            Panels.HEALTH -> if (Health.chosen.isEmpty()) StepsCorner(steps, context) else HealthSquare(steps, health, healthOk, context)
            Panels.DIARY -> DiaryLines(coming, context)
            Panels.DIAL -> QuickDial(context)
            // Each of the bar's three on its own (Kevin, 19 December 2026).
            Panels.SEARCH -> Single(KueSettings.Icons.SEARCH, "Search") { Drawer.searchFirst = true; Drawer.webFirst = true; Nav.drawer = true }
            Panels.CAMERA -> Single(CAMERA, "Camera") { openCamera(context) }
            Panels.SETTINGS -> Single(KueSettings.Icons.GEAR, "Settings") { Nav.sheet = Sheet.SettingsPick }
            Panels.PLAYING -> NowPlaying(context)
            else -> if (AppPanels.isApp(key)) AppPanel(key, context)
        }
    }

    /**
     * Now playing (19 December 2026, for KueSounds): what plays in KueSounds or any other player, its picture, and back,
     * play or pause, and on. From Android's media sessions, as the strip above the dock is; a tap on the words opens the
     * player. With nothing playing, a tap opens KueSounds.
     */
    @Composable
    private fun NowPlaying(context: Context) {
        LaunchedEffect(Unit) { Media.start(context) }
        if (Media.controller == null || Media.title.isEmpty()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).cardTap("Open KueSounds") {
                    context.packageManager.getLaunchIntentForPackage("art.kquinn.kuesounds")?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.MUSIC, 22.dp, K.Accent, 2f)
                Spacer(Modifier.width(10.dp))
                Words("Nothing playing", 15, K.Soft)
            }
            return
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val art = Media.art
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised), contentAlignment = Alignment.Center) {
                if (art != null) androidx.compose.foundation.Image(art.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else KueSettings.Icon(KueSettings.Icons.MUSIC, 22.dp, K.Soft, 2f)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp).cardTap("Open the player") { Media.openApp(context) }) {
                Text(Media.title, color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (Media.artist.isNotEmpty()) Text(Media.artist, color = K.Soft, fontSize = 13.sp, fontFamily = K.Poppins, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (Media.canBack) IconButton(KueSettings.Icons.BACK, if (Media.skips) "Back a track" else "Back 10 seconds") { Media.previous() }
            IconButton(if (Media.playing) PhoneIcons.PAUSE else KueSettings.Icons.PLAY, if (Media.playing) "Pause" else "Play") { Media.playPause() }
            if (Media.canOn) IconButton(KueSettings.Icons.CHEVRON, if (Media.skips) "Next track" else "On 10 seconds") { Media.next() }
        }
    }

    /**
     * A panel from another Kue app ([AppPanels]): its logo and name, then what it sends: a heading, big numbers, lines
     * with a detail at the end, and buttons side by side. A row with an action opens the app there or has it done.
     */
    @Composable
    private fun AppPanel(key: String, context: Context) {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(key) { while (true) { delay(60_000L); tick++ } }
        val rows by produceState<List<AppPanels.Row>?>(null, key, Nav.resumes, AppPanels.changes, tick) {
            value = withContext(Dispatchers.IO) { AppPanels.read(context, key) }
        }
        val app = KueSettings.apps.firstOrNull { it.pkg == AppPanels.pkgOf(key) }
        fun tap(action: String) {
            if (action.isEmpty() || action.startsWith("open:")) { AppPanels.act(context, key, action); return }
            scope.launch {
                val said = withContext(Dispatchers.IO) { AppPanels.act(context, key, action) }
                said?.let { Ui.say(it) }
                AppPanels.changes++
            }
        }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().cardTap("Open " + (app?.name ?: "the app")) { tap("") }, verticalAlignment = Alignment.CenterVertically) {
                if (app != null) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.logo), contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(AppPanels.name(key).substringAfter(": "), color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            val list = rows
            when {
                list == null -> Words(if (app != null && context.packageManager.getLaunchIntentForPackage(app.pkg) != null) "Update " + app.name + " for this panel" else "Not on this phone", 13, K.Soft)
                list.isEmpty() -> Words("Nothing to show yet", 13, K.Soft)
                else -> {
                    var i = 0
                    while (i < list.size) {
                        val r = list[i]
                        if (r.kind == "button") {
                            // Buttons next to each other share a line.
                            val run = list.drop(i).takeWhile { it.kind == "button" }
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(40.dp).pill().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                run.forEachIndexed { j, b ->
                                    if (j > 0) Upright(Modifier.padding(vertical = 6.dp))
                                    Box(Modifier.weight(1f).fillMaxHeight().cardTap(b.text) { tap(b.action) }, contentAlignment = Alignment.Center) {
                                        Text(b.text, color = K.Accent, fontSize = 14.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            i += run.size
                            continue
                        }
                        val tapMod = if (r.action.isNotEmpty()) Modifier.cardTap(r.text) { tap(r.action) } else Modifier
                        when (r.kind) {
                            "title" -> Text(r.text, color = K.Ink, fontSize = 17.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = tapMod)
                            "number" -> Row(tapMod, verticalAlignment = Alignment.Bottom) {
                                Text(r.text, color = K.Ink, fontSize = 28.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false)
                                if (r.detail.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Text(r.detail, color = K.Soft, fontSize = 13.sp, fontFamily = K.Poppins, maxLines = 1, modifier = Modifier.padding(bottom = 5.dp)) }
                            }
                            else -> Row(Modifier.fillMaxWidth().then(tapMod).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(r.text, color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (r.detail.isNotEmpty()) { Spacer(Modifier.width(8.dp)); Text(r.detail, color = K.KueBlue, fontSize = 13.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false) }
                            }
                        }
                        i++
                    }
                }
            }
        }
    }

    /** One of Search, Camera and Settings on its own: its yellow icon and name, the whole of it a button. */
    @Composable
    private fun Single(path: String, label: String, onTap: () -> Unit) {
        Box(Modifier.fillMaxWidth().height(42.dp)) { LineAction(path, label, Modifier.fillMaxWidth(), onTap) }
    }

    /** Search and the camera on their own line, named and in Kue yellow, so they are seen (Kevin, 13 December 2026, 00:15:
     * "you'd totally miss the camera link"), in one bar with a line between each (his picture, 16 December 2026). */
    @Composable
    private fun Tools(context: Context) {
        Row(Modifier.fillMaxWidth().height(42.dp).pill().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            LineAction(KueSettings.Icons.SEARCH, "Search", Modifier.weight(1f)) { Drawer.searchFirst = true; Drawer.webFirst = true; Nav.drawer = true }
            Upright(Modifier.padding(vertical = 6.dp))
            LineAction(CAMERA, "Camera", Modifier.weight(1.05f)) { openCamera(context) }
            // The phone's own settings from the home page (Kevin, 13 December 2026, 06:04).
            Upright(Modifier.padding(vertical = 6.dp))
            LineAction(KueSettings.Icons.GEAR, "Settings", Modifier.weight(1.1f)) { Nav.sheet = Sheet.SettingsPick }
        }
    }

    /** A widget's name in lists: the Kue card, a Kue panel on its own, or the app's widget's own name. */
    fun widgetName(id: Int, context: Context): String = when {
        id == ID -> "Kue card"
        isPanelWidget(id) -> "Kue panel: " + (Store.layout.panelWidgets[id]?.let { Panels.name(it) } ?: "gone")
        else -> Widgets.info(id)?.loadLabel(context.packageManager)?.toString() ?: "A widget whose app has gone"
    }

    /**
     * A Kue panel on a page on its own (19 December 2026), drawn as on the card, filling the place it is given and keeping
     * its own information up to date. [hold] holds and drags it; [onContentHeight] says how tall what it shows is.
     */
    @Composable
    fun Standalone(key: String, widthDp: Int, hold: Modifier, onContentHeight: (Int) -> Unit) {
        val context = LocalContext.current
        val density = androidx.compose.ui.platform.LocalDensity.current
        var minute by remember { mutableIntStateOf(0) }
        LaunchedEffect(key) {
            if (key == Panels.WEATHER) { restore(context); withContext(Dispatchers.IO) { refresh(context) } }
            while (true) {
                delay(60_000L - System.currentTimeMillis() % 60_000L)
                minute++
                if (key == Panels.WEATHER && minute % 15 == 0) withContext(Dispatchers.IO) { refresh(context) }
            }
        }
        val now = remember(minute, Nav.resumes) { Date() }
        var steps by remember { mutableStateOf(savedToday(context)) }
        var health by remember { mutableStateOf(emptyMap<String, String?>()) }
        var healthOk by remember { mutableStateOf(true) }
        LaunchedEffect(key, minute / 5, Nav.resumes, Phone.cardHealth) {
            if (key != Panels.HEALTH) return@LaunchedEffect
            val hc = Steps.today(context)
            stepsFromHealth = hc != null
            (hc ?: withContext(Dispatchers.IO) { stepsToday(context) })?.let { steps = it }
            health = Health.read(context)
            healthOk = Health.allowed(context)
        }
        val events by produceState(emptyList<Feed.Found>(), key, Nav.resumes, minute / 15, Feed.calendarChanges) {
            if (key == Panels.DIARY) value = withContext(Dispatchers.IO) { Feed.nextEvents(context, 20, days = 7) }.filter { !it.over }
        }
        // Measured at its own height, not squeezed into the place it has, so it can be fitted to it.
        val report = Modifier.wrapContentHeight(unbounded = true).onSizeChanged { onContentHeight(with(density) { it.height.toDp().value.roundToInt() }) }
        if (key == Panels.TOOLS) {
            Box(hold.fillMaxSize(), contentAlignment = Alignment.Center) { Box(report) { Tools(context) } }
            return
        }
        Panel(hold.fillMaxSize()) {
            Box(report.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Body(key, widthDp - 24f, false, now, minute, steps, health, healthOk, events, context)
            }
        }
    }

    /** A telephone handset, in lines. */
    private const val PHONE = "M5 4h3.5l1.8 4.5-2.3 1.4a11 11 0 0 0 6.1 6.1l1.4-2.3L20 15.5V19a1.5 1.5 0 0 1-1.6 1.5A16.5 16.5 0 0 1 3.5 5.6 1.5 1.5 0 0 1 5 4z"

    /** One of the card's panels (Kevin's mock-up, 12 December 2026, 17:11): rounded, its edge a Kue-blue line brighter at the top. */
    @Composable
    private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(18.dp)
        Box(
            modifier.fillMaxWidth().clip(shape).background(K.Panel.copy(alpha = maxOf(Phone.panelAlpha, 0.88f)))
                .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(K.KueBlue.copy(alpha = 0.75f), K.KueBlue.copy(alpha = 0.25f))), shape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
    }

    /** A thin upright Kue line between two parts of a panel, faded at both ends. */
    @Composable
    private fun Upright(modifier: Modifier = Modifier) {
        Box(
            modifier.padding(vertical = 4.dp).width(1.dp).fillMaxHeight()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, K.KueBlue.copy(alpha = 0.4f), K.KueBlue.copy(alpha = 0.4f), androidx.compose.ui.graphics.Color.Transparent))),
        )
    }

    /** A thin level Kue line, faded at both ends. */
    @Composable
    private fun Across() {
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, K.KueBlue.copy(alpha = 0.4f), K.KueBlue.copy(alpha = 0.4f), androidx.compose.ui.graphics.Color.Transparent))),
        )
    }

    /** One drawn icon in the right-hand column beside the agenda; no box round it. */
    @Composable
    private fun SideIcon(path: String, label: String, onTap: () -> Unit) {
        Box(
            Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).cardTap(label) { onTap() },
            contentAlignment = Alignment.Center,
        ) { KueSettings.Icon(path, 24.dp, K.Ink, 2f) }
    }

    /** Read again: a circular arrow. */
    private const val REFRESH = "M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 4.5v4.5H15"

    /** A weather heading icon, drawn in lines like the agenda's calendar: a sun behind a cloud. */
    private const val WEATHER = "M8 3.5v1.5M3.2 8.3h1.5M4.6 4.9l1.06 1.06M11.4 4.9l-1.06 1.06M5.4 10.9a3 3 0 0 1 5.2-3.2M8 20h9.5a3.5 3.5 0 0 0 .3-6.99A5 5 0 0 0 8.4 13.6 3.2 3.2 0 0 0 8 20z"

    /** The size of the card's app icons; the home pages use it too, so every icon on home is one size. */
    // The dock's size, so the card's rows match the dock under them (Kevin, 12 December 2026: "match tabs bar sizes").
    val iconDp: Int get() = Phone.dockIconDp

    /** How many apps the Most used folder holds. */
    const val MOST_USED = 12

    @Composable
    fun Card(modifier: Modifier = Modifier, onContentHeight: (Int) -> Unit = {}, holdModifier: Modifier = Modifier, fill: Boolean = false) {
        val context = LocalContext.current
        var minute by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            restore(context)
            while (true) {
                withContext(Dispatchers.IO) { refresh(context) }
                delay(60_000L - System.currentTimeMillis() % 60_000L)
                minute++
            }
        }
        LaunchedEffect(Nav.resumes, Phone.weatherPlace) { withContext(Dispatchers.IO) { refresh(context, now = false) } }
        val now = remember(minute, Nav.resumes) { Date() }
        // Starts from the last count saved today, so it doesn't sit on "waiting" after KuePhone restarts.
        var steps by remember { mutableStateOf(savedToday(context)) }
        // The day's real total from Health Connect when it can be read; otherwise the phone's own counter (which only knows
        // the steps since KuePhone first looked today).
        // The health square's other readings, and whether all it shows is allowed.
        var health by remember { mutableStateOf(emptyMap<String, String?>()) }
        var healthOk by remember { mutableStateOf(true) }
        LaunchedEffect(minute / 5, Nav.resumes, Phone.cardHealth) {
            if (!on("health")) return@LaunchedEffect
            val hc = Steps.today(context)
            stepsFromHealth = hc != null
            (hc ?: withContext(Dispatchers.IO) { stepsToday(context) })?.let { steps = it }
            health = Health.read(context)
            healthOk = Health.allowed(context)
        }
        // While the card shows, every new count from the step counter goes straight on (Kevin's card sat on "Counting
        // steps": the counter only answers when there is a new step, so one quick look can come back with nothing).
        val allowed = stepsAllowed(context) && hasStepCounter(context)
        androidx.compose.runtime.DisposableEffect(allowed, Nav.resumes) {
            val sm = context.getSystemService(SensorManager::class.java)
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) { val n = countToday(context, e.values[0]); if (!stepsFromHealth) steps = n }
                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            }
            if (on("health") && allowed && sm != null && sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            onDispose { sm?.unregisterListener(l) }
        }
        // Read again at once when the phone's calendar changes or a calendar is switched on or off (Kevin, 11 December
        // 2026: "DELETED, NEED TO REFRESH"), as well as every 15 minutes.
        LaunchedEffect(Unit) { Feed.watchCalendar(context) }
        val events by produceState(emptyList<Feed.Found>(), Nav.resumes, minute / 15, Feed.calendarChanges, Phone.hiddenCalendars, Phone.shownCalendars) {
            value = withContext(Dispatchers.IO) { Feed.nextEvents(context, 20, days = 7) }
        }
        // The agenda opened past its first few; closed again whenever KuePhone is come back to.
        LaunchedEffect(Nav.resumes) { agendaOpen = false }
        // Fitted to what it shows (Kevin, 10 December 2026: "more compact"; "always default to fit to content"): the
        // parts switched on in Settings › Kue card are shown, and the card is exactly as tall as they are. With apps in it,
        // it runs the full length of its page and the rows of apps take what is left (Kevin: "it will need to go full length").
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Drags.cardArea = androidx.compose.ui.geometry.Rect.Zero } }
        val coming = events.filter { !it.over }
        val fits = if (coming.size == 4) 4 else 3
        // Only as many events as the card has room for, with "+N more" always in view (Kevin, 12 December 2026, 14:51:
        // 2 of 7 showed and the rest sat out of sight): while the top part would have to scroll, one fewer is shown.
        val topScroll = rememberScrollState()
        // The panels' whole height and the growing box's, in pixels, so that box can be given just the spare room.
        var panelsH by remember { mutableIntStateOf(0) }
        var growH by remember { mutableIntStateOf(0) }
        var trim by remember(coming.size, agendaOpen, Nav.resumes) { mutableIntStateOf(0) }
        val shown = if (agendaOpen) coming.size else (fits - trim).coerceAtLeast(1)
        LaunchedEffect(topScroll.maxValue, shown) {
            if (fill && Phone.cardApps && !agendaOpen && topScroll.maxValue > 0 && shown > 1 && coming.size > 1) trim++
        }
        Box(modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().then(if (fill) Modifier.fillMaxHeight() else Modifier)
                    // Running its page it is a band from screen edge to screen edge, so no rounded corners (Kevin, 11
                    // December 2026: "abandoning the restrictive outside borders").
                    .clip(RoundedCornerShape(if (fill) 0.dp else 20.dp))
                    // The whole card takes a dropped app or folder while it holds apps (Kevin, 10 December 2026: "can't drag
                    // drop icon", let go over the card's top part with the keyboard over its rows); outlined only while
                    // dragging. No edge line otherwise (Kevin, 11 December 2026: "remove all borders").
                    .then(if (Phone.cardApps && Drags.now != null) Modifier.border(2.dp, K.Accent, RoundedCornerShape(if (fill) 0.dp else 20.dp)) else Modifier)
                    .onGloballyPositioned { if (Phone.cardApps) Drags.cardArea = it.boundsInRoot() }
                    .onSizeChanged { if (!fill) onContentHeight(with(density) { it.height.toDp().value.roundToInt() }) },
            ) {
                // The card's own part: held for its menu, or held and moved to drag the card.
                // With apps in it, this part takes what room the rows of apps leave (cut at its foot if it must), so the
                // app icons keep their size whatever the calendar holds (Kevin, 10 December 2026: "icons resized after
                // diary delete").
                // The top part takes what the search bar and the rows of apps leave and no more, and scrolls if it must, so
                // the agenda is never cut off unseen (Kevin, 12 December 2026: "need to show").
                // The panels scroll on their own above the shelf of apps, which never moves (Kevin's shelf spec, 12 December
                // 2026, 17:28: "the Agenda is content; the app icons are navigation").
                // The panels take all the height down to the apps, which sit at the card's foot above the dock (Kevin, 13
                // December 2026, 17:08: "top area could be a bit taller"); the time panel takes what is spare.
                androidx.compose.foundation.layout.BoxWithConstraints(if (fill && Phone.cardApps) Modifier.weight(1f) else Modifier) {
                // Running its page, the panels scroll when they don't all fit, so none is ever cut (Kevin, 19 December 2026:
                // "with quick dial on the time goes"); the growing box takes only the room the others leave.
                val runs = fill && Phone.cardApps
                val view = constraints.maxHeight
                val growMin = if (runs && view != androidx.compose.ui.unit.Constraints.Infinity) with(density) { (view - (panelsH - growH)).coerceAtLeast(0).toDp() } else null
                Column(
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            // A new touch: no panel under it until one says so.
                            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            pressedPanel = null
                            val sizing = editing ?: return@awaitEachGesture
                            // While a panel is being sized, a touch anywhere else on the card only finishes the sizing.
                            while (true) {
                                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                if (pressedPanel == sizing) break
                                ev.changes.forEach { it.consume() }
                                if (ev.changes.none { it.pressed }) { editing = null; break }
                            }
                        }
                    }.then(holdModifier).fillMaxWidth()
                        // Measured inside the scroll: the panels' whole height, not the part in view.
                        .then(if (runs) Modifier.verticalScroll(topScroll).onSizeChanged { panelsH = it.height } else Modifier)
                        // About 16dp of room between the last panel and the shelf.
                        .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // The battery at the top left, bigger (Kevin, 10 December 2026: "leave the battery on top left but bigger").
                    // The phone's status line, as at the top of the screen (Kevin, 10 December 2026: "replicate the top status
                    // bar"): apps with notifications, Bluetooth, Wi-Fi, mobile signal, battery. Switched off in Settings, the
                    // battery shows as a ring beside the time instead.
                    // Only when the phone's own status bar is off (Kevin, 11 December 2026: "these shouldn't show when top bar
                    // on phone is" showing): with the bar showing they were there twice.
                    if (Phone.cardStatus && !Phone.statusBar) StatusLine(minute)
                    // The panels, each its own piece (19 December 2026): in the order, boxes, widths and sizes chosen in
                    // Settings › Kue card › Panels. Out of the box, the card as it was: the weather on its own at the top
                    // (Kevin, 16 December 2026: "put weather top"); the time and health side by side over the diary in one
                    // box (his mock-up, 12 December 2026, 17:11); Search, Camera and Settings in one bar (his picture,
                    // 16 December 2026).
                    PanelBoxes(fill, growMin, { growH = it }, now, minute, steps, health, healthOk, coming, context)
                    val extras = buildList {
                        // No "Playing" line (Kevin, 13 December 2026, 18:39: taken off; the music shows in the phone's own notifications).
                        if (Phone.cardCountdown) Phone.countdowns.firstOrNull()?.let { c -> countdown(c)?.let { add(it) } }
                    }
                    if (extras.isNotEmpty()) Words(extras.joinToString("   "), 11, K.Soft, modifier = Modifier.padding(horizontal = 8.dp))
                }
                // A fade at the foot of the panels, standing still over them, while there is more of them to scroll to: clear
                // at the top to the page's own colour at the bottom.
                if (fill && Phone.cardApps && topScroll.value < topScroll.maxValue) Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp)
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, K.Page))),
                )
                }
                // The rows of apps in a panel like the three above, the same rounded edge in Kue blue (Kevin, 12 December
                // 2026, 23:15: "give box matching border").
                if (Phone.cardApps) AppRows(
                    if (!fill) Modifier else Modifier
                        .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(K.Panel.copy(alpha = maxOf(Phone.panelAlpha, 0.88f)))
                        .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(K.KueBlue.copy(alpha = 0.75f), K.KueBlue.copy(alpha = 0.25f))), RoundedCornerShape(18.dp))
                        .padding(top = 2.dp, bottom = 2.dp),
                    fill,
                )
            }
        }
    }

    /**
     * The "Most used" folder (Kevin, 16 December 2026, drawn with an arrow to the first place in the rows): looks like his
     * other folders and opens like one, but KuePhone fills it with the apps opened most. The apps stay in their own
     * folders too.
     */
    @Composable
    private fun MostUsedTile(modifier: Modifier, icon: Int) {
        // Counted again each time home is come back to, after the app just used.
        val apps = remember(Nav.resumes, Apps.all, Phone.hidden) { Phone.mostUsed(MOST_USED) }
        val like = Store.layout.home.filterIsInstance<FolderItem>().firstOrNull()
        Column(
            modifier.clip(RoundedCornerShape(12.dp)).cardTap("Most used apps") { Nav.sheet = Sheet.MostUsed }.padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FolderIcon(FolderItem("most-used", "Most used", apps, colour = like?.colour ?: 0L, look = (like?.look ?: 2).let { if (it == 3) 2 else it }), icon.dp)
            if (Phone.labels) { Spacer(Modifier.height(2.dp)); Home.Label("Most used", 1) }
        }
    }

    /**
     * The apps and folders in the card, in rows that each swipe sideways, as the rows in KueSounds do (Kevin, 10
     * December 2026: "like in music you can swipe left right on row"). They are shared out over the rows in order.
     */
    @Composable
    private fun AppRows(modifier: Modifier, fill: Boolean = false) {
        val layout = Store.layout
        val placed = layout.cardItems.mapNotNull { id -> layout.home.firstOrNull { it.id == id } }
        val chosen = iconDp
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val rowWidth = maxWidth
        Column(
            // Scrolls up and down only where its height is set (the card running its page): on the feed, which scrolls
            // itself, it is as tall as its rows.
            // At most two rows, so no scrolling up and down (Kevin: "max 2 rows, no scroll"); each row swipes sideways.
            Modifier.fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Shown once there is something to put in it.
            val mostUsed = Phone.mostUsedFolder && Phone.mostUsed(1).isNotEmpty()
            if (placed.isEmpty() && !mostUsed) {
                Words("Hold an app or folder and tap Into the card to put it here.", 12, K.Soft, modifier = Modifier.padding(8.dp))
                return@Column
            }
            // While the player strip shows under the pages, the card running its page has one long row holding every
            // app and folder, swiped sideways, so nothing above it is squashed (Kevin, 11 December 2026: "with mini player
            // on just one long row"). The second row comes back when the strip goes.
            // One row while the agenda is opened out, so the agenda has the room.
            val most = if (fill && (Media.stripShowing || agendaOpen)) 1 else Phone.cardAppRows
            // Five across, the dock's sizes and places (Kevin, 12 December 2026: "show x5, match tabs bar sizes/
            // placements"); more in a row swipe along.
            // The Most used folder takes the first place of the first row; the rest follow on as placed.
            val extra = if (mostUsed) 1 else 0
            // Any number in each row, sorted as chosen in Settings (Kevin, 16 December 2026, 22:45). Worked out again when
            // home is come back to, not while an app is being opened, so nothing jumps under the finger.
            val rows = remember(placed, Phone.cardOrder, Phone.cardFoldersAbove, most, extra, layout.cardSplit, Nav.resumes, Apps.all, Phone.hidden, Phone.renames) {
                CardRows.arrange(placed, Phone.cardOrder, Phone.cardFoldersAbove, most, extra, layout.cardSplit, rowFacts())
            }
            androidx.compose.runtime.SideEffect { shownRows = rows.map { r -> r.map { it.id } } }
            // Icons always at the size chosen; the rows keep their own height and the card's top part gives way.
            val icon = chosen
            for (r in rows.indices) {
                val lead = if (r == 0) extra else 0
                val row = rows[r]
                // While one is dragged: the others with its place among them. Gone to the other row, it stays here with no
                // width, since the finger is still on it.
                val move = moving
                val places: List<Pair<Item, Place>> = remember(row, move) {
                    val own = move?.let { m -> row.indexOfFirst { it.id == m.id } } ?: -1
                    val one = move?.let { m -> rows.flatten().firstOrNull { it.id == m.id } }
                    if (move == null || one == null) row.map { it to Place.HERE }
                    else {
                        val rest = row.filter { it.id != move.id }.map { it to Place.HERE }.toMutableList()
                        if (move.row == r) rest.add(move.index.coerceIn(0, rest.size), one to if (own >= 0) Place.HERE else Place.GAP)
                        else if (own >= 0) rest.add(own.coerceAtMost(rest.size), one to Place.AWAY)
                        rest
                    }
                }
                if (row.isEmpty() && lead == 0) continue
                // A sideways swipe stays in its row: what the row doesn't use isn't passed on to the pages, so only a
                // deliberate swipe outside the rows turns the page (Kevin: "half moves to the next screen").
                // Back to the start after KuePhone is left and come back to, or its page is swiped away and back (Kevin,
                // 11 December 2026: "snap icons back to start on nav away + back").
                val state = androidx.compose.foundation.lazy.rememberLazyListState()
                LaunchedEffect(Nav.resumes, Nav.page, Nav.homePresses) { state.scrollToItem(0) }
                // The one just let go here is brought into view (a row keeps showing what it showed, so one put first would
                // be just off its start).
                LaunchedEffect(reveal, row) {
                    val at = row.indexOfFirst { it.id == reveal }
                    if (at < 0) return@LaunchedEffect
                    androidx.compose.runtime.withFrameNanos { }
                    val info = state.layoutInfo
                    val there = info.visibleItemsInfo.firstOrNull { it.key == reveal }
                    if (there == null || there.offset < 0 || there.offset + there.size > info.viewportEndOffset) state.animateScrollToItem(if (at == 0) 0 else at + lead)
                    reveal = null
                }
                // While an app or folder is dragged over this row near either end, the row slides that way, so it can be
                // let go first or last (Kevin, 12 December 2026, 23:38: "dragging the folder should also move the row to
                // allow 1st or last drop").
                var rowArea by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                androidx.compose.runtime.DisposableEffect(r, lead, state) {
                    sliding[r] = state to lead
                    onDispose { Drags.cardRows.remove(r); sliding.remove(r) }
                }
                val dragging = Drags.now != null
                val edgePx = with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.toPx() }
                LaunchedEffect(dragging) {
                    while (dragging) {
                        val d = Drags.now ?: break
                        val a = rowArea
                        // For an app only the very end, as wide as a folder's side, so the last folder in view can take it.
                        val edge = if (d.item is AppItem) a.width / CardRows.ACROSS * CardMove.SIDE else edgePx
                        if (d.at.y in a.top..a.bottom) {
                            if (d.at.x > a.right - edge && state.canScrollForward) state.dispatchRawDelta(14f)
                            else if (d.at.x < a.left + edge && state.canScrollBackward) state.dispatchRawDelta(-14f)
                        }
                        if (r == 0) Drags.lookAtRows()
                        kotlinx.coroutines.delay(16)
                    }
                }
                val cellW = rowWidth / 5
                val oneLine = Phone.labelSp * 1.45f * androidx.compose.ui.platform.LocalDensity.current.fontScale
                // The row's ends fade out where more of it is off to that side (Kevin, 12 December 2026, 23:15: "give edge fade").
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.fillMaxWidth()
                        .nestedScroll(keepSideways)
                        .onGloballyPositioned { rowArea = it.boundsInRoot(); Drags.cardRows[r] = rowArea }
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val edge = 28.dp.toPx()
                            if (state.canScrollForward) drawRect(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.graphics.Color.Transparent), startX = size.width - edge, endX = size.width),
                                topLeft = androidx.compose.ui.geometry.Offset(size.width - edge, 0f), size = androidx.compose.ui.geometry.Size(edge, size.height),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                            )
                            if (state.canScrollBackward) drawRect(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black), startX = 0f, endX = edge),
                                size = androidx.compose.ui.geometry.Size(edge, size.height),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                            )
                        },
                    state = state,
                    // Room above each row for the count badges, which sit out on the icons' corners.
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 16.dp),
                ) {
                    if (lead > 0) item(key = "most-used") { MostUsedTile(Modifier.width(cellW), icon) }
                    items(places.size, key = { places[it].let { (item, place) -> if (place == Place.GAP) GAP + item.id else item.id } }) { i ->
                        val (item, place) = places[i]
                        // The others glide along while one is dragged; at any other time a row changes at once.
                        val glide = Modifier.animateItem(
                            fadeInSpec = null, fadeOutSpec = null,
                            placementSpec = if (!dragging) null else androidx.compose.animation.core.spring(
                                stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow, visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1),
                            ),
                        )
                        if (place == Place.GAP) { Held(item, glide.width(cellW), icon); return@items }
                        androidx.compose.runtime.DisposableEffect(item.id) { onDispose { Drags.cardCells.remove(item.id) } }
                        Home.Cell(
                            item, null, layout.home.indexOf(item), Phone.labels,
                            // One line for the name, so the rows sit close like the dock's ("squeeze").
                            glide.then(if (place == Place.AWAY) Modifier.graphicsLayer { alpha = 0f }.width(0.dp) else Modifier.width(cellW))
                                .onGloballyPositioned { Drags.cardCells[item.id] = it.boundsInRoot() },
                            iconDp = icon,
                            fitHeight = (icon + 6f + oneLine + 2f).dp,
                        )
                    }
                }
            }
        }
        }
    }

    /** The place made for one dragged over from the other row: the same faint icon it leaves in its own. */
    @Composable
    private fun Held(item: Item, modifier: Modifier, icon: Int) {
        Column(modifier.graphicsLayer { alpha = 0.25f }.padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (item is FolderItem) FolderIcon(item, icon.dp) else if (item is AppItem) AppIcon(item.key, icon.dp)
            if (Phone.labels) {
                Spacer(Modifier.height(2.dp))
                Home.Label(if (item is FolderItem) item.name else Apps.labelOf((item as AppItem).key), 1)
            }
        }
    }

    /** What the rows are sorted by: how often, how lately, when put on, and the name. */
    private fun rowFacts(): CardRows.Facts {
        val lately = Phone.recent().withIndex().associate { (i, k) -> k to i }
        return CardRows.Facts(
            uses = { i -> i.keysIn().sumOf { Phone.usesOf(it) } },
            recent = { i -> i.keysIn().minOfOrNull { lately[it] ?: Int.MAX_VALUE } ?: Int.MAX_VALUE },
            installed = { i -> i.keysIn().maxOfOrNull { Apps.byKey[it]?.installedAt ?: 0L } ?: 0L },
            label = { i -> if (i is FolderItem) i.name else Apps.labelOf((i as AppItem).key) },
            fresh = { i -> i is AppItem && Apps.byKey[i.key]?.let { Phone.isNew(it) } == true },
        )
    }

    /** Battery level (per cent) and whether it is charging. */
    private fun batteryNow(context: Context): Pair<Int, Boolean> = runCatching {
        val i = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        (level * 100 / scale.coerceAtLeast(1)) to (status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL)
    }.getOrDefault(-1 to false)

    /** Wi-Fi and mobile signal (0 to 4, or -1 when not connected or not known) and whether Bluetooth is on. */
    private data class Signals(val wifi: Int, val mobile: Int, val bluetooth: Boolean)

    private fun signals(context: Context): Signals {
        val wifi = runCatching {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps == null || !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) -1
            else {
                val rssi = if (android.os.Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                when {
                    rssi == Int.MIN_VALUE -> 3
                    rssi >= -55 -> 4
                    rssi >= -66 -> 3
                    rssi >= -77 -> 2
                    rssi >= -88 -> 1
                    else -> 0
                }
            }
        }.getOrDefault(-1)
        val mobile = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 28) context.getSystemService(android.telephony.TelephonyManager::class.java).signalStrength?.level ?: -1 else -1
        }.getOrDefault(-1)
        val bt = runCatching { context.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.isEnabled == true }.getOrDefault(false)
        return Signals(wifi, mobile, bt)
    }

    @Composable
    private fun StatusLine(minute: Int) {
        val context = LocalContext.current
        val sig = remember(minute, Nav.resumes) { signals(context) }
        val (level, charging) = remember(minute, Nav.resumes) { batteryNow(context) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Apps with notifications, as their icons.
            // Tap an app's icon: its newest notification opens (or the app). Tap the rest of the line: the phone's
            // notifications come down (Kevin, 10 December 2026: "can the notifications be picked up from there").
            // The icons take what room is left once the right-hand group (Bluetooth, Wi-Fi, signal, battery) has its own, so
            // the battery never wraps (it did with seven icons, 10 December 2026).
            val noted = Dots.counts.filterValues { it > 0 }.keys.mapNotNull { pkg -> Apps.all.firstOrNull { it.pkg == pkg } }.take(7)
            Row(Modifier.weight(1f).clipToBounds(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (e in noted) Box(
                Modifier.clip(RoundedCornerShape(6.dp)).cardTap(e.label) {
                    val note = Dots.notes[e.pkg]?.firstOrNull()
                    if (note?.open != null) Dots.open(context, note) else Apps.open(context, e.key, null, null)
                }.padding(2.dp),
            ) { AppIcon(e.key, 20.dp) }
            Spacer(Modifier.weight(1f).height(24.dp).cardTap("Notifications") { pullDownNotifications(context) })
            }
            if (sig.bluetooth) KueSettings.Icon(BLUETOOTH, 16.dp, K.Ink, 2f)
            if (sig.wifi >= 0) Bars(sig.wifi, wifi = true)
            if (sig.mobile >= 0) Bars(sig.mobile, wifi = false)
            if (Phone.cardBattery && level >= 0) Text(
                level.toString() + "%" + if (charging) " charging" else "", color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false,
            )
        }
    }

    internal const val CAMERA = "M3 8h4l2-3h6l2 3h4v11H3zM12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"

    /** Opens the phone's own Settings (Kevin, 13 December 2026: "a phone settings link in home page"). */
    internal fun openPhoneSettings(context: android.content.Context) {
        val go = runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (go.isFailure) Ui.say("Phone settings would not open")
    }

    /** Opens the camera for a photo (or, failing that, any camera app). */
    internal fun openCamera(context: Context) {
        val tries = listOf(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
        for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        Ui.say("No camera app found")
    }

    private const val BLUETOOTH = "M7 7l10 10-5 4V3l5 4L7 17"
    private const val WIFI = "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01"

    /** Signal as four bars, the ones reached bright (Wi-Fi with its fan beside them). */
    @Composable
    private fun Bars(level: Int, wifi: Boolean) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            if (wifi) { KueSettings.Icon(WIFI, 15.dp, K.Ink, 2f); Spacer(Modifier.width(2.dp)) }
            for (b in 1..4) Box(Modifier.size(width = 3.dp, height = (3 + b * 3).dp).clip(RoundedCornerShape(1.dp)).background(if (b <= level) K.Ink else K.Ink.copy(alpha = 0.25f)))
        }
    }

    /** The battery as a ring with its number inside; while charging a light runs round it. */
    @Composable
    private fun BatteryRing(minute: Int) {
        val context = LocalContext.current
        val (level, charging) = remember(minute, Nav.resumes) { batteryNow(context) }
        if (level < 0) return
        val part by androidx.compose.animation.core.animateFloatAsState(level / 100f, androidx.compose.animation.core.tween(900), label = "battery")
        val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "charging")
        val turn by spin.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(2400, easing = androidx.compose.animation.core.LinearEasing)), label = "turn")
        val colour = when { level <= 15 -> androidx.compose.ui.graphics.Color(0xFFFF6B6B); charging -> androidx.compose.ui.graphics.Color(0xFF7CE38B); else -> K.Accent }
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 3.5f.dp.toPx()
                val s = Size(size.width - w, size.height - w)
                drawArc(K.Raised, -90f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
                drawArc(colour, -90f, 360f * part, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
                if (charging) drawArc(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f), turn - 90f, 18f, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
            }
            Words(level.toString(), 12, K.Ink, bold = true)
        }
    }

    /**
     * A swipe that moved a row stays in the row (what is left at the row's end isn't passed on, so the page doesn't half
     * turn); a swipe on a row that can't move that way (all its apps showing, or already at its end) turns the page
     * (Kevin, 10 December 2026: "Now very hard to turn pages").
     */
    private val keepSideways = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        var rowMoved = false
        override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            if (consumed.x != 0f) rowMoved = true
            return if (rowMoved) Offset(available.x, 0f) else Offset.Zero
        }
        override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            val kept = if (rowMoved) androidx.compose.ui.unit.Velocity(available.x, 0f) else androidx.compose.ui.unit.Velocity.Zero
            rowMoved = false
            return kept
        }
    }

    /**
     * A part of the card that does something when tapped. A press held past the hold time is the card's own hold (its
     * menu, or a drag), so it does nothing here: otherwise letting go of a hold would also open the clock or weather.
     */
    private fun Modifier.cardTap(label: String, action: () -> Unit): Modifier =
        semantics { role = Role.Button; onClick(label) { action(); true } }.pointerInput(label, action) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val up = waitForUpOrCancellation()
                if (up != null && up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) action()
            }
        }


    /** The agenda opened past its first few (the "+N more" line or the count beside the heading). */
    private var agendaOpen by mutableStateOf(false)

    /**
     * The agenda under the date (Kevin's mock-up, 12 December 2026): a heading with the count and a drop-down, then each
     * event with its time (or ALL DAY) beside its name, behind a light-blue bar. [show] of them; "+N more" opens the rest.
     */
    @Composable
    private fun Agenda(list: List<Feed.Found>, show: Int, context: Context, search: Boolean) {
        val allToday = list.all { it.today }
        Column {
            // The heading: calendar, "Agenda", the count with a drop-down, then the menu dots (open the calendar).
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).cardTap("Agenda") { if (list.size > show || agendaOpen) agendaOpen = !agendaOpen },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.CALENDAR, 22.dp, K.Ink, 2f)
                    Spacer(Modifier.width(10.dp))
                    Text(if (allToday && list.isNotEmpty()) "Today's agenda" else "Agenda", color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                    if (list.isNotEmpty()) Words(list.size.toString() + if (list.size == 1) " event" else " events", 13, K.Soft)
                    if (list.size > show || agendaOpen) {
                        Spacer(Modifier.width(4.dp))
                        KueSettings.Icon(if (agendaOpen) "M6 15l6-6 6 6" else "M6 9l6 6 6-6", 16.dp, K.Soft, 2.2f)
                    }
                }
                Upright(Modifier.padding(horizontal = 8.dp))
                Box(
                    Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).cardTap("Open the calendar") { openCalendar(context) },
                    contentAlignment = Alignment.Center,
                ) { KueSettings.Icon(DOTS, 20.dp, K.Ink, 2f, filled = true) }
            }
            Spacer(Modifier.height(6.dp))
            if (list.isEmpty()) Words(if (Feed.calendarAllowed(context)) "Nothing coming up" else "Calendar: allow it on the feed", 13, K.Soft)
            else Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(K.KueBlue))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (e in list.take(show)) Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).cardTap(e.title) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, e.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val dayWord = if (e.today) "Today" else SimpleDateFormat("EEE d MMM", Locale.UK).format(Date(e.begin))
                        val at = SimpleDateFormat("HH:mm", Locale.UK).format(Date(e.begin))
                        Box(Modifier.width(72.dp)) {
                            if (e.allDay) Box(Modifier.clip(RoundedCornerShape(10.dp)).background(K.KueBlue.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                Words(if (e.today) "ALL DAY" else SimpleDateFormat("EEE", Locale.UK).format(Date(e.begin)).uppercase(Locale.UK), 11, K.Dark, bold = true)
                            } else Words(at, 15, K.KueBlue, bold = true)
                        }
                        Column(Modifier.weight(1f)) {
                            Words(e.title, 15, K.Ink)
                            Words(dayWord + " · " + if (e.allDay) "All day event" else at, 12, K.Soft)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            // The foot: how many more (tap to see them all), then refresh, search and the camera with lines between.
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                val more = list.size - show
                Box(Modifier.weight(1f)) {
                    if (more > 0 || agendaOpen) Words(
                        if (agendaOpen) "Show fewer" else "+ $more more " + if (more == 1) "event" else "events", 14, K.Soft,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).cardTap("More of the agenda") { agendaOpen = !agendaOpen }.padding(vertical = 6.dp),
                    )
                }
                Upright(Modifier.padding(horizontal = 4.dp))
                SideIcon(REFRESH, "Refresh the agenda") { Feed.refreshCalendar(context) }
                if (search) {
                    Upright(Modifier.padding(horizontal = 4.dp))
                    SideIcon(KueSettings.Icons.SEARCH, "Search") { Drawer.searchFirst = true; Nav.drawer = true }
                    Upright(Modifier.padding(horizontal = 4.dp))
                    SideIcon(CAMERA, "Camera") { openCamera(context) }
                    Upright(Modifier.padding(horizontal = 4.dp))
                    SideIcon(KueSettings.Icons.GEAR, "Phone settings") { openPhoneSettings(context) }
                }
            }
        }
    }

    /** A map pin, in lines. */
    private const val PIN = "M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11zM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"

    /** One of the bar's three: a drawn icon in Kue yellow and its name in white. */
    @Composable
    private fun LineAction(path: String, label: String, modifier: Modifier, onTap: () -> Unit) {
        Row(
            modifier.fillMaxHeight().cardTap(label) { onTap() }.padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            KueSettings.Icon(path, 22.dp, K.Accent, 2.2f)
            Spacer(Modifier.width(7.dp))
            // Smaller if the phone's text is set large, never cut.
            var fit by remember(label) { mutableFloatStateOf(1f) }
            Text(
                label, color = K.Ink, fontSize = (14.5f * fit).sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false,
                onTextLayout = { if (it.didOverflowWidth && fit > 0.6f) fit -= 0.05f },
            )
        }
    }

    /** The day an event falls on (an all-day one is stored at midnight UTC, so it is read in UTC). */
    private fun dayOf(e: Feed.Found): java.time.LocalDate =
        java.time.Instant.ofEpochMilli(e.begin).atZone(if (e.allDay) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault()).toLocalDate()

    /**
     * The weather at the top of the card: the place (tap for places, swipe the panel sideways between them), Details, and
     * five days across. A tap on a day opens the full forecast. The appointments that shared this panel are under the
     * date now (Kevin, 16 December 2026: "put weather top").
     */
    @Composable
    private fun WeatherAcross(context: Context) {
        val w = weather
        val today = java.time.LocalDate.now()
        val days = (0 until 5).map { today.plusDays(it.toLong()) }
        // A sideways swipe on the panel moves through the weather places (Kevin, 13 December 2026, 00:32: "different
        // locations that can be swiped through from the front"); the swipe is taken here, so the page doesn't turn.
        val places = allPlaces
        val at = places.indexOf(Phone.weatherPlace).coerceAtLeast(0)
        val swipe = if (places.size < 2) Modifier else Modifier.pointerInput(places, at) {
            var moved = 0f
            detectHorizontalDragGestures(
                onDragStart = { moved = 0f },
                onHorizontalDrag = { change, dx -> change.consume(); moved += dx },
                onDragEnd = {
                    if (kotlin.math.abs(moved) > 60.dp.toPx()) showPlace(places[(at + (if (moved < 0) 1 else -1) + places.size) % places.size])
                },
            )
        }
        Column(Modifier.fillMaxWidth().then(swipe)) {
            // The place the weather is for, where "Diary" was (Kevin, 13 December 2026, 00:32: "diary looks odd just
            // above weather, I would like the place of weather to show"); a dot for each place when there are several.
            // The place takes all the room the refresh and Details leave (Kevin, 13 December 2026, 00:43: "truncated").
            Row(verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(PIN, 22.dp, K.Ink, 2f)
                Spacer(Modifier.width(8.dp))
                Text(
                    w?.place ?: if (Phone.weatherPlace.isEmpty()) "Here" else Phone.weatherPlace.substringBefore('|'),
                    color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).cardTap("Weather places") { Nav.sheet = Sheet.WeatherPlace },
                )
                if (places.size > 1) {
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        places.indices.forEach { i -> Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (i == at) K.Accent else K.Soft.copy(alpha = 0.5f))) }
                    }
                }
              }
                Spacer(Modifier.width(4.dp))
                Text(
                    "Details ›", color = K.KueBlue, fontSize = 13.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).cardTap("Weather details") { Nav.sheet = Sheet.Weather }.padding(vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                days.forEachIndexed { i, day ->
                    if (i > 0) Upright()
                    val wd = w?.days?.firstOrNull { it.date == day.toString() }
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).cardTap("Weather for " + day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)) { Nav.sheet = Sheet.Weather },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            day.format(java.time.format.DateTimeFormatter.ofPattern("EEE", Locale.UK)).uppercase(Locale.UK),
                            color = if (i == 0) K.Accent else K.Soft, fontSize = 12.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false,
                            fontWeight = if (i == 0) androidx.compose.ui.text.font.FontWeight.Bold else null,
                        )
                        if (wd != null) {
                            WeatherPics.Pic(describe(wd.code).second, 26.dp)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(Math.round(wd.high).toString() + "°", color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false)
                                Spacer(Modifier.width(3.dp))
                                Text(Math.round(wd.low).toString() + "°", color = K.Soft, fontSize = 11.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false)
                            }
                        } else Spacer(Modifier.height(44.dp))
                    }
                }
            }
        }
    }

    /**
     * The diary under the date: what is on today, then the next one coming, or how many more today. A tap opens the
     * calendar; the arrow reads it again.
     */
    @Composable
    private fun DiaryLines(events: List<Feed.Found>, context: Context) {
        val today = java.time.LocalDate.now()
        fun at(e: Feed.Found) = if (e.allDay) "All day" else SimpleDateFormat("HH:mm", Locale.UK).format(Date(e.begin))
        val list = events.filter { dayOf(it) <= today }
        val line1 = if (list.isEmpty()) "Today: nothing on" else "Today: " + at(list[0]) + " · " + list[0].title.trim()
        val line2 = when {
            list.size >= 2 -> at(list[1]) + " · " + list[1].title.trim() + if (list.size > 2) "  +" + (list.size - 2) + " more" else ""
            else -> events.firstOrNull { dayOf(it) > today }?.let { n ->
                "Next: " + dayOf(n).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)) + ", " + at(n).replaceFirstChar { it.lowercase() } + " · " + n.title.trim()
            } ?: if (Feed.calendarAllowed(context)) "Nothing else this week" else "Calendar: allow it on the feed"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(androidx.compose.foundation.layout.IntrinsicSize.Min).clip(RoundedCornerShape(8.dp)).cardTap("Open the calendar") { openCalendar(context) },
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(K.KueBlue))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(line1, color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(line2, color = K.Soft, fontSize = 13.sp, fontFamily = K.Poppins, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            Box(
                Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape).cardTap("Refresh the diary") { Feed.refreshCalendar(context) },
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(REFRESH, 20.dp, K.Soft, 2f) }
        }
    }

    /** Three dots, upright: the agenda's menu (opens the phone's calendar). */
    private const val DOTS = "M12 6.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM12 13.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM12 20.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3z"

    /** The phone's calendar, at today. */
    private fun openCalendar(context: Context) {
        val uri = android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { android.content.ContentUris.appendId(it, System.currentTimeMillis()) }.build()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Ui.say("No calendar app found") }
    }

    /**
     * The 5 day outlook across the card under the time (Kevin, 12 December 2026, 14:01: "revert the weather 5 days
     * laterally again"): a heading like the agenda's, then each day's name, picture, high and low. Tap: the week.
     */
    @Composable
    private fun Outlook() {
        val w = weather
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).cardTap("Weather") { Nav.sheet = Sheet.Weather }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(WEATHER, 24.dp, K.Ink, 1.8f)
                Spacer(Modifier.width(10.dp))
                Text("Weather", color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                Text("Tap for details ›", color = K.KueBlue, fontSize = 13.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(8.dp))
            if (w == null) { Words(weatherProblem.ifEmpty { "Getting the weather" }, 12, K.Soft); return@Column }
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                w.days.take(5).forEachIndexed { i, d ->
                    if (i > 0) Upright()
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val name = runCatching { SimpleDateFormat("EEE", Locale.UK).format(SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(d.date)!!) }.getOrDefault(d.date)
                        Text(name.uppercase(Locale.UK), color = K.Soft, fontSize = 12.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false)
                        Spacer(Modifier.height(2.dp))
                        WeatherPics.Pic(describe(d.code).second, 26.dp)
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(Math.round(d.high).toString() + "°", color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, softWrap = false)
                            Spacer(Modifier.width(4.dp))
                            Text(Math.round(d.low).toString() + "°", color = K.Soft, fontSize = 12.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    /** One hour: its time, picture, temperature, chance of rain and wind (mph, the arrow pointing where it blows). */
    @Composable
    private fun HourCell(h: Forecast.Hour, detail: Boolean = Phone.cardHourDetail) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Words(h.time.take(2), 11, K.Soft)
            WeatherPics.Pic(describe(h.code, h.day).second, 18.dp)
            Words(Math.round(h.temp).toString() + "°", 13, K.Ink, bold = true)
            if (detail) Words(h.rain.toString() + "%", 10, if (h.rain >= 50) K.KueBlue else K.Soft)
            if (detail && h.wind >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Words(Math.round(h.wind).toString(), 10, K.Soft)
                Box(Modifier.rotate(h.windFrom + 180f)) { Words("↑", 10, K.Soft) }
            }
        }
    }

    @Composable
    private fun StepsRing(steps: Int?, modifier: Modifier) {
        val part = ((steps ?: 0).toFloat() / Phone.stepGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(modifier, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 3.dp.toPx()
                val s = Size(size.width - w, size.height - w)
                drawArc(K.Raised, -90f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
                drawArc(K.Accent, -90f, 360f * part, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
            }
            WeatherPics.Foot(22.dp, K.Ink)
        }
    }

    /** The next alarm: its time when it is within a day, else its day and time. */
    private fun nextAlarmShort(context: Context): String? = runCatching {
        val a = context.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock ?: return null
        val soon = a.triggerTime - System.currentTimeMillis() < 86_400_000L
        SimpleDateFormat(if (soon) "HH:mm" else "EEE HH:mm", Locale.UK).format(Date(a.triggerTime))
    }.getOrNull()

    private fun battery(context: Context): String = runCatching {
        val i = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
        (level * 100 / scale.coerceAtLeast(1)).toString() + "%" + if (charging) " · charging" else ""
    }.getOrDefault("")

    private fun countdown(c: String): String? = runCatching {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(c.substringBefore('|'))!!.time
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val days = Math.round((date - today) / 86_400_000.0).toInt()
        if (days < 0) null else c.substringAfter('|') + ": " + if (days == 0) "today" else if (days == 1) "tomorrow" else "$days days"
    }.getOrNull()

    /** The weather for the coming week, opened by tapping the weather. */
    @Composable
    fun WeekSheet() {
        val context = LocalContext.current
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { refresh(context) } }
        val w = weather
        Sheets.Frame(if (w == null) "Weather" else "Weather · " + w.place, end = { IconButton(KueSettings.Icons.EDIT, "Pick a place") { Nav.sheet = Sheet.WeatherPlace } }) {
            if (w == null) Words(weatherProblem.ifEmpty { "Getting the weather" }, 14, K.Soft)
            else {
                val (words, pic) = describe(w.code, w.day)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeatherPics.Pic(pic, 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Words(Math.round(w.temp).toString() + "° now, " + words.lowercase(Locale.UK) + if (w.rainSoon > 0) ". Rain in the next 3 hours: " + w.rainSoon + "%" else "", 15, modifier = Modifier.weight(1f))
                }
                // The next 24 hours, swiped along.
                if (w.hours.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (h in w.hours) HourCell(h, detail = true)
                }
                for (d in w.days) {
                    val (dw, dp) = describe(d.code)
                    val name = runCatching { SimpleDateFormat("EEE d", Locale.UK).format(SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(d.date)!!) }.getOrDefault(d.date)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Words(name, 14, modifier = Modifier.width(64.dp))
                        Box(Modifier.width(36.dp)) { WeatherPics.Pic(dp, 24.dp) }
                        Column(Modifier.weight(1f)) {
                            Words(dw, 14)
                            Words("Sunrise " + d.sunrise + " · sunset " + d.sunset, 11, K.Soft)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Words(Math.round(d.high).toString() + "° / " + Math.round(d.low) + "°", 14, K.Accent)
                            if (d.rain > 0) Row(verticalAlignment = Alignment.CenterVertically) { WeatherPics.Drop(10.dp); Spacer(Modifier.width(3.dp)); Words(d.rain.toString() + "%", 12, K.KueBlue) }
                        }
                    }
                }
                Words(if (source.startsWith("Met Office")) "Weather: UK Met Office (CC BY-SA 4.0), through Open-Meteo (open-meteo.com)" else "Weather: Open-Meteo (open-meteo.com), CC BY 4.0", 11, K.Soft)
            }
        }
    }

    /**
     * The weather's places: where the phone is, then the saved places (tap to show one, the bin to take it off), and a
     * place typed to find and save (Kevin, 13 December 2026, 00:32: "be able to save different locations"). On the card
     * they are swiped through in this order.
     */
    @Composable
    fun PlaceSheet() {
        val context = LocalContext.current
        var typed by remember { mutableStateOf("") }
        val found by produceState(emptyList<Triple<String, Double, Double>>(), typed) {
            value = if (typed.trim().length < 3) emptyList() else { delay(350); withContext(Dispatchers.IO) { searchPlaces(typed) } }
        }
        Sheets.Frame("Weather places") {
            Words("Swipe the diary on the card sideways to move between these.", 13, K.Soft)
            More.ChoiceRow("Where the phone is", Phone.weatherPlace.isEmpty()) {
                if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) Host.ask(Manifest.permission.ACCESS_COARSE_LOCATION)
                showPlace("")
                Nav.sheet = Sheet.Weather
            }
            for (p in Phone.weatherPlaces) androidx.compose.runtime.key(p) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { More.ChoiceRow(p.substringBefore('|'), Phone.weatherPlace == p) { showPlace(p); Nav.sheet = Sheet.Weather } }
                    IconButton(KueSettings.Icons.BIN, "Take " + p.substringBefore('|') + " off") {
                        Phone.chooseWeatherPlaces(Phone.weatherPlaces - p)
                        if (Phone.weatherPlace == p) showPlace("")
                    }
                }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(horizontal = 14.dp, vertical = 14.dp)) {
                if (typed.isEmpty()) Words("Add a place: type it, such as Whetstone", 15, K.Soft)
                androidx.compose.foundation.text.BasicTextField(
                    value = typed, onValueChange = { typed = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(K.Accent), modifier = Modifier.fillMaxWidth(),
                )
            }
            for ((name, lat, lon) in found) More.ChoiceRow(name, false) {
                val p = name.substringBefore(',') + "|" + lat + "|" + lon
                Phone.chooseWeatherPlaces(Phone.weatherPlaces + p)
                showPlace(p)
                typed = ""
                Nav.sheet = Sheet.Weather
            }
        }
    }

}
