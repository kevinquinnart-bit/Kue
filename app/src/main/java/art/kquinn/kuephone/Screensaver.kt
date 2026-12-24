// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.BatteryManager
import android.provider.Settings
import android.service.dreams.DreamService
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The clock shown on a resting phone. Android starts it, as its screen saver, on a phone left alone while it charges.
 * [size]: 0 large, 1 larger, 2 the hours over the minutes; [colour] one of [Styles.COLOURS].
 */
data class Saver(
    val size: Int = 1,
    val colour: Int = 2,
    val date: Boolean = true,
    val alarm: Boolean = true,
    val battery: Boolean = false,
    val dim: Boolean = true,
)

object Screensaver {
    val SIZES = listOf("Large", "Larger", "Two lines")

    private fun prefs(context: Context) = context.getSharedPreferences("screensaver", Context.MODE_PRIVATE)

    fun read(context: Context): Saver =
        prefs(context).let { p ->
            Saver(
                p.getInt("size", 1).coerceIn(0, SIZES.size - 1),
                p.getInt("colour", 2).coerceIn(0, Styles.COLOURS.size - 1),
                p.getBoolean("date", true),
                p.getBoolean("alarm", true),
                p.getBoolean("battery", false),
                p.getBoolean("dim", true),
            )
        }

    fun keep(context: Context, s: Saver) =
        prefs(context)
            .edit()
            .putInt("size", s.size)
            .putInt("colour", s.colour)
            .putBoolean("date", s.date)
            .putBoolean("alarm", s.alarm)
            .putBoolean("battery", s.battery)
            .putBoolean("dim", s.dim)
            .apply()

    /** Whether the phone's screen saver is this one; null when the phone won't say. */
    fun chosen(context: Context): Boolean? = runCatching {
        Settings.Secure.getString(context.contentResolver, "screensaver_components")
            ?.contains(context.packageName + "/")
    }
        .getOrNull()

    /** The phone's own screen saver settings, or its display settings when it keeps none. */
    fun phoneSettings(context: Context) {
        for (act in
            listOf(
                Settings.ACTION_DREAM_SETTINGS,
                Settings.ACTION_DISPLAY_SETTINGS,
            )) {
            if (runCatching { context.startActivity(Intent(act).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
                return
        }
        Ui.say("This phone has no screen saver settings")
    }

    /** What it looks like, seen as it is changed, and the way to switch it on. */
    @Composable
    fun Choose() {
        val context = LocalContext.current
        var s by remember { mutableStateOf(read(context)) }
        var full by remember { mutableStateOf(false) }
        val on = remember(Nav.resumes) { chosen(context) }
        fun set(n: Saver) {
            s = n
            keep(context, n)
        }
        Sheets.Frame("Screensaver", { Sheets.Emblem(KueSettings.Icons.SLEEP) }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Box(
                    Modifier.width(132.dp)
                        .height(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(1.dp, K.Edge, RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClickLabel = "Full screen") { full = true }
                ) {
                    AndroidView(
                        factory = { RestClock(it) },
                        update = { it.saver = s },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Sheets.LinkRow(
                if (on == true) "Switched on" else "Switch on",
                picture = {
                    KueSettings.Icon(
                        if (on == true) KueSettings.Icons.TICK else KueSettings.Icons.OPEN,
                        24.dp,
                        K.Accent,
                    )
                },
            ) {
                phoneSettings(context)
            }
            Words(
                if (on == true) "Shows while the phone is charging."
                else "Choose KuePhone clock. It shows while the phone is charging.",
                13,
                K.Soft,
            )
            Styles.Chips(SIZES, s.size) { set(s.copy(size = it)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Styles.COLOURS.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton, onClickLabel = Styles.colourName(i)) {
                                set(s.copy(colour = i))
                            }
                            .then(if (i == s.colour) Modifier.border(2.dp, K.Ink, CircleShape) else Modifier)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(c)
                    )
                }
            }
            KueSettings.Toggle("Date", "", s.date, K.look) { set(s.copy(date = it)) }
            KueSettings.Toggle("Next alarm", "", s.alarm, K.look) { set(s.copy(alarm = it)) }
            KueSettings.Toggle("Battery", "", s.battery, K.look) { set(s.copy(battery = it)) }
            KueSettings.Toggle("Dim the screen", "", s.dim, K.look) { set(s.copy(dim = it)) }
            Sheets.LinkRow(
                "See it full screen",
                picture = { KueSettings.Icon(KueSettings.Icons.PHONE, 24.dp, K.Accent) },
            ) {
                full = true
            }
        }
        if (full)
            Dialog(
                { full = false },
                DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            ) {
                AndroidView(
                    factory = { RestClock(it) },
                    update = { it.saver = s },
                    modifier =
                        Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Close") {
                            full = false
                        },
                )
            }
    }
}

/** Android's own hook for a screen saver; a touch wakes the phone. */
class KueDream : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val s = Screensaver.read(this)
        isInteractive = false
        isFullscreen = true
        isScreenBright = !s.dim
        setContentView(
            RestClock(this).also {
                it.saver = s
                it.setBackgroundColor(android.graphics.Color.BLACK)
            }
        )
    }
}

/**
 * The time, large, with the date, the next alarm and the battery under it. It moves a little each minute, to spare the
 * screen.
 */
class RestClock(context: Context) : View(context) {
    var saver = Saver()
        set(v) {
            if (field != v) {
                field = v
                look()
                invalidate()
            }
        }

    private val bold: Typeface = runCatching {
        resources.getFont(R.font.poppins_bold)
    }
        .getOrDefault(Typeface.DEFAULT_BOLD)
    private val plain: Typeface = runCatching {
        resources.getFont(R.font.poppins_regular)
    }
        .getOrDefault(Typeface.DEFAULT)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private var alarm: String? = null
    private var battery: String? = null
    private val next = Runnable {
        look()
        invalidate()
        again()
    }

    private fun again() {
        removeCallbacks(next)
        postDelayed(next, 60_000L - System.currentTimeMillis() % 60_000L + 20L)
    }

    private fun look() {
        Clocks.look(context)
        alarm = if (saver.alarm) KueCard.nextAlarmShort(context) else null
        battery =
            if (saver.battery)
                runCatching {
                    context
                        .getSystemService(BatteryManager::class.java)
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                }
                    .getOrNull()
                    ?.takeIf { it in 0..100 }
                    ?.let { "$it%" }
            else null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        look()
        again()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(next)
        super.onDetachedFromWindow()
    }

    private fun wide(t: String, size: Float, face: Typeface): Float {
        pen.typeface = face
        pen.textSize = size
        return pen.measureText(t)
    }

    /** The size at which [t] is [room] wide, never over [most]. */
    private fun fit(t: String, room: Float, most: Float, face: Typeface): Float =
        minOf(most, 100f * room / wide(t, 100f, face).coerceAtLeast(1f))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 1f || h < 1f) return
        val now = Date()
        val minute = System.currentTimeMillis() / 60_000L
        val main = Styles.COLOURS[saver.colour].toArgb()
        val soft = Color(0xFFB9C2D3).toArgb()
        val half = Clocks.half(now)
        val figures = Clocks.figures(now)
        val lines = if (saver.size == 2) figures.split(':') else listOf(figures)
        val room = w * if (saver.size == 0) 0.62f else 0.84f
        // "pm" stands small after the last figures, so the room is shared with it.
        val tail = 0.24f
        val last = lines.last()
        val withHalf = wide(last, 100f, bold) + if (half.isEmpty()) 0f else 6f + wide(half, 100f * tail, bold)
        val big =
            minOf(
                100f * room / maxOf(withHalf, lines.maxOf { wide(it, 100f, bold) }),
                h * if (saver.size == 2) 0.34f else 0.5f,
            )
        // Figures stand about 0.7 of their size tall; a line of them takes a little more.
        val line = big * 0.86f
        val date = if (saver.date) SimpleDateFormat("EEEE d MMMM", Locale.UK).format(now) else null
        val dateSize = date?.let { fit("Wednesday 30 September", room, h * 0.09f, plain) } ?: 0f
        val foot = listOfNotNull(alarm?.let { true to it }, battery?.let { false to it })
        val footSize =
            if (foot.isEmpty()) 0f else minOf(fit("Wednesday 30 September", w * 0.84f, h * 0.08f, plain), w * 0.075f)
        val gap = minOf(big * 0.3f, h * 0.06f)
        val tall =
            line * lines.size +
                (if (date != null) gap + dateSize else 0f) +
                if (foot.isNotEmpty()) gap + footSize * 1.2f else 0f
        // A slow wander over what is left, a new place each minute.
        val dx = (w - room) * 0.22f * Math.sin(minute * 0.7).toFloat()
        val dy = ((h - tall) * 0.3f).coerceIn(0f, h * 0.1f) * Math.sin(minute * 0.43).toFloat()
        val middle = w / 2 + dx
        var y = (h - tall) / 2 + dy
        pen.style = Paint.Style.FILL
        for ((i, t) in lines.withIndex()) {
            val end = i == lines.size - 1 && half.isNotEmpty()
            val own = wide(t, big, bold)
            val more = if (half.isEmpty()) 0f else big * 0.06f + wide(half, big * tail, bold)
            // The hours stand over the minutes, not over "pm" as well.
            val all = own + more
            val base = y + line * 0.5f + big * 0.35f
            pen.typeface = bold
            pen.color = main
            pen.textAlign = Paint.Align.LEFT
            pen.textSize = big
            canvas.drawText(t, middle - all / 2, base, pen)
            if (end) {
                pen.textSize = big * tail
                canvas.drawText(half, middle - all / 2 + own + big * 0.06f, base, pen)
            }
            y += line
        }
        if (date != null) {
            y += gap + dateSize
            pen.typeface = plain
            pen.color = soft
            pen.textSize = dateSize
            pen.textAlign = Paint.Align.CENTER
            canvas.drawText(date, middle, y - dateSize * 0.15f, pen)
        }
        if (foot.isNotEmpty()) {
            y += gap + footSize * 1.2f
            val icon = footSize * 1.15f
            fun long(p: Pair<Boolean, String>) =
                (if (p.first) icon + footSize * 0.35f else 0f) + wide(p.second, footSize, plain)
            val between = footSize * 1.4f
            var x = middle - (foot.sumOf { long(it).toDouble() }.toFloat() + between * (foot.size - 1)) / 2
            for (p in foot) {
                val next = x + long(p) + between
                if (p.first) {
                    bell(canvas, x, y - footSize * 0.9f, icon, soft)
                    x += icon + footSize * 0.35f
                }
                pen.typeface = plain
                pen.color = soft
                pen.textSize = footSize
                pen.textAlign = Paint.Align.LEFT
                canvas.drawText(p.second, x, y - footSize * 0.1f, pen)
                x = next
            }
        }
    }

    /** A small alarm clock, [s] across, from [x] and [y]. */
    private fun bell(canvas: Canvas, x: Float, y: Float, s: Float, colour: Int) {
        val line =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = s * 0.09f
                color = colour
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        val u = s / 24f
        canvas.drawCircle(x + 12 * u, y + 13 * u, 7.5f * u, line)
        val p = Path()
        fun go(vararg at: Float) {
            p.moveTo(x + at[0] * u, y + at[1] * u)
            for (i in 2 until at.size step 2) p.lineTo(x + at[i] * u, y + at[i + 1] * u)
        }
        go(12f, 9f, 12f, 13.2f, 14.8f, 15f)
        go(3f, 6.5f, 6.5f, 3.5f)
        go(21f, 6.5f, 17.5f, 3.5f)
        canvas.drawPath(p, line)
    }
}
