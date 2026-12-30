// v2026.12.30
package art.kquinn.kuephone

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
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

    /** How often the weather is asked for. */
    private const val QUARTER_MS = 15 * 60_000L

    /** Set once (MainActivity): the first page gets its boxes, with that page's apps in the rows. */
    var homePending = false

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
    fun holdsApps(l: Layout = Store.layout): Boolean = l.widgets.any { it.widgetId == ID && it.page >= 0 }

    /** Where the app or shortcut [key] ended up, in words, for the notice and the report. */
    fun whereIs(key: String): String {
        val id = AppItem(key).id
        val l = Store.layout
        return when {
            id in l.cardItems -> "in your rows of apps"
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

    /** Today's steps came from Health Connect (the day's true total), not the phone's counter. */
    private var stepsFromHealth by mutableStateOf(false)

    /** What the readings say now, read once for all of them on the screen ([KeepReadings]). */
    private var steps by mutableStateOf<Int?>(null)
    private var health by mutableStateOf(emptyMap<String, String?>())
    private var healthOk by mutableStateOf(true)

    /**
     * Keeps the readings on the screen up to date: Health Connect every few minutes and whenever KuePhone is come back
     * to, and every new count from the step counter as it comes.
     */
    @Composable
    fun KeepReadings() {
        val context = LocalContext.current
        val shown = Health.chosen
        if (shown.isEmpty()) return
        var turn by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { if (steps == null) steps = savedToday(context) }
        Every(300_000L, atOnce = false) { turn++ }
        // The watch has just been read: what it says, there and then.
        DisposableEffect(Unit) {
            val o =
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(self: Boolean) {
                        turn++
                    }
                }
            runCatching { context.contentResolver.registerContentObserver(Steps.TODAY, false, o) }
            onDispose { context.contentResolver.unregisterContentObserver(o) }
        }
        LaunchedEffect(turn, Nav.resumes, shown) {
            val hc = Steps.today(context)
            stepsFromHealth = hc != null
            (hc ?: withContext(Dispatchers.IO) { stepsToday(context) })?.let { steps = it }
            health = Health.read(context)
            healthOk = Health.allowed(context)
        }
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
            if (allowed && sm != null && sensor != null)
                sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            onDispose { sm?.unregisterListener(l) }
        }
    }

    /**
     * One reading: its sign in its colour, the number, and its unit. A tap: allow what isn't allowed yet, otherwise the
     * data behind it ([Health.show]).
     */
    @Composable
    internal fun Reading(k: Health.Kind, s: PanelStyle, tap: Boolean = true) {
        val context = LocalContext.current
        val ask = !healthOk && Steps.available(context)
        val value =
            if (k.key == "steps")
                steps?.let {
                    if (it > 9_999) String.format(Locale.UK, "%.1fk", it / 1000.0) else "%,d".format(Locale.UK, it)
                }
            else health[k.key]
        val since = if (value == null) null else Health.since(Health.taken[k.key], Date().toInstant())
        Box(
            if (!tap) Modifier.fillMaxSize() else Modifier.fillMaxSize().cardTap(k.name) { openReading(context, k.key) }
        ) {
            Styles.SignFace(
                value ?: "-",
                if (ask) "tap to allow" else since ?: k.unit,
                s,
                if (since != null) Pen.soft
                else if (Pen.filled) Pen.words else healthInk(k.key, value, steps, Pen.words),
            ) { size ->
                val colour = Styles.signOr(k.colour)
                if (k.key == "steps") WeatherPics.Footprints(size, colour)
                else KueSettings.Icon(k.icon, size, colour, 2.2f, filled = k.filled)
            }
        }
    }

    /**
     * The colour of a health number: heart rate normal 50 to 100, amber outside, red below 40 or above 130; blood
     * oxygen normal from 95%, amber 92 to 94, red below 92; sleep amber under 6 hours; steps Kue yellow once the day's
     * goal is reached; calories never coloured. A reading half an hour old is grey ([Health.since]). Only the number
     * changes, never the icon.
     */
    private fun healthInk(key: String, value: String?, steps: Int?, ink: Color): Color {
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

    private const val ALARM =
        "M12 20.5a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM12 10v3.5l2.5 1.5M3.5 6.5l3-2.5M20.5 6.5l-3-2.5M7.5 19l-1.5 2M16.5 19l1.5 2"

    /**
     * The time and date, and the next alarm. [room]: its width in dp, so the time sizes itself to it; [beside]:
     * something else shares its line, so it stays a little smaller.
     */
    @Composable
    private fun Clock(
        modifier: Modifier,
        now: Date,
        room: Float,
        beside: Boolean,
        context: Context,
        bell: Boolean,
    ) {
        val big = !beside
        Box(
            modifier.clip(RoundedCornerShape(12.dp)).cardTap("Clock") {
                runCatching {
                    context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val alarm = if (bell) nextAlarmShort(context) else null
            // The alarm clock grows with the time, so it stands about as tall as the figures; with an alarm set, its
            // day and time grow with it. Five characters such as "20:08" are 2.85 times the letter size across; a small
            // "pm" after them adds about 0.6.
            val wide = if (Clocks.full) 2.85f else 3.45f
            val free = room - (if (beside) 14f else 6f)
            val alarmShare = if (!bell) 0f else if (alarm == null) 0.8f else if (Clocks.full) 0.86f else 1.18f
            val alarmLeast = if (!bell) 0f else if (alarm == null) 24f else if (Clocks.full) 36f else 52f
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
            // The alarm is laid out first and the time takes what is left; if the time still doesn't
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
                        color = Pen.words,
                        fontSize = (timeSp * timeFit).sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        lineHeight = (timeSp * timeFit * 1.08f).sp,
                        modifier = Modifier.weight(1f, fill = false),
                        onTextLayout = { if (it.didOverflowWidth && timeFit > 0.6f) timeFit -= 0.05f },
                    )
                    if (!bell) return@Row
                    // The alarm clock.
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.width(alarmW), horizontalAlignment = Alignment.CenterHorizontally) {
                        KueSettings.Icon(ALARM, alarmIcon, if (alarm != null) Pen.sign else Pen.words, 1.8f)
                        if (alarm != null)
                            for (part in alarm.split(' ')) {
                                Text(
                                    part,
                                    color = Pen.sign,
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
                    color = Pen.cue,
                    fontSize = (dateSp * dateFit).sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                    onTextLayout = { if (it.didOverflowWidth && dateFit > 0.6f) dateFit -= 0.05f },
                )
            }
        }
    }

    /** The home screen as it was before a change, while Undo shows. */
    private var before by mutableStateOf<Layout?>(null)
    private var undoWord = ""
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
        before = was
    }

    private fun kept() {
        before = null
        undoDone()
        undoDone = {}
    }

    /** What was just done, with Undo beside it, for a few seconds. */
    @Composable
    fun UndoBar() {
        if (Nav.sheet != null || Nav.settings || Nav.drawer) return
        val was = before ?: return
        // Something else held: it has the bar now.
        if (Nav.resizing != null && Nav.resizing != undoHeld) {
            LaunchedEffect(was) { kept() }
            return
        }
        LaunchedEffect(was, undoWord) {
            delay(8_000)
            kept()
        }
        Sizing.FootBar(top = undoTop) {
            with(Sizing) {
                Words(undoWord, 13, K.Soft, modifier = Modifier.weight(1f).padding(start = 12.dp))
                Foot(PhoneIcons.UNDO, "Undo") {
                    before = null
                    undoDone = {}
                    Nav.resizing = null
                    Store.update { was }
                    undoBack()
                }
            }
        }
    }

    /** What panel [key] shows. [room]: the width it has, in dp; [beside]: it shares its line. */
    @Composable
    private fun Body(
        key: String,
        room: Float,
        beside: Boolean,
        now: Date,
        minute: Int,
        context: Context,
        way: Int,
    ) {
        when (key) {
            Panels.WEATHER -> WeatherAcross()
            Panels.TIME -> Clock(Modifier.fillMaxWidth(), now, room, beside, context, bell = way == 0)
            Panels.PLAYING -> NowPlaying(context)
            Panels.STATUS -> PhoneSigns.Line(minute)
            Panels.COUNTDOWN ->
                Words(
                    Phone.countdowns.firstOrNull()?.let { countdown(it) } ?: "No countdown set",
                    15,
                    Pen.words,
                    centre = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            else -> if (AppPanels.isApp(key)) AppPanel(key, context)
        }
    }

    /**
     * Now playing: what plays in KueSounds or any other player, its picture, and back, play or pause, and on, from
     * Android's media sessions. A tap anywhere else on it opens the player. With nothing playing, a tap opens KueSounds.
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
                KueSettings.Icon(KueSettings.Icons.MUSIC, 22.dp, Pen.sign, 2f)
                Spacer(Modifier.width(10.dp))
                Words("Nothing playing", 15, Pen.soft)
            }
            return
        }
        Row(
            Modifier.fillMaxWidth().cardTap("Open the player") { Media.openApp(context) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                else KueSettings.Icon(KueSettings.Icons.MUSIC, 22.dp, Pen.soft, 2f)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    Media.title,
                    color = Pen.words,
                    fontSize = 15.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (Media.artist.isNotEmpty())
                    Text(
                        Media.artist,
                        color = Pen.soft,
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
        Every(60_000L, key, atOnce = false) { tick++ }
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
                    color = Pen.words,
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
                        Pen.soft,
                    )
                list.isEmpty() -> Words("Nothing to show yet", 13, Pen.soft)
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
                                            color = Pen.sign,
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
                                    color = Pen.words,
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
                                        color = Pen.words,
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
                                            color = Pen.soft,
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
                                        color = Pen.words,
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
                                            color = Pen.cue,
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

    /** Widget or panel [id] by its name. */
    fun titleOf(id: Int, context: Context): String =
        Store.layout.panelWidgets[id]?.let { Panels.name(it) }
            ?: Widgets.info(id)?.loadLabel(context.packageManager)
            ?: "A widget whose app has gone"

    /**
     * One thing KuePhone draws, filling the place it is given and keeping its own information up to date: a box of its
     * own, or [inBox] with others, where the box is theirs together. [hold] holds and drags it; [onContentHeight] says
     * how tall what it shows is. [still]: only a picture of it, for choosing it by or while it is dragged.
     */
    @Composable
    fun Standalone(
        key: String,
        widthDp: Int,
        hold: Modifier,
        onContentHeight: (Int) -> Unit = {},
        id: Int = 0,
        inBox: Boolean = false,
        still: Boolean = false,
        style: PanelStyle = Store.layout.styleFor(id),
        way: Int = Styles.way(key),
    ) {
        val context = LocalContext.current
        if (key == Panels.BOX) {
            if (still) BoxView.Still(id, style, bare = inBox)
            return
        }
        // The rows know where their icons are on the screen; a picture of them mustn't.
        if (key == Panels.ROWS && still) {
            Panel(Modifier.fillMaxSize(), style, inBox, 0.dp) { RowsView.Picture() }
            return
        }
        // The bar fills the place it has, so what is pulled is the bar itself, with no room of its own round it.
        if (key == Panels.TOOLS) {
            LaunchedEffect(Unit) { onContentHeight(Bar.DP) }
            val most = if (inBox) Dp.Unspecified else Bar.most(Store.layout.barFor(id)).dp
            Box(hold.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(Modifier.heightIn(max = most).fillMaxSize()) { Bar.Show(id, style, inBox, still) }
            }
            return
        }
        // The small ones: drawn to fill whatever size they are given.
        if (key in Panels.BUTTONS) {
            LaunchedEffect(Unit) { onContentHeight(Panels.startHeight(key) - 24) }
            Box(hold.fillMaxSize()) { SmallOne(key, id, style, inBox, still) }
            return
        }
        // Quick dial keeps the size it is given and fits its people to it; its own height is worked out, for fitting it
        // when it is put on. An apps and folders box shares out the room it is given between its rows.
        if (key == Panels.ROWS || key == Panels.APPS || key == Panels.DIAL) {
            val natural =
                when (key) {
                    Panels.ROWS -> shelfDp().toInt() - 16
                    Panels.APPS -> AppsBox.naturalFor(id)
                    else -> Dial.naturalFor(id) - 16
                }
            LaunchedEffect(natural) { onContentHeight(natural) }
            Panel(hold.fillMaxSize(), style, inBox, if (key == Panels.ROWS) 0.dp else 12.dp) {
                when (key) {
                    Panels.ROWS -> RowsView.Rows()
                    Panels.APPS -> AppsBox.Panel(id)
                    else -> Dial.Panel(context, id, fit = true)
                }
            }
            return
        }
        var minute by remember { mutableIntStateOf(0) }
        // On the minute, while the home screen is what shows. The weather is asked for each quarter of an hour, and on
        // coming back after as long.
        val page = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(key, page) {
            if (key == Panels.WEATHER) restore(context)
            var asked = -QUARTER_MS
            page.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (key == Panels.WEATHER && SystemClock.elapsedRealtime() - asked >= QUARTER_MS) {
                        asked = SystemClock.elapsedRealtime()
                        withContext(Dispatchers.IO) { refresh(context) }
                    }
                    delay(60_000L - System.currentTimeMillis() % 60_000L)
                    minute++
                }
            }
        }
        val now = remember(minute, Nav.resumes) { Date() }
        // Read again at once when the phone's calendar changes or a calendar is switched on or off, as well as every 15
        // minutes.
        LaunchedEffect(key) { if (key == Panels.DIARY) Feed.watchCalendar(context) }
        val events by
            produceState(
                emptyList<Feed.Found>(),
                key,
                Nav.resumes,
                minute / 15,
                Feed.calendarChanges,
                Phone.hiddenCalendars,
                Phone.shownCalendars,
            ) {
                if (key == Panels.DIARY)
                    value = withContext(Dispatchers.IO) { Feed.nextEvents(context, 60, days = 7) }.filter { !it.over }
            }
        if (key == Panels.DIARY) {
            LaunchedEffect(Unit) { onContentHeight(84) }
            Panel(hold.fillMaxSize(), style, inBox) {
                BoxWithConstraints(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (way == 0) Week.Strip(events, context, maxWidth.value, maxHeight.value)
                    else DiaryLines(events, context)
                }
            }
            return
        }
        val density = LocalDensity.current
        val wide = widthDp - if (inBox) 0f else 24f
        Panel(hold.fillMaxSize(), style, inBox) {
            // Made smaller to fit when the panel is shorter than what it shows, never cut off, and always to its whole
            // width; bigger when it is taller. The time is as big as its width allows already.
            androidx.compose.ui.layout.Layout(
                measurePolicy =
                    Shares.Whole(
                        when (key) {
                            Panels.TIME -> 1f
                            Panels.COUNTDOWN -> 2.4f
                            Panels.PLAYING -> if (Media.controller == null || Media.title.isEmpty()) 2f else 1.3f
                            else -> 1.3f
                        }
                    ),
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(
                        Modifier.onSizeChanged {
                                onContentHeight(with(density) { it.height.toDp().value.roundToInt() })
                            }
                            .padding(vertical = if (inBox) 0.dp else 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Body(key, wide, inBox && wide < 240f, now, minute, context, way)
                    }
                },
            )
        }
    }

    /** A person, a reading, the battery or a button: everything in it as big as its place allows. */
    @Composable
    private fun SmallOne(key: String, id: Int, style: PanelStyle, inBox: Boolean, still: Boolean) {
        val context = LocalContext.current
        if (People.idOf(key) != null) {
            val who = People.who(key)
            val scope = rememberCoroutineScope()
            // Its corners are the photo's; the box behind that has the usual ones.
            Box(
                with(Styles) { Modifier.fillMaxSize().dressed(style.copy(shape = 0), Wear.SMALL, inBox) }
                    .then(
                        if (still) Modifier
                        else Modifier.cardTap("Call " + Panels.name(key)) { People.tapped(context, who, scope) }
                    )
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Styles.Inked(style, Wear.SMALL, inBox) { People.Face(who, style) }
            }
            return
        }
        val reading = Health.kind(Panels.reading(key))
        if (reading != null) {
            Box(
                with(Styles) { Modifier.fillMaxSize().dressed(style, Wear.SMALL, inBox) }.padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Styles.Inked(style, Wear.SMALL, inBox) { Reading(reading, style, !still) }
            }
            return
        }
        // Listening as the phone is opened shows on the Voice button itself; a tap then stops it.
        val hears = key == Voice.KEY && Voice.waitingFor
        val docked = Store.layout.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE }
        // The torch is filled in while it is lit, in white when it is yellow already.
        val lights = if (style.fill == Paint.YELLOW || style.fill == Paint.ALL[0].first) 0xFFFFFFFF else Paint.YELLOW
        val worn = if (Functions.lit(key)) style.copy(fill = lights, solid = 100, ink = 0L, text = 0L) else style
        val waiting = Functions.waiting(key)
        Box(
            with(Styles) {
                    Modifier.fillMaxSize()
                        .dressed(worn, Wear.SMALL, inBox)
                        .then(if (hears) Modifier.blinking(worn) else Modifier)
                }
                .then(
                    if (still) Modifier
                    else
                        Modifier.cardTap(
                            if (hears) "Stop listening"
                            else Panels.name(key) + if (waiting > 0) ", $waiting new" else ""
                        ) {
                            if (hears) Voice.stop() else press(context, key)
                        }
                )
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Styles.Inked(worn, Wear.SMALL, inBox) {
                if (key == Panels.BATTERY) Styles.BatteryFace(style)
                else
                    Styles.ButtonFace(
                        style.sign.ifEmpty { Functions.iconOf(key) },
                        if (hears) "Listening" else Panels.name(key),
                        worn,
                        if (docked) Store.layout.dockWords() else emptyList(),
                    )
            }
        }
        // Missed calls, messages: a circle in its corner, bigger on a bigger button.
        if (waiting > 0) {
            val tall = Store.layout.widgets.firstOrNull { it.widgetId == id }?.heightDp ?: 72
            Box(Modifier.fillMaxSize()) {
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
    }

    /** Only the sign of small one [key], [size] big: for a picture of where it is, or on a bar. */
    @Composable
    fun Sign(key: String, s: PanelStyle, size: Dp) {
        val k = Health.kind(Panels.reading(key))
        val chosen = Paint.of(s.ink)
        when {
            k?.key == "steps" -> WeatherPics.Footprints(size, chosen ?: Styles.signOr(k.colour))
            k != null -> KueSettings.Icon(k.icon, size, chosen ?: Styles.signOr(k.colour), 2.2f, filled = k.filled)
            key == Panels.BATTERY -> Styles.BatterySign(s, size)
            People.idOf(key) != null -> KueSettings.Icon(PhoneIcons.CONTACT, size, Pen.sign, 2f)
            else -> KueSettings.Icon(s.sign.ifEmpty { Functions.iconOf(key) }, size, chosen ?: Pen.sign, 2f)
        }
    }

    /** Health reading [kind]'s own page, or first the yes to read it. */
    internal fun openReading(context: Context, kind: String) {
        if (!healthOk && Steps.available(context)) Host.askSteps() else Health.show(context, kind)
    }

    /** Does what button [key] is for. */
    internal fun press(context: Context, key: String) {
        when (key) {
            Panels.SEARCH -> {
                Drawer.searchFirst = true
                Drawer.webFirst = true
                Nav.drawer = true
            }
            Panels.CAMERA -> openCamera(context)
            Panels.SETTINGS -> Nav.sheet = Sheet.SettingsPick
            Panels.BATTERY -> openBattery(context)
            else -> Functions.go(context, key)
        }
    }

    /** A box, rounded, a hair of light along its top; [inBox], the box is the one round it. */
    @Composable
    private fun Panel(
        modifier: Modifier = Modifier,
        style: PanelStyle = PanelStyle(),
        inBox: Boolean = false,
        side: Dp = 12.dp,
        content: @Composable () -> Unit,
    ) {
        val bare = inBox && !style.boxed(Wear.BOX, true)
        Box(
            with(Styles) { modifier.fillMaxWidth().dressed(style, Wear.BOX, inBox) }
                .padding(
                    horizontal = if (bare) 0.dp else side,
                    vertical = if (bare) 0.dp else if (side.value > 0f) 8.dp else 2.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Styles.Inked(style, Wear.BOX, inBox, content)
        }
    }

    /** A thin upright line between two parts of a panel, faded at both ends. */
    @Composable
    internal fun Upright(modifier: Modifier = Modifier) {
        val line = Pen.line
        Box(
            modifier
                .padding(vertical = 4.dp)
                .width(1.dp)
                .fillMaxHeight()
                .background(Brush.verticalGradient(listOf(Color.Transparent, line, line, Color.Transparent)))
        )
    }

    /** Read again: a circular arrow. */
    private const val REFRESH = "M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 4.5v4.5H15"

    /** A weather heading icon, drawn in lines like the agenda's calendar: a sun behind a cloud. */
    private const val WEATHER =
        "M8 3.5v1.5M3.2 8.3h1.5M4.6 4.9l1.06 1.06M11.4 4.9l-1.06 1.06M5.4 10.9a3 3 0 0 1 5.2-3.2M8 20h9.5a3.5 3.5 0 0 0 .3-6.99A5 5 0 0 0 8.4 13.6 3.2 3.2 0 0 0 8 20z"

    /** The size of the card's app icons; the home pages use it too, so every icon on home is one size. */
    val iconDp: Int
        get() = Phone.iconDp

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

    /**
     * A part of the card that does something when tapped. A press held past the hold time is the card's own hold (its
     * menu, or a drag), so it does nothing here: otherwise letting go of a hold would also open the clock or weather.
     */
    internal fun Modifier.cardTap(label: String, action: () -> Unit): Modifier = semantics {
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

    /** A map pin, in lines. */
    private const val PIN =
        "M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11zM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"

    /** The day an event falls on (an all-day one is stored at midnight UTC, so it is read in UTC). */
    private fun dayOf(e: Feed.Found): LocalDate =
        Instant.ofEpochMilli(e.begin).atZone(if (e.allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()

    /**
     * The weather at the top of the card: the place (tap for places, swipe the panel sideways between them), Details,
     * and five days across. A tap on a day opens the full forecast. The appointments are under the date.
     */
    @Composable
    private fun WeatherAcross() {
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
        Column(Modifier.fillMaxWidth().then(swipe)) {
            // The place the weather is for, where "Diary" was; a dot for each place when there are several. The place
            // takes all the room the refresh and Details leave.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(PIN, 22.dp, Pen.words, 2f)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        w?.place
                            ?: if (Phone.weatherPlace.isEmpty()) "Here" else Phone.weatherPlace.substringBefore('|'),
                        color = Pen.words,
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
                                        .background(if (i == at) Pen.sign else Pen.soft.copy(alpha = 0.5f))
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    "Details ›",
                    color = Pen.cue,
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
                            color = if (i == 0) Pen.sign else Pen.soft,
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
                                    color = Pen.words,
                                    fontSize = 15.sp,
                                    fontFamily = K.Poppins,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    Math.round(wd.low).toString() + "°",
                                    color = Pen.soft,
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
    private fun DiaryLines(events: List<Feed.Found>, context: Context) {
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
        val rest = (if (list.size >= 2) list.drop(2) + after else after.drop(1)).take(6)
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
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Pen.cue))
                Spacer(Modifier.width(10.dp))
                AsManyAsFit(2, Modifier.weight(1f)) {
                    Text(
                        line1,
                        color = Pen.words,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        line2,
                        color = Pen.soft,
                        fontSize = 13.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    for (e in rest) Text(
                        later(e),
                        color = Pen.soft,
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
                KueSettings.Icon(REFRESH, 20.dp, Pen.soft, 2f)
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
            Words(if (Clocks.full) h.time.take(2) else Clocks.of(h.time), 12, Pen.soft)
            WeatherPics.Pic(describe(h.code, h.day).second, 18.dp)
            Words(Math.round(h.temp).toString() + "°", 13, Pen.words, bold = true)
            if (detail) Words(h.rain.toString() + "%", 12, if (h.rain >= 50) Pen.cue else Pen.soft)
            if (detail && h.wind >= 0)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words(Math.round(h.wind).toString(), 12, Pen.soft)
                    Box(Modifier.rotate(h.windFrom + 180f)) { KueSettings.Icon(PhoneIcons.UP, 10.dp, Pen.soft, 2.4f) }
                }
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
            Words("Swipe the weather sideways to move between these.", 13, K.Soft)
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
