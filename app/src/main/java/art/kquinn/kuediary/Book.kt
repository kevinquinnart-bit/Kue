// v2026.12.27
package art.kquinn.kuediary

import android.content.Context
import android.os.SystemClock
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The diary as a book: its leather, its pages, the hand it is written in, and whether it is shut. */
object Book {
    /** A leather: the [dye] its grain is drawn in, the [lace] that ties it and the [thread] it is sewn with. */
    class Leather(val name: String, val dye: Color, val lace: Color, val thread: Color)

    val LEATHERS =
        listOf(
            Leather("Tan", Color(0xFFC47A42), Color(0xFF53301C), Color(0xFFF0D9B5)),
            Leather("Oxblood", Color(0xFFA33538), Color(0xFFB98B5E), Color(0xFFE3C39C)),
            Leather("Bottle green", Color(0xFF357A59), Color(0xFFB98B5E), Color(0xFFD9CDA4)),
            Leather("Navy", Color(0xFF3D5D9B), Color(0xFFB98B5E), Color(0xFFD5DCEA)),
            Leather("Black", Color(0xFF55504D), Color(0xFF9C6B43), Color(0xFFCFC4B8)),
        )

    /** Out of sight this long, the book has been put down, and is found shut. */
    private const val PUT_DOWN = 2 * 60_000L

    /** Opens from its cover. */
    var covered by mutableStateOf(true)
        private set

    var leather by mutableIntStateOf(0)
        private set

    /** Dark pages in place of white ones. */
    var night by mutableStateOf(false)
        private set

    /** What the person writes is in handwriting. */
    var hand by mutableStateOf(true)
        private set

    /** Shut now: only the cover shows. */
    var shut by mutableStateOf(false)
        private set

    /** How often it has been opened from the cover, up to [HINTS]: how to is said the first few times. */
    var opened by mutableIntStateOf(0)
        private set

    const val HINTS = 3

    private var started = false
    private var leftAt = 0L
    private lateinit var app: Context

    private fun prefs() = app.getSharedPreferences("kue-book", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        val p = prefs()
        covered = p.getBoolean("covered", true)
        leather = p.getInt("leather", 0).coerceIn(LEATHERS.indices)
        night = p.getBoolean("night", false)
        hand = p.getBoolean("hand", true)
        opened = p.getInt("opened", 0)
        shut = covered
    }

    fun chooseCovered(on: Boolean) {
        covered = on
        prefs().edit().putBoolean("covered", on).apply()
    }

    fun chooseLeather(to: Int) {
        leather = to.coerceIn(LEATHERS.indices)
        prefs().edit().putInt("leather", leather).apply()
    }

    fun chooseNight(on: Boolean) {
        night = on
        prefs().edit().putBoolean("night", on).apply()
    }

    fun chooseHand(on: Boolean) {
        hand = on
        prefs().edit().putBoolean("hand", on).apply()
    }

    /** Opened from its cover. */
    fun open() {
        shut = false
        if (opened < HINTS) {
            opened++
            prefs().edit().putInt("opened", opened).apply()
        }
    }

    /** Asked for one thing from outside, such as an invite: straight to it. */
    fun straightIn() {
        shut = false
    }

    fun leaving() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun back() {
        if (covered && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > PUT_DOWN) shut = true
        leftAt = 0L
    }

    /** What is printed on the page: dates and questions. */
    val Printed =
        FontFamily(
            Font(R.font.vollkorn_regular, FontWeight.Normal),
            Font(R.font.vollkorn_bold, FontWeight.Bold),
            Font(R.font.vollkorn_bold, FontWeight.SemiBold),
        )
    private val Hand = FontFamily(Font(R.font.kalam, FontWeight.Normal))

    /** From one ruled line to the next. */
    val LINE: TextUnit = 32.sp

    /** The person's own words. Every line is as tall as the ruling, whatever is on it. */
    val written: TextStyle
        get() =
            TextStyle(
                color = K.Pen,
                fontSize = if (hand) 20.sp else 17.sp,
                fontFamily = if (hand) Hand else Printed,
                fontFeatureSettings = if (hand) null else "lnum",
                lineHeight = LINE,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
}

/** Words printed on the page: dates, questions, and what the app says in the book. */
@Composable
internal fun Print(
    text: String,
    size: Int = 17,
    colour: Color = K.Ink,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    centre: Boolean = false,
) {
    Text(
        text,
        color = colour,
        fontSize = size.sp,
        fontFamily = Book.Printed,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = (size * 1.35f).sp,
        textAlign = if (centre) TextAlign.Center else null,
        modifier = modifier,
        // Figures as tall as capitals: this face's own small ones have a 1 that reads as an I.
        style = LocalTextStyle.current.copy(fontFeatureSettings = "lnum"),
    )
}

/** Words the person wrote, shown again. */
@Composable
internal fun Written(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = Book.written)
}
