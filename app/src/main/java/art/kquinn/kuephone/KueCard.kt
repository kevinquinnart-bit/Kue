// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.app.AlarmManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import art.kquinn.kuephone.KueSettings.field
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONObject

/**
 * The Kue card. KuePhone draws it itself, so it sits on a page, the feed or the dock like any widget: hold to move it,
 * Resize to size it. Taller, it shows more: time and date and the weather; then the next events; then steps and the
 * extras chosen in Settings. Weather: five forecast models combined through Open-Meteo (free, no key): the Met Office,
 * ECMWF, Germany's DWD, the US NOAA and Meteo-France; the Met Office alone, then Open-Meteo's usual mix, if that answer
 * can't be read. Credited on the card. In the week's sheet a tap on a day shows that day hour by hour.
 */
object KueCard {
    /** Its number among the widgets: below any number Android gives a real widget. */
    const val ID = -100

    /** The height it starts at; it then fits itself to what it shows. */
    const val FULL_DP = 300

    /** The panel the finger last went down on in the card (null: between panels), so a hold opens that panel's menu. */
    var pressedPanel: String? = null

    /** Where that was on the screen, and where the boxes start there. */
    private var pressedAt = Offset.Zero
    private var cardAt = Offset.Zero

    /** How far round what a panel shows is still that panel's: the blank in its box. In dp, and in pixels. */
    private const val ROUND_DP = 24
    private var round = 0f

    /**
     * The panel a hold is for: the one under the finger, or, on the blank round it in its box, the nearest one. Null
     * when there is none by it.
     */
    fun heldPanel(): String? {
        pressedPanel?.let {
            return it
        }
        val on = Store.layout.panels
        return boxes
            .filterKeys { it in on }
            .mapValues { (_, b) ->
                maxOf(
                    b.left - pressedAt.x,
                    pressedAt.x - b.right,
                    b.top - pressedAt.y,
                    pressedAt.y - b.bottom,
                    0f,
                )
            }
            .minByOrNull { it.value }
            ?.takeIf { it.value <= round }
            ?.key
    }

    /** Marks the panel under the finger as it goes down, without taking the touch (see [pressedPanel]). */
    private fun Modifier.panelPress(key: String): Modifier = onGloballyPositioned {
        boxes[key] = it.boundsInRoot()
    }
        .pointerInput(key) {
            awaitEachGesture {
                awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                pressedPanel = key
            }
        }

    /** Each panel on the dashboard on the screen. */
    private val boxes = HashMap<String, Rect>()

    fun boxOf(key: String): Rect? = boxes[key]

    /** Set once (MainActivity): the apps on the card's page go into its rows when it is next drawn. */
    var fillPending by mutableStateOf(false)

    /** Set once (MainActivity): the card goes back to the first page with that page's apps in it. */
    var homePending by mutableStateOf(false)

    /** Where the weather last came from, for the credit line. */
    var source by mutableStateOf("Open-Meteo")
        private set

    /**
     * A new app or shortcut on the home screen (installed, or sent by Chrome's "Add to home screen" or "Install app"):
     * into the Kue card's rows when the card holds apps, so it is on page 1 where it is seen; else the first free
     * place. One in a folder stays in it too. First in the second row, where it is seen; rows that sort themselves show
     * it there anyway.
     */
    fun addNew(l: Layout, key: String): Layout {
        if (l.hasIcon(key)) return l
        val item = AppItem(key)
        if (!holdsApps(l)) return l.addApp(key)
        return l.intoCard(item.id, item, before = l.cardItems.getOrNull(l.cardSplit.coerceAtLeast(0)))
    }

    /** Whether the card is on a home page with apps in it. */
    fun holdsApps(l: Layout = Store.layout): Boolean =
        Phone.cardApps && l.widgets.any { it.widgetId == ID && it.page >= 0 }

    /** The one just let go in the rows: its row slides so it is seen where it was put. */
    var reveal by mutableStateOf<String?>(null)

    /** The one being dragged along the rows and the place the others have made for it; null when none is. */
    var moving by mutableStateOf<CardMove?>(null)

    /**
     * The folder in the rows that takes the app being dragged if it is let go now (outlined in yellow); null when none.
     */
    var into by mutableStateOf<String?>(null)

    /** The row the finger came over last, and when. */
    private var cameOver: Pair<Int, Long>? = null

    /** How long an app waits over the other row before that row makes room, so a folder there can be reached first. */
    private const val SETTLE_MS = 300L

    /** Nothing is being dragged along the rows (any more). */
    fun stopMoving() {
        moving = null
        into = null
        cameOver = null
    }

    /** Each row's sliding state (0 the first), and how many places at its start aren't apps (the Most used folder). */
    private val sliding = HashMap<Int, Pair<LazyListState, Int>>()

    /**
     * What one place in a row shows: the app itself; the one being dragged, gone to the other row; or its place there.
     */
    private enum class Place {
        HERE,
        AWAY,
        GAP,
    }

    private const val GAP = "gap:"

    /**
     * The finger holding [id] is over row [row], [x] from its left edge: it gets the place there and the others move
     * along. An [app] held on the middle of a folder is going in it, so that folder keeps still. Goes by where each
     * place in the row ends up, not by icons still on their way there.
     */
    fun makeRoom(id: String, row: Int, x: Float, app: Boolean, letGo: Boolean = false) {
        val (state, lead) = sliding[row] ?: return
        val clock = SystemClock.uptimeMillis()
        if (cameOver?.first != row) cameOver = row to clock
        val from = shownRows.indexOfFirst { id in it }
        val rest = shownRows.getOrNull(row)?.filter { it != id } ?: return
        if (from < 0) return
        val was = moving?.takeIf { it.id == id } ?: CardMove(id, from, shownRows[from].indexOf(id))
        val info = state.layoutInfo
        val seen =
            info.visibleItemsInfo.filter {
                it.size > 0 && it.offset < info.viewportEndOffset && it.offset + it.size > info.viewportStartOffset
            }
        if (seen.isEmpty()) {
            if (rest.isEmpty() && was.row != row) moving = CardMove(id, row, 0)
            return
        }
        // The row hasn't been laid out since the last move yet: looked at again in a moment.
        val now = was.index.takeIf { was.row == row }
        val at = seen.firstOrNull { it.key == id || it.key == GAP + id }?.index?.minus(lead)
        if (now != null && at != null && at != now || now == null && at != null) return
        val inside = x.coerceIn(info.viewportStartOffset + 1f, info.viewportEndOffset - 1f)
        val under = seen.firstOrNull { inside >= it.offset && inside < it.offset + it.size }
        val key = under?.key
        val wait = app && now == null && !letGo && clock - (cameOver?.second ?: 0L) < SETTLE_MS
        // At the very end of a row with more to come, the row slides on and no folder going by takes the app.
        val slides =
            under != null &&
                (state.canScrollForward && inside > info.viewportEndOffset - under.size * CardMove.SIDE ||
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
        val place =
            when (key) {
                null -> if (inside < seen.first().offset) 0 else rest.size
                id,
                GAP + id -> now ?: return
                "most-used" -> 0
                else -> CardMove.place(rest, key as String, now) ?: return
            }
        move(was, CardMove(id, row, place))
    }

    private fun move(was: CardMove, next: CardMove) {
        if (next == was) {
            if (moving == null) moving = was
            return
        }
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
            id in l.cardItems -> "in the dashboard"
            l.spots[id] != null -> "on page " + (l.spots[id]!!.page + 1)
            l.contains(key) -> "on your KuePhone home screen"
            else -> "not on the home screen"
        }
    }

    /** Where a widget on [page] is, in words. */
    fun where(page: Int): String =
        when (page) {
            Layout.FEED_PAGE -> "on the feed"
            Layout.DOCK_PAGE -> "in the dock"
            else -> "on page " + (page + 1)
        }

    // Weather

    var weather by mutableStateOf<Forecast.Weather?>(null)
        private set

    var weatherProblem by mutableStateOf("")
        private set

    fun describe(code: Int, day: Boolean = true) = Forecast.describe(code, day)

    private fun read(json: String, place: String, nowHour: String, at: Long) = Forecast.read(json, place, nowHour, at)

    /** Places matching [name] from Open-Meteo's place search: (shown name, latitude, longitude). */
    fun searchPlaces(name: String): List<Triple<String, Double, Double>> = runCatching {
        val url =
            "https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&format=json&name=" +
                Uri.encode(name.trim())
        val body = Net.http.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }
        val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
        (0 until a.length()).map { i ->
            val r = a.getJSONObject(i)
            // The county (admin2) tells two places of one name apart.
            val area = r.optString("admin2").ifEmpty { r.optString("admin1") }.ifEmpty { null }
            Triple(
                listOfNotNull(r.optString("name"), area, r.optString("country").ifEmpty { null }).joinToString(", "),
                r.getDouble("latitude"),
                r.getDouble("longitude"),
            )
        }
    }
        .getOrElse {
            Report.note("place search: " + it.message)
            emptyList()
        }

    /** Where the weather is for: the place picked, or the phone's last known place (null when neither). */
    private fun where(context: Context): Triple<String, Double, Double>? {
        Phone.weatherPlace
            .split('|')
            .takeIf { it.size == 3 }
            ?.let { p ->
                val lat = p[1].toDoubleOrNull()
                val lon = p[2].toDoubleOrNull()
                if (lat != null && lon != null) return Triple(p[0], lat, lon)
            }
        if (
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        )
            return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val fix =
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time } ?: return null
        // The place's name: the most local name the phone's lookup gives. Which names came back goes in the report.
        val name =
            runCatching {
                @Suppress("DEPRECATION")
                val a = Geocoder(context, Locale.UK).getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull()
                Report.note(
                    "weather place names: " +
                        (if (a == null) "none came back"
                        else
                            listOf(
                                    "district" to a.subLocality,
                                    "town" to a.locality,
                                    "area" to a.subAdminArea,
                                    "county" to a.adminArea,
                                    "postcode" to a.postalCode,
                                )
                                .joinToString(", ") { (k, v) -> k + (if (v.isNullOrBlank()) " no" else " yes") })
                )
                a?.subLocality ?: a?.locality ?: a?.subAdminArea ?: a?.postalCode?.substringBefore(' ')
            }
                .getOrNull() ?: "Here"
        return Triple(name, fix.latitude, fix.longitude)
    }

    /** Each place's weather as last fetched, so swiping between places shows it straight away. */
    private val byPlace = ConcurrentHashMap<String, Forecast.Weather>()

    /** Every place the card can show: where the phone is (""), then the saved ones. */
    private val allPlaces: List<String>
        get() = listOf("") + Phone.weatherPlaces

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
            weatherProblem =
                if (Phone.weatherPlace.isEmpty()) "Allow location, or pick a place" else "Couldn't read the place"
            return
        }
        runCatching {
            val base =
                "https://api.open-meteo.com/v1/forecast?latitude=" +
                    place.second +
                    "&longitude=" +
                    place.third +
                    "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,precipitation_probability,precipitation,is_day,wind_speed_10m,wind_direction_10m,cloud_cover_low&wind_speed_unit=mph" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max,precipitation_sum&timezone=auto&forecast_days=7"
            // The combined answer asks each model for its rain in mm (the models give no chance of their own).
            val all =
                "https://api.open-meteo.com/v1/forecast?latitude=" +
                    place.second +
                    "&longitude=" +
                    place.third +
                    "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,precipitation,is_day,wind_speed_10m,wind_direction_10m,cloud_cover_low&wind_speed_unit=mph" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_sum&timezone=auto&forecast_days=7" +
                    "&models=" +
                    Forecast.MODELS.joinToString(",")
            val hour = SimpleDateFormat("yyyy-MM-dd'T'HH:00", Locale.UK).format(Date())
            fun get(url: String) = runCatching {
                Net.http.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }
            }
                .getOrNull()
            // Five models combined first; then the Met Office alone; then Open-Meteo's usual mix.
            var body = get(all)
            var w = body?.let { read(it, place.first, hour, System.currentTimeMillis()) }
            var from = "Combined via Open-Meteo"
            if (w == null || w.hours.isEmpty()) {
                Report.note("weather: the combined answer couldn't be read; using the Met Office alone")
                body = get("$base&models=ukmo_seamless")
                w = body?.let { read(it, place.first, hour, System.currentTimeMillis()) }
                from = "Met Office via Open-Meteo"
            }
            if (w == null || w.hours.isEmpty()) {
                Report.note("weather: the Met Office answer couldn't be read; using Open-Meteo's usual mix")
                body = get(base.replace(",cloud_cover_low", ""))
                w = body?.let { read(it, place.first, hour, System.currentTimeMillis()) }
                from = "Open-Meteo"
            }
            if (w != null && body != null) {
                byPlace[key] = w
                if (Phone.weatherPlace != key) return
                weather = w
                source = from
                weatherProblem = ""
                context
                    .getSharedPreferences("kuecard", Context.MODE_PRIVATE)
                    .edit()
                    .putString("w", body)
                    .putString("wp", place.first)
                    .putString("ws", from)
                    .apply()
            } else weatherProblem = "No weather: check the internet"
        }
            .onFailure {
                weatherProblem = "No weather: check the internet"
                Report.note("weather: " + it.message)
            }
    }

    /** The last weather kept, shown straight away while a newer one is fetched. */
    fun restore(context: Context) {
        if (weather != null) return
        val p = context.getSharedPreferences("kuecard", Context.MODE_PRIVATE)
        val body = p.getString("w", null) ?: return
        source = p.getString("ws", null) ?: "Open-Meteo"
        weather =
            read(
                body,
                p.getString("wp", "") ?: "",
                SimpleDateFormat("yyyy-MM-dd'T'HH:00", Locale.UK).format(Date()),
                0L,
            )
    }

    // Steps

    /** Whether the phone has a step counter inside it. */
    fun hasStepCounter(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun stepsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /**
     * Steps today. The phone's counter counts from when it was last switched on; KuePhone keeps the count it saw at the
     * start of each day (the last count from the day before), so today's steps are the difference. Null when it can't
     * be read. Call off the main thread.
     */
    suspend fun stepsToday(context: Context): Int? {
        if (!hasStepCounter(context) || !stepsAllowed(context)) return null
        val sm = context.getSystemService(SensorManager::class.java) ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        val count =
            withTimeoutOrNull(4000) {
                suspendCancellableCoroutine<Float> { c ->
                    val l =
                        object : SensorEventListener {
                            override fun onSensorChanged(e: SensorEvent) {
                                sm.unregisterListener(this)
                                if (c.isActive) c.resume(e.values[0])
                            }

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
            base =
                when {
                    count < base || (last >= 0f && count < last) -> 0f
                    last >= 0f && p.getString("stepsDay", "") != today -> last
                    else -> count
                }
            p.edit().putString("stepsDay", today).putFloat("stepsBase", base).apply()
        }
        p.edit().putFloat("stepsLast", count).apply()
        return (count - base).toInt().coerceAtLeast(0)
    }

    // The card

    /** Steps are back. */
    const val SHOW_STEPS = true
    /** The camera is at the end of the search bar in the card, so its own card switch stays hidden. */
    const val SHOW_CAMERA = false

    /** Today's steps came from Health Connect (the day's true total), not the phone's counter. */
    private var stepsFromHealth by mutableStateOf(false)

    /**
     * The day's steps in the card's top right: the ring, the count, and where it comes from. Tap: allow Health Connect
     * if it isn't allowed yet, otherwise the steps behind it (KueHealth's steps page, or the week here: [Health.show]).
     */
    @Composable
    private fun StepsCorner(steps: Int?, context: Context) {
        // Level with the time and date beside it: the ring is the height of the time, and the count is one line, the
        // height of the date.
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
            Box(Modifier.height(TIME_LINE), contentAlignment = Alignment.Center) {
                StepsRing(steps, Modifier.size(TIME_LINE))
            }
            Text(
                buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = K.Ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    ) {
                        append(if (steps == null) "0" else "%,d".format(Locale.UK, steps))
                    }
                    withStyle(SpanStyle(color = K.Soft, fontSize = 12.sp)) {
                        append(
                            when {
                                stepsFromHealth -> " steps"
                                Steps.available(context) -> " tap to allow"
                                else -> " steps"
                            }
                        )
                    }
                },
                fontSize = 15.sp,
                fontFamily = K.Poppins,
                maxLines = 1,
                softWrap = false,
            )
        }
    }

    /**
     * The health square: the four picked readings two by two, each in its own pill: a drawn icon on a round of its
     * colour, the number, and its unit under it. Each pill is its own tap: allow what isn't allowed yet, otherwise the
     * data behind that reading ([Health.show]).
     */
    @Composable
    internal fun HealthSquare(
        steps: Int?,
        values: Map<String, String?>,
        ok: Boolean,
        now: Date,
        context: Context,
        tall: Boolean = false,
    ) {
        val tap = { k: Health.Kind ->
            if (!ok && Steps.available(context)) Host.askSteps() else Health.show(context, k.key)
        }
        Stretched(tall) { stretch ->
            for ((r, row) in Health.chosen.take(4).chunked(2).withIndex()) {
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (stretch) Modifier.weight(1f, fill = false).heightIn(max = 72.dp) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (k in row) {
                        val value =
                            if (k.key == "steps")
                                steps?.let {
                                    if (it > 9_999) String.format(Locale.UK, "%.1fk", it / 1000.0)
                                    else "%,d".format(Locale.UK, it)
                                }
                            else values[k.key]
                        val since = if (value == null) null else Health.since(Health.taken[k.key], now.toInstant())
                        HealthCell(
                            k,
                            value,
                            Modifier.weight(1f)
                                .then(if (stretch) Modifier.fillMaxHeight() else Modifier)
                                .clip(TILE)
                                .cardTap(k.name) { tap(k) },
                            if (since != null) K.Soft else healthInk(k.key, value, steps),
                            since ?: k.unit,
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (!ok && Steps.available(context))
                Text(
                    "Tap to allow",
                    color = K.Soft,
                    fontSize = 12.sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.cardTap("Allow health readings") { Host.askSteps() },
                )
        }
    }

    /** A column that fills the height it has when that is a set height; its rows can then share it. */
    @Composable
    private fun Stretched(
        tall: Boolean,
        content: @Composable ColumnScope.(Boolean) -> Unit,
    ) =
        Column(
            Modifier.fillMaxWidth().then(if (tall) Modifier.fillMaxHeight() else Modifier),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            content(tall)
        }

    /** A reading's tile: its corners bend less than the box it sits in, so four together fit it. */
    private val TILE = RoundedCornerShape(12.dp)

    /**
     * The colour of a health number: heart rate normal 50 to 100, amber outside, red below 40 or above 130; blood
     * oxygen normal from 95%, amber 92 to 94, red below 92; sleep amber under 6 hours; steps Kue yellow once the day's
     * goal is reached; calories never coloured. A reading half an hour old is grey ([Health.since]). Only the number
     * changes, never the icon.
     */
    private fun healthInk(key: String, value: String?, steps: Int?): Color {
        val ink = K.Ink
        return when (key) {
            "heart" ->
                value?.toIntOrNull()?.let {
                    if (it < 40 || it > 130) K.Bad else if (it < 50 || it > 100) K.Warn else ink
                } ?: ink
            "oxygen" ->
                value?.removeSuffix("%")?.toIntOrNull()?.let { if (it < 92) K.Bad else if (it < 95) K.Warn else ink }
                    ?: ink
            "sleep" ->
                value?.let { v ->
                    val h = v.substringBefore('h').trim().toIntOrNull() ?: return ink
                    val m = v.substringAfter('h', "0").trim().toIntOrNull() ?: 0
                    if (h * 60 + m < 360) K.Warn else ink
                } ?: ink
            "steps" -> if (steps != null && steps >= Phone.stepGoal) K.Accent else ink
            else -> ink
        }
    }

    /** A box like the others, fully round at its ends unless it is given another [shape]. */
    private fun Modifier.pill(shape: RoundedCornerShape = RoundedCornerShape(50)): Modifier =
        with(Styles) { box(shape) }

    @Composable
    private fun HealthCell(
        k: Health.Kind,
        value: String?,
        modifier: Modifier,
        ink: Color = K.Ink,
        under: String = k.unit,
    ) {
        // One quiet shade for them all, so the colour is in the sign alone.
        Row(
            modifier
                .background(K.Raised.copy(alpha = 0.5f), TILE)
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (k.key == "steps") WeatherPics.Footprints(24.dp, k.colour)
                else KueSettings.Icon(k.icon, 21.dp, k.colour, 2.2f, filled = k.filled)
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                // Never cut: over 9,999 steps it reads "10.2k", and anything still too wide for its quarter steps down
                // in size until it fits.
                var fit by remember(value) { mutableFloatStateOf(1f) }
                Text(
                    value ?: "-",
                    color = ink,
                    fontSize = (14f * fit).sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    lineHeight = 18.sp,
                    onTextLayout = { if (it.didOverflowWidth && fit > 0.6f) fit -= 0.05f },
                )
                var unitFit by remember(under) { mutableFloatStateOf(1f) }
                Text(
                    under,
                    color = K.Soft,
                    fontSize = (11f * unitFit).sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                    lineHeight = 13.sp,
                    onTextLayout = { if (it.didOverflowWidth && unitFit > 0.6f) unitFit -= 0.05f },
                )
            }
        }
    }

    /**
     * The right-hand column's width: the steps above, refresh, search and the camera beside the agenda; the same, so
     * the two dividers make one line.
     */
    private val SIDE = 124.dp

    /** The height of the time's line; the steps ring matches it so the two sit level. */
    private val TIME_LINE = 52.dp

    /** An alarm clock, drawn in lines. */
    private const val ALARM =
        "M12 20.5a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM12 10v3.5l2.5 1.5M3.5 6.5l3-2.5M20.5 6.5l-3-2.5M7.5 19l-1.5 2M16.5 19l1.5 2"

    /** Whether the card's panel [name] shows on this home screen (each a switch in Settings › Kue card). */
    fun on(name: String): Boolean = name in Store.layout.panels

    /** Quick dial [id] (0: the card's own; else a panel on its own): see [Dial]. */
    @Composable private fun QuickDial(context: Context, id: Int) = Dial.Panel(context, id)

    /**
     * The time and date, the next alarm and (with the status line off) the battery. [room]: its width in dp, so the
     * time sizes itself to it; [beside]: another panel shares its line, so it stays a little smaller.
     */
    @Composable
    private fun Clock(
        modifier: Modifier,
        now: Date,
        minute: Int,
        room: Float,
        beside: Boolean,
        context: Context,
        big: Boolean = false,
    ) {
        Box(
            modifier.clip(RoundedCornerShape(12.dp)).cardTap("Clock") {
                runCatching {
                    context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val alarm = nextAlarmShort(context)
            val battery = !Phone.cardStatus && Phone.cardBattery
            // The alarm clock grows with the time, so it stands about as tall as the figures; with an alarm set, its
            // day and time grow with it. Five characters such as "20:08" are 2.85 times the letter size across; a small
            // "pm" after them adds about 0.6.
            val wide = if (Clocks.full) 2.85f else 3.45f
            val free = room - (if (beside) 14f else 6f) - (if (battery) 40f else 0f)
            val alarmShare = if (alarm == null) 0.8f else if (Clocks.full) 0.86f else 1.18f
            val alarmLeast = if (alarm == null) 24f else if (Clocks.full) 36f else 52f
            val timeSp =
                minOf(free / (wide + alarmShare), (free - alarmLeast) / wide)
                    .coerceIn(if (beside) 20f else 30f, if (beside) 72f else if (big) 130f else 76f)
            val alarmW = (timeSp * alarmShare).coerceAtLeast(alarmLeast).dp
            val alarmIcon = (timeSp * (if (alarm != null) 0.62f else 0.8f)).coerceAtLeast(22f).dp
            val alarmSp = (timeSp * 0.26f).coerceAtLeast(11f)
            // The Simple home screen's clock as big as the width allows, its date big enough to read at arm's length.
            val dateSp =
                ((if (beside) room - 10f else room) / (if (big) 9f else 10f)).coerceIn(
                    if (beside) 10f else 12f,
                    if (beside) 22f else if (big) 34f else 24f,
                )
            // The alarm (and battery) are laid out first and the time takes what is left; if the time still doesn't
            // fit, it steps down in size until it does.
            var timeFit by remember(room, Clocks.full) { mutableFloatStateOf(1f) }
            var dateFit by remember(room) { mutableFloatStateOf(1f) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        buildAnnotatedString {
                            append(Clocks.figures(now))
                            if (!Clocks.full) {
                                pushStyle(SpanStyle(fontSize = (timeSp * timeFit * 0.36f).sp))
                                append(" " + Clocks.half(now))
                                pop()
                            }
                        },
                        color = K.Ink,
                        fontSize = (timeSp * timeFit).sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        lineHeight = (timeSp * timeFit * 1.08f).sp,
                        modifier = Modifier.weight(1f, fill = false),
                        onTextLayout = { if (it.didOverflowWidth && timeFit > 0.6f) timeFit -= 0.05f },
                    )
                    if (battery) {
                        Spacer(Modifier.width(6.dp))
                        BatteryRing(minute)
                    }
                    // The alarm clock.
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.width(alarmW), horizontalAlignment = Alignment.CenterHorizontally) {
                        KueSettings.Icon(ALARM, alarmIcon, if (alarm != null) K.Accent else K.Ink, 1.8f)
                        if (alarm != null)
                            for (part in alarm.split(' ')) {
                                Text(
                                    part,
                                    color = K.Accent,
                                    fontSize = alarmSp.sp,
                                    fontFamily = K.Poppins,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    lineHeight = (alarmSp * 1.1f).sp,
                                )
                            }
                    }
                }
                Text(
                    SimpleDateFormat("EEE d MMMM", Locale.UK).format(now),
                    color = K.KueBlue,
                    fontSize = (dateSp * dateFit).sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                    onTextLayout = { if (it.didOverflowWidth && dateFit > 0.6f) dateFit -= 0.05f },
                )
            }
        }
    }

    /** A panel drawn at its chosen size: everything in it, words and pictures, larger or smaller together. */
    @Composable
    private fun Sized(size: Float, content: @Composable () -> Unit) {
        if (size == 1f) {
            content()
            return
        }
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * size, d.fontScale)) {
            content()
        }
    }

    // Sizing a panel by hand

    /**
     * The panel being sized by hand on the card, or null. Held, a panel gets a yellow outline: its right edge, bottom
     * edge and corner drag its width (in quarters of the line) and height; a pinch sizes everything in it; dragged up
     * or down it moves past the others; its cross takes it off, its cog opens its settings, its tick (or Back, or a tap
     * elsewhere on the card) finishes.
     */
    var editing by mutableStateOf<String?>(null)

    /** While a handle or pinch is moving: the width, height and size shown, kept when the finger lifts. */
    private var liveShares by mutableStateOf<Map<String, Int>?>(null)
    private var liveHeight by mutableStateOf<Int?>(null)
    /** The panels on its line, which are as tall as it is. */
    private var liveLine by mutableStateOf<List<String>>(emptyList())
    private var liveSize by mutableStateOf<Float?>(null)
    /** Its outside edge is being pulled, and the whole page's sides with it. */
    private var liveSides by mutableStateOf(false)

    /** How far the panel being sized has been dragged up or down, in pixels. */
    private var liveMove by mutableFloatStateOf(0f)
    /** And along its line. */
    private var liveSlide by mutableFloatStateOf(0f)

    /** The panel being sized, its size on screen in pixels, and where it is on the screen. */
    private var editPx = IntSize.Zero
    var editBounds: Rect? = null
        private set

    /** How panel [k] is drawn now: as saved, or as a handle or pinch has it while it moves. */
    private fun lookNow(l: Layout, k: String): PanelLook {
        var p = l.look(k)
        liveShares?.get(k)?.let { p = p.copy(part = it) }
        if (k in liveLine) liveHeight?.let { p = p.copy(height = it) }
        if (k == editing) liveSize?.let { p = p.copy(size = it) }
        return p
    }

    /** Take out was tapped: this panel, or every one. */
    private var takingOut by mutableStateOf(false)

    /** The home screen as it was before panels were taken out, while Undo shows. */
    private var undoSplit by mutableStateOf<Layout?>(null)
    private var undoWord = "Taken out"
    private var undoTop = false
    /** What had its frame as Undo came up, if anything did. */
    private var undoHeld: Int? = null
    private var undoBack: () -> Unit = {}
    private var undoDone: () -> Unit = {}

    /**
     * Shows [word] with Undo for a while: [was] is the home screen to put back (and [back] what else), [done] runs when
     * it no longer can be. [clearOfDock]: at the top of the screen, for a change to the dock itself.
     */
    fun offerUndo(
        word: String,
        was: Layout,
        back: () -> Unit = {},
        done: () -> Unit = {},
        clearOfDock: Boolean = false,
    ) {
        undoDone()
        undoWord = word
        undoTop = clearOfDock
        undoHeld = Nav.resizing
        undoBack = back
        undoDone = done
        undoSplit = was
    }

    private fun kept() {
        undoSplit = null
        undoDone()
        undoDone = {}
    }

    /** Panel [k] out of the dashboard, which keeps the rest. It can be undone for a while; Settings has it too. */
    fun removePanel(k: String) {
        val was = Store.layout
        editing = null
        takingOut = false
        Nav.sheet = null
        Store.update { it.withPanel(k, false) }
        Report.note("dashboard: $k removed")
        offerUndo(Panels.name(k) + " removed", was)
    }

    /** Panel [k] on its own, beside what is left of the dashboard. */
    internal fun takeOut(k: String) {
        val was = Store.layout
        editing = null
        takingOut = false
        Store.update { it.freePanel(k, Store.grid) }
        if (Store.layout == was) return
        offerUndo("Taken out", was)
        Store.layout.panelWidgets.keys.minOrNull()?.let { id ->
            Nav.goToPage = Store.layout.widgets.firstOrNull { it.widgetId == id }?.page?.takeIf { it >= 0 }
        }
    }

    /** Every panel on its own, where it was; the apps stay in their rows at the foot. */
    fun splitAll() {
        val was = Store.layout
        editing = null
        takingOut = false
        Store.grid?.let { g -> Store.update { it.splitDashboard(g) } }
        if (Store.layout == was) {
            Ui.say("There isn't a row for each here. Try smaller icons: hold an empty space, Rows and sizes.")
            return
        }
        Report.note("dashboard split up: " + was.panels.joinToString(", "))
        offerUndo("Taken out", was)
    }

    /** How far outside the panel being sized a touch is still its own, and how far inside its edges are pulled. */
    private const val AROUND_DP = 24
    private const val EDGE_DP = 36

    /**
     * A touch at [down] while a panel is being sized. The whole of an edge can be pulled, from inside it or a finger's
     * width outside: the one between two panels moves freely and the other gives up what this takes; the foot makes
     * their line taller or shorter, both of them, and the other boxes make way; an outside edge makes every box on the
     * page wider or narrower together. Elsewhere one finger moves it, along its line or up and down, and two pinch it.
     * False when the touch is somewhere else.
     */
    suspend fun AwaitPointerEventScope.sizeByHand(down: PointerInputChange): Boolean {
        val k = editing ?: return false
        val b = editBounds ?: return false
        val p = down.position
        if (!b.inflate(AROUND_DP.dp.toPx()).contains(p)) return false
        down.consume()
        val was = Store.layout
        val line = was.lineOf(k)
        val at = line.indexOf(k)
        val ex = minOf(EDGE_DP.dp.toPx(), b.width / 3f)
        val ey = minOf(EDGE_DP.dp.toPx(), b.height / 3f)
        val onRight = p.x > b.right - ex
        val onLeft = p.x < b.left + ex
        val foot = p.y > b.bottom - ey
        // The divider this edge is on: after panel [split]. An outside edge has none: it is the page's.
        val split = if (onRight && at < line.lastIndex) at else if (onLeft && at > 0) at - 1 else -1
        val outside = (onRight || onLeft) && split < 0 && was.widgets.any { it.widgetId == ID && it.page >= 0 }
        val sides = Phone.sideDp
        val shares = was.sharesOf(line)
        val free = line.sumOf { (boxes[it]?.width ?: 0f).toDouble() }.toFloat().coerceAtLeast(1f)
        // What is in it can be drawn a little bigger or smaller; its height is its own.
        val drawn = if (editPx.height > 0) (b.height / editPx.height).coerceIn(0.3f, 2f) else 1f
        val tall = b.height / density
        val most =
            if (k == Panels.TOOLS) BAR_MOST.toFloat() else Shares.most[line.first()]?.let { it / density } ?: 1200f
        val base = was.look(k).size
        var zoom = 1f
        var dx = 0f
        var dy = 0f
        var pinched = false
        var moved = false
        try {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                if (ev.changes.count { it.pressed } >= 2 && liveShares == null && liveHeight == null) {
                    pinched = true
                    liveMove = 0f
                    liveSlide = 0f
                    zoom *= ev.calculateZoom()
                    liveSize = Panels.sized(base * zoom)
                } else if (!pinched) {
                    val d = ev.calculatePan()
                    dx += d.x
                    dy += d.y
                    if (!moved && maxOf(abs(dx), abs(dy)) > 4.dp.toPx()) moved = true
                    if (moved && (split >= 0 || foot || outside)) {
                        if (split >= 0)
                            liveShares = line.zip(moveDivider(shares, split, Math.round(dx / free * 1000))).toMap()
                        if (outside && (liveSides || abs(dx) > 6.dp.toPx())) {
                            liveSides = true
                            Phone.pullSides(sides - (if (onRight) dx else -dx) / density)
                        }
                        if (foot) {
                            val low = if (k == Panels.TOOLS) BAR_LEAST.toFloat() else Panels.MIN_HEIGHT.toFloat()
                            liveLine = line
                            liveHeight = Math.round((tall + dy / density).coerceIn(low, maxOf(most, tall, low)))
                        }
                    } else if (moved && !onLeft && !onRight) {
                        val along = line.size > 1 && abs(dx) > abs(dy)
                        liveSlide = if (along) dx / drawn else 0f
                        liveMove = if (along) 0f else dy / drawn
                    }
                }
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
            val sizeNow = liveSize
            val sharesNow = liveShares
            val tallNow = liveHeight
            // Each step past about half its height moves it one place; along its line, past the middle of the next one.
            val step = maxOf(64.dp.toPx(), b.height * 0.55f)
            val along = liveSlide != 0f
            val swap = if (along && abs(dx) > b.width * 0.4f) (if (dx > 0) 1 else -1) else 0
            val moves = if (liveMove != 0f) Math.round(dy / step) else 0
            Store.update { l ->
                var m = l
                if (sizeNow != null) m = m.withLook(k) { it.copy(size = sizeNow) }
                sharesNow?.forEach { (o, n) -> m = m.withLook(o) { it.copy(part = n) } }
                if (tallNow != null) {
                    // Any other set by hand keeps what it was left with.
                    for (other in Panels.boxes(l.panels) { l.look(it) }.flatMap { it.lines }.map { it.keys }) if (
                        other != line && other.any { l.look(it).height > 0 }
                    ) {
                        val has = Shares.drawn[other.first()]?.let { Math.round(it / density) } ?: continue
                        for (o in other) m = m.withLook(o) { it.copy(height = has.coerceAtLeast(Panels.MIN_HEIGHT)) }
                    }
                    for (o in line) m = m.withLook(o) { it.copy(height = tallNow) }
                }
                if (swap != 0) m = m.swapOnLine(k, swap)
                repeat(abs(moves)) { m = m.movePanel(k, if (moves > 0) 1 else -1) }
                m
            }
        } finally {
            if (liveSides) Phone.keepSides()
            liveSides = false
            liveSize = null
            liveShares = null
            liveHeight = null
            liveLine = emptyList()
            liveMove = 0f
            liveSlide = 0f
        }
        return true
    }

    /**
     * The outline round the panel being sized, on its box's own edge where it is at one, a bar on each edge that can be
     * pulled, and what it is set to while it moves. No buttons on the panel: Settings, Take out and Remove are words in
     * [EditBar] at the foot of the screen.
     */
    @Composable
    private fun BoxScope.EditMarks(k: String) {
        val lines =
            Store.layout
                .let { l -> Panels.boxes(l.panels) { l.look(it) } }
                .firstOrNull { k in it.keys }
                ?.lines
                ?.map { it.keys } ?: listOf(listOf(k))
        val row = lines.indexOfFirst { k in it }
        val line = lines[row]
        val at = line.indexOf(k)
        // The bar of Search, Camera and Settings is its own box.
        val bare = k == Panels.TOOLS
        val paged = Store.layout.widgets.any { it.widgetId == ID && it.page >= 0 }
        val yellow = K.Accent
        Canvas(Modifier.matchParentSize()) {
            // In the measure of the screen, whatever size what is in it is drawn.
            val u = 1.dp.toPx() / (Shares.scale[line.first()] ?: 1f)
            val stroke = 2 * u
            val near = 4 * u
            val sideways = (if (bare) -1 else 11) * u
            val upright = (if (bare) -1 else 7) * u
            val l = -(if (at == 0) sideways else near)
            val r = size.width + if (at == line.lastIndex) sideways else near
            val t = -(if (row == 0) upright else near)
            val f = size.height + if (row == lines.lastIndex) upright else near
            val across = 7 * u
            fun bar(x: Float, y: Float, w: Float, h: Float) =
                drawRoundRect(
                    yellow,
                    Offset(x, y),
                    Size(w, h),
                    CornerRadius(4 * u),
                )
            drawRoundRect(
                yellow,
                Offset(l, t),
                Size(r - l, f - t),
                CornerRadius((if (at == 0 && at == line.lastIndex) 17 else 13) * u),
                style = Stroke(stroke),
            )
            val long = 52 * u
            val up = minOf(long, size.height * 0.6f)
            val mid = (t + f - up) / 2
            // On the box's own edge the bar is just inside it, as the box is cut to its shape.
            if (at < line.lastIndex) bar(r - across / 2, mid, across, up)
            else if (paged) bar(r - across + stroke / 2, mid, across, up)
            if (at > 0) bar(l - across / 2, mid, across, up) else if (paged) bar(l - stroke / 2, mid, across, up)
            bar(
                (l + r - long) / 2,
                if (row < lines.lastIndex) f - across / 2 else f - across + stroke / 2,
                long,
                across,
            )
        }
        val says =
            listOfNotNull(
                liveShares?.get(k)?.let { (it / 10).toString() + "%" },
                if (liveSides)
                    (if (Phone.sideDp < 1.5f) "Full width" else Math.round(Phone.sideDp).toString() + " at the sides")
                else null,
                liveHeight?.let { "$it high" },
                liveSize?.let { Math.round(it * 100).toString() + "%" },
            )
        if (says.isNotEmpty())
            Text(
                says.joinToString(" · "),
                color = K.Dark,
                fontSize = 12.sp,
                fontFamily = K.Poppins,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier =
                    Modifier.align(Alignment.Center)
                        .clip(RoundedCornerShape(8.dp))
                        .background(K.Accent)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
    }

    /**
     * While a dashboard panel is being sized: four signs over their words in one bar at the foot of the screen, all of
     * them about that panel. Drag the yellow bars for width and height, drag the panel to move it, pinch it for the
     * size of what's in it.
     */
    @Composable
    fun EditBar() {
        if (Nav.sheet != null || Nav.settings || Nav.drawer) return
        val before = undoSplit
        // Something else held: it has the bar now.
        val busy = editing != null || Nav.resizing != null && Nav.resizing != undoHeld
        if (before != null && busy) LaunchedEffect(before) { kept() }
        else if (before != null) {
            LaunchedEffect(before, undoWord) {
                delay(8_000)
                kept()
            }
            Sizing.FootBar(top = undoTop) {
                with(Sizing) {
                    Words(undoWord, 13, K.Soft, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    Foot(PhoneIcons.UNDO, "Undo") {
                        undoSplit = null
                        undoDone = {}
                        Nav.resizing = null
                        Store.update { before }
                        undoBack()
                    }
                }
            }
            return
        }
        val k = editing
        if (k == null) {
            takingOut = false
            return
        }
        if (takingOut) {
            Sizing.FootBar {
                with(Sizing) {
                    Foot(KueSettings.Icons.BOX, "Just this") { takeOut(k) }
                    Foot(PhoneIcons.APART, "Every panel") { splitAll() }
                    Foot(KueSettings.Icons.BACK, "Back", main = true) { takingOut = false }
                }
            }
            return
        }
        // Changed and let go of: it stays, and the handles go by themselves.
        val start = remember(k) { Store.layout to Phone.sideDp }
        val held =
            liveShares != null ||
                liveHeight != null ||
                liveSize != null ||
                liveSides ||
                liveMove != 0f ||
                liveSlide != 0f
        LaunchedEffect(k, Store.layout, held) {
            if (!held && (Store.layout != start.first || Phone.sideDp != start.second)) {
                delay(Sizing.restMs)
                editing = null
            }
        }
        Sizing.FootBar {
            with(Sizing) {
                Foot(KueSettings.Icons.GEAR, "Settings") {
                    editing = null
                    Nav.sheet = Sheet.CardPanels(k)
                }
                // Taken out of the dashboard, so it can be any size anywhere: this one, or all of them.
                Foot(KueSettings.Icons.OPEN, "Take out") {
                    if (Store.layout.panels.size > 1) takingOut = true else takeOut(k)
                }
                Foot(KueSettings.Icons.BIN, "Remove") { removePanel(k) }
                Foot(KueSettings.Icons.MORE, "More") {
                    editing = null
                    Nav.sheet = Sheet.PanelMenu(k)
                }
            }
        }
    }

    /**
     * One panel in its line: marked for a hold, drawn at its size, and, while it is being sized, outlined with its
     * handles and following the finger up or down.
     */
    @Composable
    private fun Cell(
        k: String,
        modifier: Modifier,
        size: Float = lookNow(Store.layout, k).size,
        content: @Composable () -> Unit,
    ) {
        val here = editing == k
        Box(
            modifier
                .panelPress(k)
                .then(
                    if (here)
                        Modifier.zIndex(1f)
                            .graphicsLayer {
                                translationY = liveMove
                                translationX = liveSlide
                            }
                            .onSizeChanged { editPx = it }
                            .onGloballyPositioned { editBounds = it.boundsInRoot() }
                    else Modifier
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Sized(size) { content() }
            }
            if (here) EditMarks(k)
        }
    }

    /**
     * The card's panels as chosen ([Panels.boxes]): each box rounded with a Kue-blue edge, a level line between the
     * lines in it and an upright line between panels side by side, which share their line by their widths. All as wide
     * as the card ([wide] dp), and in the height there is ([Shares]): the first box with a growing panel takes what is
     * spare. Search, Camera and Settings is a bar, not a box.
     */
    @Composable
    private fun PanelBoxes(
        fill: Boolean,
        wide: Float,
        now: Date,
        minute: Int,
        steps: Int?,
        health: Map<String, String?>,
        healthOk: Boolean,
        coming: List<Feed.Found>,
        context: Context,
    ) {
        val layout = Store.layout
        // Finished whenever KuePhone is come back to, or with Back.
        LaunchedEffect(Nav.resumes) { editing = null }
        BackHandler(enabled = editing != null) { editing = null }
        // The width inside a box: less its own sides.
        val inner = wide - 24f
        // What fills a taller line by being drawn bigger; larger words leave it less room to.
        val bigger = (1.25f / LocalDensity.current.fontScale.coerceAtLeast(1f)).coerceAtLeast(1f)
        // Laid out as saved, so a line doesn't change under a moving handle; widths, heights and sizes show as they
        // move.
        val all = Panels.boxes(layout.panels) { layout.look(it) }
        val grower = all.indexOfFirst { it.grow }
        val pulled = if (liveHeight != null) liveLine.firstOrNull() else null
        for ((n, box) in all.withIndex()) {
            if (box.keys == listOf(Panels.TOOLS)) {
                val h =
                    lookNow(layout, Panels.TOOLS).height.let {
                        if (it > 0) it.coerceIn(BAR_LEAST, BAR_MOST) else BAR_DP
                    }
                if (fill && Home.searchInCard)
                    Cell(Panels.TOOLS, Modifier.fillMaxWidth()) { Tools(context, Modifier.height(h.dp)) }
                continue
            }
            val asks =
                box.lines.map { l ->
                    val only = l.keys.singleOrNull()
                    Shares.Line(
                        l.keys.first(),
                        l.keys.maxOf { lookNow(layout, it).height },
                        l.keys.any { it == Panels.TIME || it == Panels.HEALTH },
                        if (only == Panels.WEATHER || only == Panels.DIARY && !Phone.diaryList) bigger else 1f,
                        l.keys.none { it == Panels.DIAL || it == Panels.APPS },
                    )
                }
            Panel(
                Modifier.layoutId(
                    Shares.Box(
                        box.keys.first(),
                        asks.size,
                        asks.any { it.hand > 0 },
                        n == grower,
                        pulled != null && pulled in box.keys,
                    )
                )
            ) {
                androidx.compose.ui.layout.Layout(
                    measurePolicy = Shares.Lines(asks, asks.indexOfFirst { it.key == pulled }),
                    modifier = Modifier.fillMaxWidth(),
                    content = {
                        box.lines.forEachIndexed { i, line ->
                            if (i > 0)
                                Column {
                                    Spacer(Modifier.height(8.dp))
                                    Across()
                                    Spacer(Modifier.height(8.dp))
                                }
                            val looks = line.keys.map { lookNow(layout, it) }
                            val one = line.keys.singleOrNull()
                            if (one != null) {
                                val s = looks[0].size
                                Cell(one, Modifier.fillMaxWidth()) {
                                    Body(
                                        one,
                                        inner / s,
                                        false,
                                        now,
                                        minute,
                                        steps,
                                        health,
                                        healthOk,
                                        coming,
                                        context,
                                        tall = one != Panels.DIAL && one != Panels.APPS,
                                    )
                                }
                            } else
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val total = looks.sumOf { it.asks }.toFloat()
                                    val free = inner - 13f * (line.keys.size - 1)
                                    line.keys.forEachIndexed { j, k ->
                                        if (j > 0) Upright(Modifier.padding(horizontal = 6.dp))
                                        val own = free * looks[j].asks / total
                                        // Health's tiles grow and shrink with the width they are given, as the time
                                        // does.
                                        val s =
                                            if (k == Panels.HEALTH)
                                                minOf(looks[j].size * (own / 150f).coerceIn(0.7f, 1.35f), own / 118f)
                                                    .coerceAtLeast(0.6f)
                                            else looks[j].size
                                        val room = own / s
                                        Cell(k, Modifier.weight(looks[j].asks.toFloat()).fillMaxHeight(), s) {
                                            Body(
                                                k,
                                                room,
                                                true,
                                                now,
                                                minute,
                                                steps,
                                                health,
                                                healthOk,
                                                coming,
                                                context,
                                                tall = true,
                                            )
                                        }
                                    }
                                }
                        }
                    },
                )
            }
        }
    }

    /** What panel [key] shows. [room]: the width it has, in its own sized dp; [beside]: it shares its line. */
    @Composable
    private fun Body(
        key: String,
        room: Float,
        beside: Boolean,
        now: Date,
        minute: Int,
        steps: Int?,
        health: Map<String, String?>,
        healthOk: Boolean,
        coming: List<Feed.Found>,
        context: Context,
        dialId: Int = 0,
        tall: Boolean = false,
    ) {
        when (key) {
            Panels.WEATHER -> WeatherAcross(tall)
            Panels.TIME ->
                Clock(
                    Modifier.fillMaxWidth(),
                    now,
                    minute,
                    room,
                    beside,
                    context,
                    big = (SimpleLayout.on || dialId != 0) && !beside,
                )
            Panels.HEALTH ->
                if (Health.chosen.isEmpty()) StepsCorner(steps, context)
                else HealthSquare(steps, health, healthOk, now, context, tall)
            Panels.DIARY ->
                if (Phone.diaryList) DiaryLines(coming, context, tall) else Week.Strip(coming, context, room, 72f)
            Panels.DIAL -> QuickDial(context, dialId)
            Panels.APPS -> AppsBox.Panel(dialId)
            // Each of the bar's three on its own.
            Panels.SEARCH ->
                Single(KueSettings.Icons.SEARCH, "Search") {
                    Drawer.searchFirst = true
                    Drawer.webFirst = true
                    Nav.drawer = true
                }
            Panels.CAMERA -> Single(CAMERA, "Camera") { openCamera(context) }
            Panels.SETTINGS -> Single(KueSettings.Icons.GEAR, "Settings") { Nav.sheet = Sheet.SettingsPick }
            Panels.PLAYING -> NowPlaying(context)
            Panels.BATTERY ->
                Box(Modifier.fillMaxWidth().height(56.dp).cardTap("Battery") { openBattery(context) }) {
                    Styles.BatteryFace(PanelStyle())
                }
            else -> if (AppPanels.isApp(key)) AppPanel(key, context)
        }
    }

    /**
     * Now playing: what plays in KueSounds or any other player, its picture, and back, play or pause, and on, from
     * Android's media sessions. A tap on the words opens the player. With nothing playing, a tap opens KueSounds.
     */
    @Composable
    private fun NowPlaying(context: Context) {
        LaunchedEffect(Unit) { Media.start(context) }
        if (Media.controller == null || Media.title.isEmpty()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).cardTap("Open KueSounds") {
                    context.packageManager.getLaunchIntentForPackage("art.kquinn.kuesounds")?.let {
                        runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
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
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null)
                    Image(
                        art.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                else KueSettings.Icon(KueSettings.Icons.MUSIC, 22.dp, K.Soft, 2f)
            }
            Column(
                Modifier.weight(1f).padding(horizontal = 10.dp).cardTap("Open the player") { Media.openApp(context) }
            ) {
                Text(
                    Media.title,
                    color = K.Ink,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (Media.artist.isNotEmpty())
                    Text(
                        Media.artist,
                        color = K.Soft,
                        fontSize = 13.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
            }
            if (Media.canBack)
                IconButton(KueSettings.Icons.BACK, if (Media.skips) "Back a track" else "Back 10 seconds") {
                    Media.previous()
                }
            IconButton(
                if (Media.playing) PhoneIcons.PAUSE else KueSettings.Icons.PLAY,
                if (Media.playing) "Pause" else "Play",
            ) {
                Media.playPause()
            }
            if (Media.canOn)
                IconButton(KueSettings.Icons.CHEVRON, if (Media.skips) "Next track" else "On 10 seconds") {
                    Media.next()
                }
        }
    }

    /**
     * A panel from another Kue app ([AppPanels]): its logo and name, then what it sends: a heading, big numbers, lines
     * with a detail at the end, and buttons side by side. A row with an action opens the app there or has it done.
     */
    @Composable
    private fun AppPanel(key: String, context: Context) {
        val scope = rememberCoroutineScope()
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(key) {
            while (true) {
                delay(60_000L)
                tick++
            }
        }
        val rows by
            produceState<List<AppPanels.Row>?>(null, key, Nav.resumes, AppPanels.changes, tick) {
                value = withContext(Dispatchers.IO) { AppPanels.read(context, key) }
            }
        val app = KueSettings.apps.firstOrNull { it.pkg == AppPanels.pkgOf(key) }
        fun tap(action: String) {
            if (action.isEmpty() || action.startsWith("open:")) {
                AppPanels.act(context, key, action)
                return
            }
            scope.launch {
                val said = withContext(Dispatchers.IO) { AppPanels.act(context, key, action) }
                said?.let { Ui.say(it) }
                AppPanels.changes++
            }
        }
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().cardTap("Open " + (app?.name ?: "the app")) { tap("") },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (app != null)
                    Image(
                        painterResource(app.logo),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                Spacer(Modifier.width(8.dp))
                Text(
                    AppPanels.name(key).substringAfter(": "),
                    color = K.Ink,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            val list = rows
            when {
                list == null ->
                    Words(
                        if (app != null && context.packageManager.getLaunchIntentForPackage(app.pkg) != null)
                            "Update " + app.name + " for this panel"
                        else "Not on this phone",
                        13,
                        K.Soft,
                    )
                list.isEmpty() -> Words("Nothing to show yet", 13, K.Soft)
                else -> {
                    var i = 0
                    while (i < list.size) {
                        val r = list[i]
                        if (r.kind == "button") {
                            // Buttons next to each other share a line.
                            val run = list.drop(i).takeWhile { it.kind == "button" }
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .height(40.dp)
                                    .pill()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                run.forEachIndexed { j, b ->
                                    if (j > 0) Upright(Modifier.padding(vertical = 6.dp))
                                    Box(
                                        Modifier.weight(1f).fillMaxHeight().cardTap(b.text) { tap(b.action) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            b.text,
                                            color = K.Accent,
                                            fontSize = 15.sp,
                                            fontFamily = K.Poppins,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            i += run.size
                            continue
                        }
                        val tapMod = if (r.action.isNotEmpty()) Modifier.cardTap(r.text) { tap(r.action) } else Modifier
                        when (r.kind) {
                            "title" ->
                                Text(
                                    r.text,
                                    color = K.Ink,
                                    fontSize = 17.sp,
                                    fontFamily = K.Poppins,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = tapMod,
                                )
                            "number" ->
                                Row(tapMod, verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        r.text,
                                        color = K.Ink,
                                        fontSize = 24.sp,
                                        fontFamily = K.Poppins,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    if (r.detail.isNotEmpty()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            r.detail,
                                            color = K.Soft,
                                            fontSize = 13.sp,
                                            fontFamily = K.Poppins,
                                            maxLines = 1,
                                            modifier = Modifier.padding(bottom = 4.dp),
                                        )
                                    }
                                }
                            else ->
                                Row(
                                    Modifier.fillMaxWidth().then(tapMod).padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        r.text,
                                        color = K.Ink,
                                        fontSize = 15.sp,
                                        fontFamily = K.Poppins,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (r.detail.isNotEmpty()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            r.detail,
                                            color = K.KueBlue,
                                            fontSize = 13.sp,
                                            fontFamily = K.Poppins,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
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

    /**
     * Search and the camera on their own line, named and in Kue yellow, so they are seen, in one bar with a line
     * between each.
     */
    @Composable
    private fun Tools(context: Context, tall: Modifier = Modifier.height(BAR_DP.dp)) {
        if (Phone.searchBar) {
            SearchBar(context, tall)
            return
        }
        // The same corners as the boxes over and under it.
        Row(
            Modifier.fillMaxWidth().then(tall).pill(RoundedCornerShape(16.dp)).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LineAction(KueSettings.Icons.SEARCH, "Search", Modifier.weight(1f)) {
                Drawer.searchFirst = true
                Drawer.webFirst = true
                Nav.drawer = true
            }
            Upright(Modifier.padding(vertical = 6.dp))
            LineAction(CAMERA, "Camera", Modifier.weight(1.05f)) { openCamera(context) }
            // The phone's own settings from the home page.
            Upright(Modifier.padding(vertical = 6.dp))
            LineAction(KueSettings.Icons.GEAR, "Settings", Modifier.weight(1.1f)) { Nav.sheet = Sheet.SettingsPick }
        }
    }

    /** How much of the search bar's right-hand end the camera and Settings each take, in dp. */
    const val BAR_END = 48

    /** How tall the bar starts, in dp, and the least and most it can be pulled to. */
    const val BAR_DP = 44
    const val BAR_LEAST = 38
    const val BAR_MOST = 64

    /**
     * The bar with most of it for Search, the chosen search engine's own page a tap away, and the camera and Settings
     * as signs.
     */
    @Composable
    private fun SearchBar(context: Context, tall: Modifier) {
        Row(
            Modifier.fillMaxWidth().then(tall).pill(RoundedCornerShape(16.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .cardTap("Search") {
                        Drawer.searchFirst = true
                        Drawer.webFirst = true
                        Nav.drawer = true
                    }
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, 22.dp, K.Accent, 2.2f)
                Spacer(Modifier.width(10.dp))
                Text("Search", color = K.Soft, fontSize = 15.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false)
            }
            val engine = Search.ENGINES[Phone.searchEngine].first
            Box(
                Modifier.width(BAR_END.dp).fillMaxHeight().cardTap("Open $engine") { Search.openEngine(context) },
                contentAlignment = Alignment.Center,
            ) {
                Words(engine.take(1), 20, K.Accent, bold = true)
            }
            Upright(Modifier.padding(vertical = 6.dp))
            Box(
                Modifier.width(BAR_END.dp).fillMaxHeight().cardTap("Camera") { openCamera(context) },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(CAMERA, 24.dp, K.Accent, 2.2f)
            }
            Box(
                Modifier.width(BAR_END.dp).fillMaxHeight().cardTap("Settings") { Nav.sheet = Sheet.SettingsPick },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.GEAR, 23.dp, K.Accent, 2.2f)
            }
        }
    }

    /** A widget's name in lists: the Kue card, a Kue panel on its own, or the app's widget's own name. */
    fun widgetName(id: Int, context: Context): String =
        when {
            id == ID -> "Dashboard"
            isPanelWidget(id) -> "Kue panel: " + (Store.layout.panelWidgets[id]?.let { Panels.name(it) } ?: "gone")
            else -> Widgets.info(id)?.loadLabel(context.packageManager) ?: "A widget whose app has gone"
        }

    /** Widget or panel [id] by its name alone, as its menu has it. */
    fun titleOf(id: Int, context: Context): String =
        if (id == ID) "Dashboard"
        else
            Store.layout.panelWidgets[id]?.let { Panels.name(it) }
                ?: Widgets.info(id)?.loadLabel(context.packageManager)
                ?: "Widget"

    /**
     * A Kue panel on a page on its own, drawn as on the card, filling the place it is given and keeping its own
     * information up to date. [hold] holds and drags it; [onContentHeight] says how tall what it shows is.
     */
    @Composable
    fun Standalone(key: String, widthDp: Int, hold: Modifier, onContentHeight: (Int) -> Unit, id: Int = 0) {
        val context = LocalContext.current
        val density = LocalDensity.current
        var minute by remember { mutableIntStateOf(0) }
        LaunchedEffect(key) {
            if (key == Panels.WEATHER) {
                restore(context)
                withContext(Dispatchers.IO) { refresh(context) }
            }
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
        val events by
            produceState(emptyList<Feed.Found>(), key, Nav.resumes, minute / 15, Feed.calendarChanges) {
                if (key == Panels.DIARY)
                    value = withContext(Dispatchers.IO) { Feed.nextEvents(context, 60, days = 7) }.filter { !it.over }
            }
        // The bar fills the place it has, so what is pulled is the bar itself, with no room of its own round it.
        if (key == Panels.TOOLS) {
            LaunchedEffect(Unit) { onContentHeight(BAR_DP) }
            Box(hold.fillMaxSize(), contentAlignment = Alignment.Center) {
                Tools(context, Modifier.heightIn(max = BAR_MOST.dp).fillMaxHeight())
            }
            return
        }
        val style = Store.layout.styleFor(id)
        // The small buttons: drawn to fill whatever size they are given.
        if (People.idOf(key) != null) {
            val who = People.who(key)
            val scope = rememberCoroutineScope()
            LaunchedEffect(Unit) { onContentHeight(Panels.startHeight(key) - 24) }
            Box(hold.fillMaxSize()) {
                Box(
                    with(Styles) { Modifier.fillMaxSize().dressed(style.copy(shape = 0), button = true) }
                        .cardTap("Call " + Panels.name(key)) { People.tapped(context, who, scope) }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    People.Face(who, style)
                }
            }
            return
        }
        if (key in Panels.BUTTONS) {
            // Listening as the phone is opened shows on the Voice button itself; a tap then stops it.
            val hears = key == Voice.KEY && Voice.waitingFor
            val docked = Store.layout.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE }
            val go: () -> Unit =
                if (hears) {
                    { Voice.stop() }
                } else
                    when (key) {
                        Panels.SEARCH -> {
                            {
                                Drawer.searchFirst = true
                                Drawer.webFirst = true
                                Nav.drawer = true
                            }
                        }
                        Panels.CAMERA -> {
                            { openCamera(context) }
                        }
                        Panels.SETTINGS -> {
                            { Nav.sheet = Sheet.SettingsPick }
                        }
                        Panels.BATTERY -> {
                            { openBattery(context) }
                        }
                        else -> {
                            { Functions.go(context, key) }
                        }
                    }
            LaunchedEffect(Unit) { onContentHeight(Panels.startHeight(key) - 24) }
            // The torch is filled in while it is lit.
            val worn = if (Functions.lit(key)) style.copy(look = 2) else style
            val waiting = Functions.waiting(key)
            Box(hold.fillMaxSize()) {
                Box(
                    with(Styles) {
                            Modifier.fillMaxSize()
                                .dressed(worn, button = true)
                                .then(if (hears) Modifier.blinking(worn) else Modifier)
                        }
                        .cardTap(
                            if (hears) "Stop listening"
                            else Panels.name(key) + if (waiting > 0) ", $waiting new" else "",
                            go,
                        )
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (key == Panels.BATTERY) Styles.BatteryFace(style)
                    else
                        Styles.ButtonFace(
                            when (key) {
                                Panels.SEARCH -> KueSettings.Icons.SEARCH
                                Panels.CAMERA -> CAMERA
                                Panels.SETTINGS -> KueSettings.Icons.GEAR
                                else -> Functions.icon(key) ?: KueSettings.Icons.GEAR
                            },
                            if (hears) "Listening" else Panels.name(key),
                            worn,
                            if (docked) Store.layout.dockWords() else 0,
                        )
                }
                // Missed calls, messages: a circle in its corner, bigger on a bigger button.
                if (waiting > 0) {
                    val tall = Store.layout.widgets.firstOrNull { it.widgetId == id }?.heightDp ?: 72
                    Home.Badge(
                        waiting,
                        Modifier.align(Alignment.TopEnd).padding(4.dp).graphicsLayer {
                            val by = (tall / 76f).coerceIn(1f, 1.5f)
                            scaleX = by
                            scaleY = by
                            transformOrigin = TransformOrigin(1f, 0f)
                        },
                    )
                }
            }
            return
        }
        // Quick dial keeps the size it is given and fits its people to it; its own height is worked out, for fitting it
        // when it is put on and for Reset. An apps and folders box shares out the room it is given between its rows.
        if (key == Panels.APPS) {
            val natural = AppsBox.naturalFor(id)
            LaunchedEffect(natural) { onContentHeight(natural) }
            Panel(hold.fillMaxSize(), style) { AppsBox.Panel(id) }
            return
        }
        if (key == Panels.DIAL) {
            val natural = Dial.naturalFor(id) - 16
            LaunchedEffect(natural) { onContentHeight(natural) }
            Panel(hold.fillMaxSize(), style) { Dial.Panel(context, id, fit = true) }
            return
        }
        if (key == Panels.DIARY && !Phone.diaryList) {
            LaunchedEffect(Unit) { onContentHeight(84) }
            Panel(hold.fillMaxSize(), style) {
                BoxWithConstraints(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Week.Strip(events, context, maxWidth.value, maxHeight.value)
                }
            }
            return
        }
        Panel(hold.fillMaxSize(), style) {
            // Made smaller to fit when the panel is shorter than what it shows, never cut off, and always to its whole
            // width.
            androidx.compose.ui.layout.Layout(
                measurePolicy = Shares.Whole,
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(
                        Modifier.onSizeChanged {
                                onContentHeight(with(density) { it.height.toDp().value.roundToInt() })
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Body(key, widthDp - 24f, false, now, minute, steps, health, healthOk, events, context, id)
                    }
                },
            )
        }
    }

    /** One of the card's panels: rounded, its edge a Kue-blue line brighter at the top. */
    @Composable
    private fun Panel(
        modifier: Modifier = Modifier,
        style: PanelStyle = PanelStyle(),
        content: @Composable () -> Unit,
    ) {
        Box(
            with(Styles) { modifier.fillMaxWidth().dressed(style, button = false) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }

    /** The line between two parts of a panel. */
    private val LINE: Color
        get() = K.Ink.copy(alpha = 0.14f)

    /** A thin upright line between two parts of a panel, faded at both ends. */
    @Composable
    private fun Upright(modifier: Modifier = Modifier) {
        Box(
            modifier
                .padding(vertical = 4.dp)
                .width(1.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            LINE,
                            LINE,
                            Color.Transparent,
                        )
                    )
                )
        )
    }

    /** A thin level line, faded at both ends. */
    @Composable
    private fun Across() {
        Box(
            Modifier.fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            LINE,
                            LINE,
                            Color.Transparent,
                        )
                    )
                )
        )
    }

    /** One drawn icon in the right-hand column beside the agenda; no box round it. */
    @Composable
    private fun SideIcon(path: String, label: String, onTap: () -> Unit) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).cardTap(label) { onTap() },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(path, 24.dp, K.Ink, 2f)
        }
    }

    /** Read again: a circular arrow. */
    private const val REFRESH = "M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 4.5v4.5H15"

    /** A weather heading icon, drawn in lines like the agenda's calendar: a sun behind a cloud. */
    private const val WEATHER =
        "M8 3.5v1.5M3.2 8.3h1.5M4.6 4.9l1.06 1.06M11.4 4.9l-1.06 1.06M5.4 10.9a3 3 0 0 1 5.2-3.2M8 20h9.5a3.5 3.5 0 0 0 .3-6.99A5 5 0 0 0 8.4 13.6 3.2 3.2 0 0 0 8 20z"

    /** The size of the card's app icons; the home pages use it too, so every icon on home is one size. */
    // The dock's size, so the card's rows match the dock under them.
    val iconDp: Int
        get() = Phone.dockIconDp

    /** How many apps the Most used folder holds. */
    const val MOST_USED = 12

    /** [wide] and [high]: the room it has, in dp. [fill]: it runs its page, with its rows of apps at the foot. */
    @Composable
    fun Card(
        wide: Float,
        high: Float = Float.MAX_VALUE,
        modifier: Modifier = Modifier,
        onContentHeight: (Int) -> Unit = {},
        holdModifier: Modifier = Modifier,
        fill: Boolean = false,
    ) {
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
        LaunchedEffect(Nav.resumes, Phone.weatherPlace) {
            withContext(Dispatchers.IO) { refresh(context, now = false) }
        }
        val now = remember(minute, Nav.resumes) { Date() }
        // Starts from the last count saved today, so it doesn't sit on "waiting" after KuePhone restarts.
        var steps by remember { mutableStateOf(savedToday(context)) }
        // The day's real total from Health Connect when it can be read; otherwise the phone's own counter (which only
        // knows the steps since KuePhone first looked today). The health square's other readings, and whether all it
        // shows is allowed.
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
        // While the card shows, every new count from the step counter goes straight on.
        val allowed = stepsAllowed(context) && hasStepCounter(context)
        DisposableEffect(allowed, Nav.resumes) {
            val sm = context.getSystemService(SensorManager::class.java)
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            val l =
                object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) {
                        val n = countToday(context, e.values[0])
                        if (!stepsFromHealth) steps = n
                    }

                    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                }
            if (on("health") && allowed && sm != null && sensor != null)
                sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            onDispose { sm?.unregisterListener(l) }
        }
        // Read again at once when the phone's calendar changes or a calendar is switched on or off, as well as every 15
        // minutes.
        LaunchedEffect(Unit) { Feed.watchCalendar(context) }
        val events by
            produceState(
                emptyList<Feed.Found>(),
                Nav.resumes,
                minute / 15,
                Feed.calendarChanges,
                Phone.hiddenCalendars,
                Phone.shownCalendars,
            ) {
                value = withContext(Dispatchers.IO) { Feed.nextEvents(context, 60, days = 7) }
            }
        // The agenda opened past its first few; closed again whenever KuePhone is come back to.
        LaunchedEffect(Nav.resumes) { agendaOpen = false }
        // Fitted to what it shows: the parts switched on in Settings › Kue card are shown, and the card is exactly as
        // tall as
        // they are. With apps in it, it runs the full length of its page and the rows of apps take what is left.
        val density = LocalDensity.current
        DisposableEffect(Unit) {
            onDispose { Drags.cardArea = Rect.Zero }
        }
        val coming = events.filter { !it.over }
        // Running its page, everything in it shares the height there is and none of it is ever cut ([Shares]).
        val runs = fill && Phone.cardApps
        val gap = Phone.gapUnderDp
        val status = Phone.cardStatus && !Phone.statusBar
        // No "Playing" line.
        val extras = if (Phone.cardCountdown) Phone.countdowns.firstOrNull()?.let { countdown(it) }.orEmpty() else ""
        // Just the apps, with not much more than they need: their box has all of it, and the hold that is the panels'
        // otherwise.
        val bare = runs && Store.layout.panels.isEmpty() && !status && extras.isEmpty() && high < shelfDp() * 1.5f
        if (bare) SideEffect { pressedPanel = null }
        Box(modifier.fillMaxSize()) {
            Column(
                // Measured at its whole height, whatever room it has now, so it grows to show everything rather than
                // being cut.
                Modifier.fillMaxWidth()
                    .then(
                        if (fill) Modifier.fillMaxHeight()
                        else Modifier.wrapContentHeight(Alignment.Top, unbounded = true)
                    )
                    .clipToBounds()
                    // The whole card takes a dropped app or folder while it holds apps; outlined only while dragging.
                    // No edge line otherwise.
                    .then(
                        if (Phone.cardApps && Drags.now != null)
                            Modifier.border(2.dp, K.Accent, RoundedCornerShape(16.dp))
                        else Modifier
                    )
                    .onGloballyPositioned { if (Phone.cardApps) Drags.cardArea = it.boundsInRoot() }
                    .onSizeChanged { if (!fill) onContentHeight(with(density) { it.height.toDp().value.roundToInt() }) }
            ) {
                // The card's own part: held for its menu, or held and moved to drag the card. The rows of apps under it
                // keep their
                // size and never move; the boxes have the rest, from edge to edge, the same gap between them all.
                if (!bare)
                    androidx.compose.ui.layout.Layout(
                        measurePolicy = Shares.Boxes(gap),
                        modifier =
                            Modifier.then(if (runs) Modifier.weight(1f) else Modifier)
                                .onGloballyPositioned { cardAt = it.boundsInRoot().topLeft }
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        // A new touch: no panel under it until one says so.
                                        val down =
                                            awaitFirstDown(
                                                requireUnconsumed = false,
                                                pass = PointerEventPass.Initial,
                                            )
                                        pressedPanel = null
                                        pressedAt = cardAt + down.position
                                        round = ROUND_DP.dp.toPx()
                                    }
                                }
                                .then(holdModifier)
                                .fillMaxWidth()
                                .padding(
                                    bottom = if (Phone.cardApps && Store.layout.panels.isNotEmpty()) gap.dp else 0.dp
                                ),
                        content = {
                            // The phone's status line, as at the top of the screen: apps with notifications, Bluetooth,
                            // Wi-Fi, mobile signal, battery. Switched off in Settings, the battery shows as a ring
                            // beside the time instead. Only when the phone's own status bar is off, or they would be
                            // there twice.
                            if (status) StatusLine(minute)
                            // The panels, each its own piece: in the order, boxes, widths and sizes chosen in Settings
                            // › Dashboard › Panels. To start with: the weather on its own at the top; the time and
                            // health side by side over the diary in one box; Search, Camera and Settings in one bar.
                            PanelBoxes(fill, wide, now, minute, steps, health, healthOk, coming, context)
                            if (extras.isNotEmpty())
                                Words(extras, 12, K.Soft, modifier = Modifier.padding(horizontal = 8.dp))
                        },
                    )
                // The rows of apps in a box like those above.
                if (Phone.cardApps)
                    AppRows(
                        if (!fill) Modifier
                        else
                            (if (bare) Modifier.weight(1f).then(holdModifier) else Modifier)
                                .then(with(Styles) { Modifier.box() })
                                .padding(top = 2.dp, bottom = 2.dp),
                        fill,
                        spread = bare,
                    )
            }
        }
    }

    /**
     * The "Most used" folder: looks like their other folders and opens like one, but KuePhone fills it with the apps
     * opened most. The apps stay in their own folders too.
     */
    @Composable
    private fun MostUsedTile(modifier: Modifier, icon: Int, names: Int) {
        // Counted again each time home is come back to, after the app just used.
        val apps = remember(Nav.resumes, Apps.all, Phone.hidden) { Phone.mostUsed(MOST_USED) }
        val like = Store.layout.home.filterIsInstance<FolderItem>().firstOrNull()
        Column(
            modifier
                .clip(RoundedCornerShape(12.dp))
                .cardTap("Most used apps") { Nav.sheet = Sheet.MostUsed }
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FolderIcon(
                FolderItem(
                    "most-used",
                    "Most used",
                    apps,
                    colour = like?.colour ?: 0L,
                    look = (like?.look ?: 2).let { if (it == 3) 2 else it },
                ),
                icon.dp,
            )
            if (Phone.labels) {
                Spacer(Modifier.height(2.dp))
                Home.Label("Most used", names)
            }
        }
    }

    /**
     * The apps and folders in the card, in rows that each swipe sideways, as the rows in KueSounds do. They are shared
     * out over the rows in order.
     */
    @Composable
    private fun AppRows(modifier: Modifier, fill: Boolean = false, spread: Boolean = false) {
        val layout = Store.layout
        val placed = layout.cardItems.mapNotNull { id -> layout.home.firstOrNull { it.id == id } }
        val chosen = iconDp
        BoxWithConstraints(modifier.fillMaxWidth()) {
            // Five places to a row, in line with the dock's under them.
            val gap = Phone.widgetGapDp.toFloat()
            val inset = (Home.iconsIn(maxWidth.value + gap, CardRows.ACROSS, chosen) - gap / 2f).dp
            val cellW = (maxWidth - inset * 2) / CardRows.ACROSS
            Column(
                // At most two rows, so no scrolling up and down; each row swipes sideways.
                Modifier.fillMaxWidth().then(if (spread) Modifier.fillMaxHeight() else Modifier).padding(bottom = 6.dp),
                verticalArrangement = if (spread) Arrangement.SpaceEvenly else Arrangement.spacedBy(4.dp),
            ) {
                // Shown once there is something to put in it.
                val mostUsed = Phone.mostUsedFolder && Phone.mostUsed(1).isNotEmpty()
                if (placed.isEmpty() && !mostUsed) {
                    Words(
                        "Hold an app or folder and tap Into the dashboard to put it here.",
                        12,
                        K.Soft,
                        modifier = Modifier.padding(8.dp),
                    )
                    return@Column
                }
                // One row while the agenda is opened out, so the agenda has the room.
                val most = if (fill && agendaOpen) 1 else Phone.cardAppRows
                // Five across, the dock's sizes and places; more in a row swipe along. The Most used folder takes the
                // first place of the first row; the rest follow on as placed.
                val extra = if (mostUsed) 1 else 0
                // Any number in each row, sorted as chosen in Settings. Worked out again when home is come back to, not
                // while an app is being opened, so nothing jumps under the finger.
                val rows =
                    remember(
                        placed,
                        Phone.cardOrder,
                        Phone.cardFoldersAbove,
                        most,
                        extra,
                        layout.cardSplit,
                        Nav.resumes,
                        Apps.all,
                        Phone.hidden,
                        Phone.renames,
                    ) {
                        CardRows.arrange(
                            placed,
                            Phone.cardOrder,
                            Phone.cardFoldersAbove,
                            most,
                            extra,
                            layout.cardSplit,
                            rowFacts(),
                        )
                    }
                SideEffect { shownRows = rows.map { r -> r.map { it.id } } }
                // Icons always at the size chosen; the rows keep their own height and the card's top part gives way.
                val icon = chosen
                for (r in rows.indices) {
                    val lead = if (r == 0) extra else 0
                    val row = rows[r]
                    // While one is dragged: the others with its place among them. Gone to the other row, it stays here
                    // with no width, since the finger is still on it.
                    val move = moving
                    val places: List<Pair<Item, Place>> =
                        remember(row, move) {
                            val own = move?.let { m -> row.indexOfFirst { it.id == m.id } } ?: -1
                            val one = move?.let { m -> rows.flatten().firstOrNull { it.id == m.id } }
                            if (move == null || one == null) row.map { it to Place.HERE }
                            else {
                                val rest = row.filter { it.id != move.id }.map { it to Place.HERE }.toMutableList()
                                if (move.row == r)
                                    rest.add(
                                        move.index.coerceIn(0, rest.size),
                                        one to if (own >= 0) Place.HERE else Place.GAP,
                                    )
                                else if (own >= 0) rest.add(own.coerceAtMost(rest.size), one to Place.AWAY)
                                rest
                            }
                        }
                    if (row.isEmpty() && lead == 0) continue
                    // A sideways swipe stays in its row: what the row doesn't use isn't passed on to the pages, so only
                    // a deliberate swipe outside the rows turns the page. Back to the start after KuePhone is left and
                    // come back to, or its page is swiped away and back.
                    val state = rememberLazyListState()
                    LaunchedEffect(Nav.resumes, Nav.page, Nav.homePresses) { state.scrollToItem(0) }
                    // The one just let go here is brought into view (a row keeps showing what it showed, so one put
                    // first would be just off its start).
                    LaunchedEffect(reveal, row) {
                        val at = row.indexOfFirst { it.id == reveal }
                        if (at < 0) return@LaunchedEffect
                        withFrameNanos {}
                        val info = state.layoutInfo
                        val there = info.visibleItemsInfo.firstOrNull { it.key == reveal }
                        if (there == null || there.offset < 0 || there.offset + there.size > info.viewportEndOffset)
                            state.animateScrollToItem(if (at == 0) 0 else at + lead)
                        reveal = null
                    }
                    // While an app or folder is dragged over this row near either end, the row slides that way, so it
                    // can be let go first or last.
                    var rowArea by remember { mutableStateOf(Rect.Zero) }
                    DisposableEffect(r, lead, state) {
                        sliding[r] = state to lead
                        onDispose {
                            Drags.cardRows.remove(r)
                            sliding.remove(r)
                        }
                    }
                    val dragging = Drags.now != null
                    val edgePx = with(LocalDensity.current) { 44.dp.toPx() }
                    LaunchedEffect(dragging) {
                        while (dragging) {
                            val d = Drags.now ?: break
                            val a = rowArea
                            // For an app only the very end, as wide as a folder's side, so the last folder in view can
                            // take it.
                            val edge = if (d.item is AppItem) a.width / CardRows.ACROSS * CardMove.SIDE else edgePx
                            if (d.at.y in a.top..a.bottom) {
                                if (d.at.x > a.right - edge && state.canScrollForward) state.dispatchRawDelta(14f)
                                else if (d.at.x < a.left + edge && state.canScrollBackward) state.dispatchRawDelta(-14f)
                            }
                            if (r == 0) Drags.lookAtRows()
                            delay(16)
                        }
                    }
                    // One line for the names, so the rows sit close like the dock's ("squeeze"), or two for all of a
                    // row with one too long for that.
                    val named = (if (lead > 0) listOf("Most used") else emptyList()) + row.map { nameOf(it) }
                    val names = if (Phone.labels && Home.twoLines("c$r", named, cellW)) 2 else 1
                    val nameH =
                        (if (names == 2) Home.twoSp().toFloat() else Phone.labelSp * 1.45f) *
                            LocalDensity.current.fontScale
                    // The row's ends fade out where an icon there is cut. With only whole ones showing nothing fades,
                    // so the count on the last is as clear as the others.
                    LazyRow(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = inset)
                            .nestedScroll(keepSideways)
                            .onGloballyPositioned {
                                rowArea = it.boundsInRoot()
                                Drags.cardRows[r] = rowArea
                            }
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                val edge = 12.dp.toPx()
                                // Whether the one at an end is part in the row and part out of it; by a hair is only
                                // rounding.
                                val info = state.layoutInfo
                                val hair = 3.dp.toPx()
                                fun cut(size: Int, out: Int) = out > hair && size - out > hair
                                val first = info.visibleItemsInfo.firstOrNull()
                                val last = info.visibleItemsInfo.lastOrNull()
                                if (last != null && cut(last.size, last.offset + last.size - info.viewportEndOffset))
                                    drawRect(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Black,
                                                Color.Transparent,
                                            ),
                                            startX = size.width - edge,
                                            endX = size.width,
                                        ),
                                        topLeft = Offset(size.width - edge, 0f),
                                        size = Size(edge, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                if (first != null && cut(first.size, info.viewportStartOffset - first.offset))
                                    drawRect(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.Black,
                                            ),
                                            startX = 0f,
                                            endX = edge,
                                        ),
                                        size = Size(edge, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                            },
                        state = state,
                        // Room above each row for the count badges, which sit out on the icons' corners.
                        // And under a second line, for the tails of its letters: the row is cut at its edges.
                        contentPadding =
                            PaddingValues(
                                top = 10.dp,
                                bottom = if (names == 2) 4.dp else 0.dp,
                            ),
                    ) {
                        if (lead > 0) item(key = "most-used") { MostUsedTile(Modifier.width(cellW), icon, names) }
                        items(
                            places.size,
                            key = {
                                places[it].let { (item, place) -> if (place == Place.GAP) GAP + item.id else item.id }
                            },
                        ) { i ->
                            val (item, place) = places[i]
                            // The others glide along while one is dragged; at any other time a row changes at once.
                            val glide =
                                Modifier.animateItem(
                                    fadeInSpec = null,
                                    fadeOutSpec = null,
                                    placementSpec =
                                        if (!dragging) null
                                        else
                                            spring(
                                                stiffness = Spring.StiffnessMediumLow,
                                                visibilityThreshold = IntOffset(1, 1),
                                            ),
                                )
                            if (place == Place.GAP) {
                                Held(item, glide.width(cellW), icon, names)
                                return@items
                            }
                            DisposableEffect(item.id) {
                                onDispose { Drags.cardCells.remove(item.id) }
                            }
                            Home.Cell(
                                item,
                                null,
                                layout.home.indexOf(item),
                                Phone.labels,
                                glide
                                    .then(
                                        if (place == Place.AWAY) Modifier.graphicsLayer { alpha = 0f }.width(0.dp)
                                        else Modifier.width(cellW)
                                    )
                                    .onGloballyPositioned { Drags.cardCells[item.id] = it.boundsInRoot() },
                                iconDp = icon,
                                fitHeight = (icon + 8f + nameH).dp,
                                place = cellW,
                                names = names,
                            )
                        }
                    }
                }
            }
        }
    }

    /** The place made for one dragged over from the other row: the same faint icon it leaves in its own. */
    @Composable
    private fun Held(item: Item, modifier: Modifier, icon: Int, names: Int) {
        Column(
            modifier.graphicsLayer { alpha = 0.25f }.padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (item is FolderItem) FolderIcon(item, icon.dp) else if (item is AppItem) AppIcon(item.key, icon.dp)
            if (Phone.labels) {
                Spacer(Modifier.height(2.dp))
                Home.Label(nameOf(item), names)
            }
        }
    }

    private fun nameOf(item: Item): String = if (item is FolderItem) item.name else Apps.labelOf((item as AppItem).key)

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
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        (level * 100 / scale.coerceAtLeast(1)) to
            (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }
        .getOrDefault(-1 to false)

    /** Wi-Fi and mobile signal (0 to 4, or -1 when not connected or not known) and whether Bluetooth is on. */
    private data class Signals(val wifi: Int, val mobile: Int, val bluetooth: Boolean)

    private fun signals(context: Context): Signals {
        val wifi = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) -1
            else {
                val rssi = if (Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                when {
                    rssi == Int.MIN_VALUE -> 3
                    rssi >= -55 -> 4
                    rssi >= -66 -> 3
                    rssi >= -77 -> 2
                    rssi >= -88 -> 1
                    else -> 0
                }
            }
        }
            .getOrDefault(-1)
        val mobile = runCatching {
            if (Build.VERSION.SDK_INT >= 28)
                context.getSystemService(TelephonyManager::class.java).signalStrength?.level ?: -1
            else -1
        }
            .getOrDefault(-1)
        val bt = runCatching {
            context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
        }
            .getOrDefault(false)
        return Signals(wifi, mobile, bt)
    }

    @Composable
    private fun StatusLine(minute: Int) {
        val context = LocalContext.current
        val sig = remember(minute, Nav.resumes) { signals(context) }
        val (level, charging) = remember(minute, Nav.resumes) { batteryNow(context) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Apps with notifications, as their icons. Tap an app's icon: its newest notification opens (or the app).
            // Tap the rest of the line: the phone's notifications come down. The icons take what room is left once the
            // right-hand group (Bluetooth, Wi-Fi, signal, battery) has its own, so the battery never wraps.
            val noted =
                Dots.counts
                    .filterValues { it > 0 }
                    .keys
                    .mapNotNull { pkg -> Apps.all.firstOrNull { it.pkg == pkg } }
                    .take(7)
            Row(
                Modifier.weight(1f).clipToBounds(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (e in noted) Box(
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .cardTap(e.label) {
                            val note = Dots.notes[e.pkg]?.firstOrNull()
                            if (note?.open != null) Dots.open(context, note) else Apps.open(context, e.key, null, null)
                        }
                        .padding(2.dp)
                ) {
                    AppIcon(e.key, 20.dp)
                }
                Spacer(Modifier.weight(1f).height(24.dp).cardTap("Notifications") { pullDownNotifications(context) })
            }
            if (sig.bluetooth) KueSettings.Icon(BLUETOOTH, 16.dp, K.Ink, 2f)
            if (sig.wifi >= 0) Bars(sig.wifi, wifi = true)
            if (sig.mobile >= 0) Bars(sig.mobile, wifi = false)
            if (Phone.cardBattery && level >= 0)
                Text(
                    level.toString() + "%" + if (charging) " charging" else "",
                    color = K.Ink,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                )
        }
    }

    internal const val CAMERA = "M3 8h4l2-3h6l2 3h4v11H3zM12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"

    /** Opens the phone's own Settings. */
    internal fun openPhoneSettings(context: Context) {
        val go = runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (go.isFailure) Ui.say("Phone settings would not open")
    }

    /** The phone's own battery page. */
    internal fun openBattery(context: Context) {
        val go = runCatching {
            context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (go.isFailure) openPhoneSettings(context)
    }

    /** Opens the camera for a photo (or, failing that, any camera app). */
    internal fun openCamera(context: Context) {
        val tries =
            listOf(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            )
        for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
            return
        Ui.say("No camera app found")
    }

    private const val BLUETOOTH = "M7 7l10 10-5 4V3l5 4L7 17"
    private const val WIFI = "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01"

    /** Signal as four bars, the ones reached bright (Wi-Fi with its fan beside them). */
    @Composable
    private fun Bars(level: Int, wifi: Boolean) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            if (wifi) {
                KueSettings.Icon(WIFI, 15.dp, K.Ink, 2f)
                Spacer(Modifier.width(2.dp))
            }
            for (b in 1..4) Box(
                Modifier.size(width = 3.dp, height = (3 + b * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (b <= level) K.Ink else K.Ink.copy(alpha = 0.25f))
            )
        }
    }

    /** The battery as a ring with its number inside; while charging a light runs round it. */
    @Composable
    private fun BatteryRing(minute: Int) {
        val context = LocalContext.current
        val (level, charging) = remember(minute, Nav.resumes) { batteryNow(context) }
        if (level < 0) return
        val part by
            animateFloatAsState(
                level / 100f,
                tween(KueMotion.SWEEP, easing = KueMotion.side),
                label = "battery",
            )
        val run = Styles.flow(charging, level)
        val colour =
            when {
                level <= 15 -> K.Bad
                charging -> K.Good
                else -> K.Accent
            }
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 3.5f.dp.toPx()
                val s = Size(size.width - w, size.height - w)
                drawArc(K.Raised, -90f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
                drawArc(
                    colour,
                    -90f,
                    360f * part,
                    false,
                    Offset(w / 2, w / 2),
                    s,
                    style = Stroke(w, cap = StrokeCap.Round),
                )
                if (run != null)
                    drawArc(
                        Color.White.copy(alpha = 0.8f),
                        run.value * 360f - 90f,
                        18f,
                        false,
                        Offset(w / 2, w / 2),
                        s,
                        style = Stroke(w, cap = StrokeCap.Round),
                    )
            }
            Words(level.toString(), 12, K.Ink, bold = true)
        }
    }

    /**
     * A swipe that moved a row stays in the row (what is left at the row's end isn't passed on, so the page doesn't
     * half turn); a swipe on a row that can't move that way (all its apps showing, or already at its end) turns the
     * page.
     */
    private val keepSideways =
        object : NestedScrollConnection {
            var rowMoved = false

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.x != 0f) rowMoved = true
                return if (rowMoved) Offset(available.x, 0f) else Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                val kept = if (rowMoved) Velocity(available.x, 0f) else Velocity.Zero
                rowMoved = false
                return kept
            }
        }

    /**
     * A part of the card that does something when tapped. A press held past the hold time is the card's own hold (its
     * menu, or a drag), so it does nothing here: otherwise letting go of a hold would also open the clock or weather.
     */
    private fun Modifier.cardTap(label: String, action: () -> Unit): Modifier = semantics {
        role = Role.Button
        onClick(label) {
            action()
            true
        }
    }
        .pointerInput(label, action) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val up = waitForUpOrCancellation()
                if (up != null && up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis)
                    action()
            }
        }

    /** The agenda opened past its first few (the "+N more" line or the count beside the heading). */
    private var agendaOpen by mutableStateOf(false)

    /**
     * The agenda under the date: a heading with the count and a drop-down, then each event with its time (or ALL DAY)
     * beside its name, behind a light-blue bar. [show] of them; "+N more" opens the rest.
     */
    @Composable
    private fun Agenda(list: List<Feed.Found>, show: Int, context: Context, search: Boolean) {
        val allToday = list.all { it.today }
        Column {
            // The heading: calendar, "Agenda", the count with a drop-down, then the menu dots (open the calendar).
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(12.dp)).cardTap("Agenda") {
                        if (list.size > show || agendaOpen) agendaOpen = !agendaOpen
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.CALENDAR, 22.dp, K.Ink, 2f)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (allToday && list.isNotEmpty()) "Today's agenda" else "Agenda",
                        color = K.Ink,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f),
                    )
                    if (list.isNotEmpty())
                        Words(list.size.toString() + if (list.size == 1) " event" else " events", 13, K.Soft)
                    if (list.size > show || agendaOpen) {
                        Spacer(Modifier.width(4.dp))
                        KueSettings.Icon(if (agendaOpen) "M6 15l6-6 6 6" else "M6 9l6 6 6-6", 16.dp, K.Soft, 2.2f)
                    }
                }
                Upright(Modifier.padding(horizontal = 8.dp))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).cardTap("Open the calendar") {
                        openCalendar(context)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Icon(DOTS, 20.dp, K.Ink, 2f, filled = true)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (list.isEmpty())
                Words(
                    if (Feed.calendarAllowed(context)) "Nothing coming up" else "Tap to show your calendar",
                    13,
                    K.Soft,
                )
            else
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(K.KueBlue))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (e in list.take(show)) Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).cardTap(e.title) {
                                DiaryOpen.openEvent(context, e.id, e.begin)
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val dayWord =
                                if (e.today) "Today" else SimpleDateFormat("EEE d MMM", Locale.UK).format(Date(e.begin))
                            val at = Clocks.at(Date(e.begin))
                            Box(Modifier.width(72.dp)) {
                                if (e.allDay)
                                    Box(
                                        Modifier.clip(RoundedCornerShape(12.dp))
                                            .background(K.KueBlue.copy(alpha = 0.85f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Words(
                                            if (e.today) "ALL DAY"
                                            else
                                                SimpleDateFormat("EEE", Locale.UK)
                                                    .format(Date(e.begin))
                                                    .uppercase(Locale.UK),
                                            12,
                                            K.Dark,
                                            bold = true,
                                        )
                                    }
                                else Words(at, 15, K.KueBlue, bold = true)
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
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val more = list.size - show
                Box(Modifier.weight(1f)) {
                    if (more > 0 || agendaOpen)
                        Words(
                            if (agendaOpen) "Show fewer" else "+ $more more " + if (more == 1) "event" else "events",
                            13,
                            K.Soft,
                            modifier =
                                Modifier.clip(RoundedCornerShape(8.dp))
                                    .cardTap("More of the agenda") { agendaOpen = !agendaOpen }
                                    .padding(vertical = 6.dp),
                        )
                }
                Upright(Modifier.padding(horizontal = 4.dp))
                SideIcon(REFRESH, "Refresh the agenda") { Feed.refreshCalendar(context) }
                if (search) {
                    Upright(Modifier.padding(horizontal = 4.dp))
                    SideIcon(KueSettings.Icons.SEARCH, "Search") {
                        Drawer.searchFirst = true
                        Nav.drawer = true
                    }
                    Upright(Modifier.padding(horizontal = 4.dp))
                    SideIcon(CAMERA, "Camera") { openCamera(context) }
                    Upright(Modifier.padding(horizontal = 4.dp))
                    SideIcon(KueSettings.Icons.GEAR, "Phone settings") { openPhoneSettings(context) }
                }
            }
        }
    }

    /** A map pin, in lines. */
    private const val PIN =
        "M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11zM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"

    /** One of the bar's three: a drawn icon in Kue yellow and its name in white. */
    @Composable
    private fun LineAction(path: String, label: String, modifier: Modifier, onTap: () -> Unit) {
        Row(
            modifier.fillMaxHeight().cardTap(label) { onTap() }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            KueSettings.Icon(path, 22.dp, K.Accent, 2.2f)
            Spacer(Modifier.width(8.dp))
            // Smaller if the phone's text is set large, never cut.
            var fit by remember(label) { mutableFloatStateOf(1f) }
            Text(
                label,
                color = K.Ink,
                fontSize = (14.5f * fit).sp,
                fontFamily = K.Poppins,
                maxLines = 1,
                softWrap = false,
                onTextLayout = { if (it.didOverflowWidth && fit > 0.6f) fit -= 0.05f },
            )
        }
    }

    /** The day an event falls on (an all-day one is stored at midnight UTC, so it is read in UTC). */
    private fun dayOf(e: Feed.Found): LocalDate =
        Instant.ofEpochMilli(e.begin).atZone(if (e.allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()

    /**
     * The weather at the top of the card: the place (tap for places, swipe the panel sideways between them), Details,
     * and five days across. A tap on a day opens the full forecast. The appointments are under the date.
     */
    @Composable
    private fun WeatherAcross(tall: Boolean = false) {
        val w = weather
        val today = LocalDate.now()
        val days = (0 until 5).map { today.plusDays(it.toLong()) }
        // A sideways swipe on the panel moves through the weather places; the swipe is taken here, so the page doesn't
        // turn.
        val places = allPlaces
        val at = places.indexOf(Phone.weatherPlace).coerceAtLeast(0)
        val swipe =
            if (places.size < 2) Modifier
            else
                Modifier.pointerInput(places, at) {
                    var moved = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { moved = 0f },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            moved += dx
                        },
                        onDragEnd = {
                            if (abs(moved) > 60.dp.toPx())
                                showPlace(places[(at + (if (moved < 0) 1 else -1) + places.size) % places.size])
                        },
                    )
                }
        // Given more height than it can grow into, its lines are spread down it.
        Column(
            Modifier.fillMaxWidth().then(if (tall) Modifier.fillMaxHeight() else Modifier).then(swipe),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            // The place the weather is for, where "Diary" was; a dot for each place when there are several. The place
            // takes all the room the refresh and Details leave.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(PIN, 22.dp, K.Ink, 2f)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        w?.place
                            ?: if (Phone.weatherPlace.isEmpty()) "Here" else Phone.weatherPlace.substringBefore('|'),
                        color = K.Ink,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).cardTap("Weather places") {
                                Nav.sheet = Sheet.WeatherPlace
                            },
                    )
                    if (places.size > 1) {
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            places.indices.forEach { i ->
                                Box(
                                    Modifier.size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (i == at) K.Accent else K.Soft.copy(alpha = 0.5f))
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    "Details ›",
                    color = K.KueBlue,
                    fontSize = 13.sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                    modifier =
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .cardTap("Weather details") {
                                weekDay = null
                                Nav.sheet = Sheet.Weather
                            }
                            .padding(vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                days.forEachIndexed { i, day ->
                    if (i > 0) Upright()
                    val wd = w?.days?.firstOrNull { it.date == day.toString() }
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).cardTap(
                            "Weather for " + day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.UK)
                        ) {
                            weekDay = day.toString()
                            Nav.sheet = Sheet.Weather
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            day.format(DateTimeFormatter.ofPattern("EEE", Locale.UK)).uppercase(Locale.UK),
                            color = if (i == 0) K.Accent else K.Soft,
                            fontSize = 12.sp,
                            fontFamily = K.Poppins,
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = if (i == 0) FontWeight.Bold else null,
                        )
                        if (wd != null) {
                            WeatherPics.Pic(describe(wd.code).second, 26.dp)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    Math.round(wd.high).toString() + "°",
                                    color = K.Ink,
                                    fontSize = 15.sp,
                                    fontFamily = K.Poppins,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    Math.round(wd.low).toString() + "°",
                                    color = K.Soft,
                                    fontSize = 12.sp,
                                    fontFamily = K.Poppins,
                                    maxLines = 1,
                                    softWrap = false,
                                )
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
    private fun DiaryLines(events: List<Feed.Found>, context: Context, tall: Boolean = false) {
        val today = LocalDate.now()
        fun at(e: Feed.Found) = if (e.allDay) "All day" else Clocks.at(Date(e.begin))
        val list = events.filter { dayOf(it) <= today }
        val line1 = if (list.isEmpty()) "Today: nothing on" else "Today: " + at(list[0]) + " · " + list[0].title.trim()
        val line2 =
            when {
                list.size >= 2 ->
                    at(list[1]) +
                        " · " +
                        list[1].title.trim() +
                        if (list.size > 2) "  +" + (list.size - 2) + " more" else ""
                else ->
                    events
                        .firstOrNull { dayOf(it) > today }
                        ?.let { n ->
                            "Next: " +
                                dayOf(n).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)) +
                                ", " +
                                at(n).replaceFirstChar { it.lowercase() } +
                                " · " +
                                n.title.trim()
                        }
                        ?: if (Feed.calendarAllowed(context)) "Nothing else this week" else "Tap to show your calendar"
            }
        // What comes after those, as far as the height it is given goes.
        fun later(e: Feed.Found) =
            (if (dayOf(e) <= today) at(e)
            else
                dayOf(e).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)) +
                    ", " +
                    at(e).replaceFirstChar { it.lowercase() }) + " · " + e.title.trim()
        val after = events.filter { dayOf(it) > today }
        val rest = if (!tall) emptyList() else (if (list.size >= 2) list.drop(2) + after else after.drop(1)).take(6)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f)
                    .then(if (rest.isNotEmpty()) Modifier.fillMaxHeight() else Modifier.height(IntrinsicSize.Min))
                    .clip(RoundedCornerShape(8.dp))
                    .cardTap("Open the calendar") {
                        if (Feed.calendarAllowed(context)) openCalendar(context) else Host.askCalendar()
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(K.KueBlue))
                Spacer(Modifier.width(10.dp))
                AsManyAsFit(2, Modifier.weight(1f)) {
                    Text(
                        line1,
                        color = K.Ink,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        line2,
                        color = K.Soft,
                        fontSize = 13.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    for (e in rest) Text(
                        later(e),
                        color = K.Soft,
                        fontSize = 13.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                Modifier.size(34.dp).clip(CircleShape).cardTap("Refresh the diary") {
                    Feed.refreshCalendar(context)
                },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(REFRESH, 20.dp, K.Soft, 2f)
            }
        }
    }

    /**
     * Lines one under another, in the middle of the height there is: the first [always], and after them only those that
     * fit whole.
     */
    @Composable
    private fun AsManyAsFit(always: Int, modifier: Modifier, content: @Composable () -> Unit) {
        androidx.compose.ui.layout.Layout(
            content,
            modifier,
            object : MeasurePolicy {
                override fun MeasureScope.measure(
                    measurables: List<Measurable>,
                    constraints: Constraints,
                ): MeasureResult {
                    val all = measurables.map {
                        it.measure(
                            constraints.copy(
                                minWidth = 0,
                                minHeight = 0,
                                maxHeight = Constraints.Infinity,
                            )
                        )
                    }
                    var used = 0
                    val shown =
                        all.withIndex()
                            .takeWhile { (i, p) ->
                                (i < always || used + p.height <= constraints.maxHeight && constraints.hasBoundedHeight)
                                    .also { if (it) used += p.height }
                            }
                            .map { it.value }
                    val h = maxOf(used, constraints.minHeight)
                    return layout(constraints.maxWidth, h) {
                        var y = (h - used) / 2
                        for (p in shown) {
                            p.place(0, y)
                            y += p.height
                        }
                    }
                }

                override fun IntrinsicMeasureScope.minIntrinsicHeight(
                    measurables: List<IntrinsicMeasurable>,
                    width: Int,
                ): Int = measurables.take(always).sumOf { it.minIntrinsicHeight(width) }

                override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                    measurables: List<IntrinsicMeasurable>,
                    width: Int,
                ): Int = measurables.take(always).sumOf { it.maxIntrinsicHeight(width) }
            },
        )
    }

    /** Three dots, upright: the agenda's menu (opens the phone's calendar). */
    private const val DOTS =
        "M12 6.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM12 13.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM12 20.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3z"

    /** The phone's calendar, at today. */
    private fun openCalendar(context: Context) = DiaryOpen.openDay(context)

    /** One hour: its time, picture, temperature, chance of rain and wind (mph, the arrow pointing where it blows). */
    @Composable
    private fun HourCell(h: Forecast.Hour, detail: Boolean = Phone.cardHourDetail) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Words(if (Clocks.full) h.time.take(2) else Clocks.of(h.time), 12, K.Soft)
            WeatherPics.Pic(describe(h.code, h.day).second, 18.dp)
            Words(Math.round(h.temp).toString() + "°", 13, K.Ink, bold = true)
            if (detail) Words(h.rain.toString() + "%", 12, if (h.rain >= 50) K.KueBlue else K.Soft)
            if (detail && h.wind >= 0)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words(Math.round(h.wind).toString(), 12, K.Soft)
                    Box(Modifier.rotate(h.windFrom + 180f)) { KueSettings.Icon(PhoneIcons.UP, 10.dp, K.Soft, 2.4f) }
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
                drawArc(
                    K.Accent,
                    -90f,
                    360f * part,
                    false,
                    Offset(w / 2, w / 2),
                    s,
                    style = Stroke(w, cap = StrokeCap.Round),
                )
            }
            WeatherPics.Foot(22.dp, K.Ink)
        }
    }

    /**
     * Whether the phone's next "alarm clock" is one to wake to: set by a clock app, or KueSounds' wake-up music. Any
     * app can book one for its own use (KueTV does for a recording, 20 seconds early), and it showed here as an alarm.
     * One that doesn't say whose it is still shows.
     */
    private fun isAlarm(context: Context, pkg: String?): Boolean {
        if (pkg == null || pkg == "art.kquinn.kuesounds") return true
        return listOf(AlarmClock.ACTION_SHOW_ALARMS, AlarmClock.ACTION_SET_ALARM).any { act ->
            context.packageManager.queryIntentActivities(Intent(act), 0).any { it.activityInfo.packageName == pkg }
        }
    }

    /** For the report: when the phone's next alarm clock is, and which app booked it. */
    fun alarmLine(context: Context): String = runCatching {
        val a = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return "none"
        val pkg = a.showIntent?.creatorPackage
        SimpleDateFormat("EEE HH:mm:ss", Locale.UK).format(Date(a.triggerTime)) +
            " by " +
            (pkg ?: "an app that doesn't say") +
            if (isAlarm(context, pkg)) "" else " (not an alarm, left out)"
    }
        .getOrDefault("not known")

    /** The next alarm: its time when it is within a day, else its day and time. */
    fun nextAlarmShort(context: Context): String? = runCatching {
        val a = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
        if (!isAlarm(context, a.showIntent?.creatorPackage)) return null
        val soon = a.triggerTime - System.currentTimeMillis() < 86_400_000L
        Date(a.triggerTime).let { d ->
            (if (soon) "" else SimpleDateFormat("EEE", Locale.UK).format(d) + " ") + Clocks.at(d)
        }
    }
        .getOrNull()

    private fun battery(context: Context): String = runCatching {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        (level * 100 / scale.coerceAtLeast(1)).toString() + "%" + if (charging) " · charging" else ""
    }
        .getOrDefault("")

    private fun countdown(c: String): String? = runCatching {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(c.substringBefore('|'))!!.time
        val today =
            Calendar.getInstance()
                .apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                .timeInMillis
        val days = Math.round((date - today) / 86_400_000.0).toInt()
        if (days < 0) null
        else c.substringAfter('|') + ": " + if (days == 0) "today" else if (days == 1) "tomorrow" else "$days days"
    }
        .getOrNull()

    /** The day the week's sheet opens on ("2026-12-22"), set by the day tapped on the card; null for today. */
    var weekDay by mutableStateOf<String?>(null)

    /** The credit for where the weather came from. */
    private fun credit(): String =
        when {
            source.startsWith("Combined") ->
                "Weather: five models combined (UK Met Office, CC BY-SA 4.0; ECMWF; DWD; NOAA; Meteo-France), through Open-Meteo (open-meteo.com), CC BY 4.0"
            source.startsWith("Met Office") ->
                "Weather: UK Met Office (CC BY-SA 4.0), through Open-Meteo (open-meteo.com)"
            else -> "Weather: Open-Meteo (open-meteo.com), CC BY 4.0"
        }

    /**
     * The weather for the coming week, opened by tapping the weather. The hours at the top are the day picked: tap a
     * day below to see its hours; today shows the next 24 hours.
     */
    @Composable
    fun WeekSheet() {
        val context = LocalContext.current
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { refresh(context) } }
        val w = weather
        var picked by remember { mutableStateOf(weekDay) }
        val seen = w?.let { describe(it.code, it.day) }
        Sheets.Frame(
            w?.place ?: "Weather",
            {
                if (seen == null) Sheets.Emblem(Panels.sign(Panels.WEATHER)) else WeatherPics.Pic(seen.second, 36.dp)
            },
            if (w == null || seen == null) weatherProblem.ifEmpty { "Getting the weather" }
            else
                Math.round(w.temp).toString() +
                    "° now, " +
                    seen.first.lowercase(Locale.UK) +
                    if (w.rainSoon > 0) ". Rain in the next 3 hours: " + w.rainSoon + "%" else "",
            end = { IconButton(KueSettings.Icons.EDIT, "Pick a place") { Nav.sheet = Sheet.WeatherPlace } },
        ) {
            if (w != null) {
                // The picked day's hours (today: the next 24), swiped along; back to the start for each day picked.
                val first = w.days.firstOrNull()?.date
                val shown = picked?.takeIf { it != first && w.hours.any { h -> h.date == it } }
                val hours = w.hoursFor(shown)
                val heading =
                    if (shown == null) "Next 24 hours"
                    else
                        runCatching {
                                SimpleDateFormat("EEEE d MMMM", Locale.UK)
                                    .format(SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(shown)!!) + ", hour by hour"
                            }
                            .getOrDefault(shown)
                Words(heading, 13, K.Soft, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
                if (hours.isNotEmpty())
                    androidx.compose.runtime.key(shown) {
                        Row(
                            Modifier.fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            for (h in hours) HourCell(h, detail = true)
                        }
                    }
                for (d in w.days) {
                    val (dw, dp) = describe(d.code)
                    val name = runCatching {
                        SimpleDateFormat("EEE d", Locale.UK)
                            .format(SimpleDateFormat("yyyy-MM-dd", Locale.UK).parse(d.date)!!)
                    }
                        .getOrDefault(d.date)
                    val on = d.date == (shown ?: first)
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) K.Raised else Color.Transparent)
                            .clickable(onClickLabel = "Show $name hour by hour") { picked = d.date }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Words(name, 15, modifier = Modifier.width(64.dp))
                        Box(Modifier.width(36.dp)) { WeatherPics.Pic(dp, 24.dp) }
                        Column(Modifier.weight(1f)) {
                            Words(dw, 15)
                            Words("Sun " + Clocks.of(d.sunrise) + " to " + Clocks.of(d.sunset), 12, K.Soft)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Words(Math.round(d.high).toString() + "° / " + Math.round(d.low) + "°", 15, K.Accent)
                            if (d.rain > 0)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WeatherPics.Drop(10.dp)
                                    Spacer(Modifier.width(4.dp))
                                    Words(d.rain.toString() + "%", 12, K.KueBlue)
                                }
                        }
                    }
                }
                Words(credit(), 12, K.Soft)
            }
        }
    }

    /**
     * The weather's places: where the phone is, then the saved places (tap to show one, the bin to take it off), and a
     * place typed to find and save. On the card they are swiped through in this order.
     */
    @Composable
    fun PlaceSheet() {
        val context = LocalContext.current
        var typed by remember { mutableStateOf("") }
        val found by
            produceState(emptyList<Triple<String, Double, Double>>(), typed) {
                value =
                    if (typed.trim().length < 3) emptyList()
                    else {
                        delay(350)
                        withContext(Dispatchers.IO) { searchPlaces(typed) }
                    }
            }
        Sheets.Frame("Weather places", { Sheets.Emblem(Panels.sign(Panels.WEATHER)) }) {
            Words("Swipe the diary on the dashboard sideways to move between these.", 13, K.Soft)
            More.ChoiceRow("Where the phone is", Phone.weatherPlace.isEmpty()) {
                if (
                    context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) !=
                        PackageManager.PERMISSION_GRANTED
                )
                    Host.ask(Manifest.permission.ACCESS_COARSE_LOCATION)
                showPlace("")
                Nav.sheet = Sheet.Weather
            }
            for (p in Phone.weatherPlaces) androidx.compose.runtime.key(p) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        More.ChoiceRow(p.substringBefore('|'), Phone.weatherPlace == p) {
                            showPlace(p)
                            Nav.sheet = Sheet.Weather
                        }
                    }
                    IconButton(KueSettings.Icons.BIN, "Take " + p.substringBefore('|') + " off") {
                        Phone.chooseWeatherPlaces(Phone.weatherPlaces - p)
                        if (Phone.weatherPlace == p) showPlace("")
                    }
                }
            }
            Box(Modifier.field(K.look), contentAlignment = Alignment.CenterStart) {
                Typed(typed, "Add a place: type it, such as York") { typed = it }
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
