// v2026.12.30
package art.kquinn.kuediary

import android.content.Context
import android.os.SystemClock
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The diary as a book: its leather, whose name is on it, the hand it is written in, and whether it is shut. */
object Book {
    /**
     * A leather: the [dye] its grain is drawn in, the [lace] that ties it and the [thread] it is sewn with. [pale]: how
     * far its grain is lifted towards the dye itself, for a colour that would be muddy in the deep grain of the others.
     */
    class Leather(val name: String, val dye: Color, val lace: Color, val thread: Color, val pale: Float = 0f)

    val LEATHERS =
        listOf(
            Leather("Tan", Color(0xFFC47A42), Color(0xFF53301C), Color(0xFFF0D9B5)),
            Leather("Oxblood", Color(0xFFA33538), Color(0xFFB98B5E), Color(0xFFE3C39C)),
            Leather("Bottle green", Color(0xFF357A59), Color(0xFFB98B5E), Color(0xFFD9CDA4)),
            Leather("Navy", Color(0xFF3D5D9B), Color(0xFFB98B5E), Color(0xFFD5DCEA)),
            Leather("Black", Color(0xFF55504D), Color(0xFF9C6B43), Color(0xFFCFC4B8)),
            Leather("Pink", Color(0xFFFF9CC0), Color(0xFFF6E6DF), Color(0xFFFFF4F1), pale = 0.56f),
            Leather("Red", Color(0xFFE3142C), Color(0xFFF3E3D3), Color(0xFFFFE9E2), pale = 0.42f),
        )

    /** The themes, named and ordered as in KuePhone. */
    val THEMES = listOf("Dark", "Light", "Same as the phone")

    /** Out of sight this long, the book has been put down, and is found shut. */
    private const val PUT_DOWN = 2 * 60_000L

    /** Opens from its cover. */
    var covered by mutableStateOf(true)
        private set

    var leather by mutableIntStateOf(0)
        private set

    /** The person's name or initials, stamped on the cover; empty for none. */
    var name by mutableStateOf("")
        private set

    /** The most letters there is room for in it. */
    const val LONGEST = 40

    /** Not asked for a name yet: the front page asks once. */
    var askName by mutableStateOf(false)
        private set

    /** Which of [THEMES]. */
    var theme by mutableIntStateOf(0)
        private set

    /** Whether the phone itself is on its light theme. */
    var phoneLight by mutableStateOf(false)

    val light: Boolean
        get() = theme == 1 || (theme == 2 && phoneLight)

    /** What the person writes is in handwriting. */
    var hand by mutableStateOf(false)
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
        name = p.getString("name", "").orEmpty()
        askName = !p.contains("name")
        theme = p.getInt("theme", 0).coerceIn(THEMES.indices)
        hand = p.getBoolean("hand", false)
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

    /** The name for the cover; empty for none, and then it isn't asked for again. */
    fun chooseName(to: String) {
        name = to.take(LONGEST)
        askName = false
        prefs().edit().putString("name", name).apply()
    }

    fun chooseTheme(to: Int) {
        theme = to.coerceIn(THEMES.indices)
        prefs().edit().putInt("theme", theme).apply()
    }

    fun chooseHand(on: Boolean) {
        hand = on
        prefs().edit().putBoolean("hand", on).apply()
    }

    /** Shut from inside, so the cover is seen to turn back over and tie itself. */
    var closing = false
        private set

    fun close() {
        closing = true
        shut = covered
    }

    /** Opened from its cover. */
    fun open() {
        closing = false
        shut = false
        if (opened < HINTS) {
            opened++
            prefs().edit().putInt("opened", opened).apply()
        }
    }

    /** Opened from its icon or from KuePhone: always by its cover. */
    fun opening() {
        closing = false
        shut = covered
    }

    /** Handed something to put in, such as an invite: straight to it. */
    fun straightIn() {
        closing = false
        shut = false
        leftAt = 0L
    }

    fun leaving() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun back() {
        if (covered && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > PUT_DOWN) shut = true
        leftAt = 0L
    }

    private val Hand = FontFamily(Font(R.font.kalam, FontWeight.Normal))

    /** From one ruled line to the next. */
    val LINE: TextUnit = 32.sp

    /** The person's own words. Every line is as tall as the ruling, whatever is on it. */
    val written: TextStyle
        get() =
            TextStyle(
                color = K.Pen,
                fontSize = if (hand) 20.sp else 17.sp,
                fontFamily = if (hand) Hand else K.Poppins,
                lineHeight = LINE,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )
}

/** Words the person wrote, shown again. */
@Composable
internal fun Written(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = Book.written)
}
