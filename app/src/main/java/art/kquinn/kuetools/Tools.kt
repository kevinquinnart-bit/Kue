// v2026.12.24
package art.kquinn.kuetools

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One tool on the front page. */
data class Tool(val key: String, val name: String, val line: String, val icon: String)

/** The tools, and what KueTools keeps: settings, the calculator's past sums, the level's zero. */
object Tools {
    val all =
        listOf(
            Tool("calc", "Calculator", "Sums, with what came before", ToolIcons.CALC),
            Tool("level", "Spirit level", "Flat on its back, or on an edge", ToolIcons.LEVEL),
            Tool("sound", "Sound meter", "How loud it is around you", ToolIcons.SOUND),
            Tool("compass", "Compass", "Which way you are facing", ToolIcons.COMPASS),
            Tool("torch", "Torch", "The camera light, or the screen", ToolIcons.TORCH),
            Tool("convert", "Converter", "Length, weight, temperature and more", ToolIcons.CONVERT),
            Tool("ruler", "Ruler", "Centimetres and inches on the screen", ToolIcons.RULER),
        )

    var told by mutableStateOf("")

    /** Whole-app switch, on to start: the screen stays on while a tool is open. */
    var awake by mutableStateOf(true)
        private set

    /** The sound meter's adjustment in decibels (phones' microphones differ). */
    var soundAdjust by mutableStateOf(0)
        private set

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
        val p = prefs()
        awake = p.getBoolean("awake", true)
        soundAdjust = p.getInt("soundAdjust", 0)
    }

    fun prefs() = app.getSharedPreferences("tools", Context.MODE_PRIVATE)

    fun chooseAwake(on: Boolean) {
        awake = on
        prefs().edit().putBoolean("awake", on).apply()
    }

    fun chooseSoundAdjust(db: Int) {
        soundAdjust = db
        prefs().edit().putInt("soundAdjust", db).apply()
    }

    // The calculator's past sums, newest first, the last 30.
    fun history(): List<String> = prefs().getString("history", "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun remember(line: String) =
        prefs().edit().putString("history", (listOf(line) + history()).take(30).joinToString("\n")).apply()

    fun forgetHistory() = prefs().edit().remove("history").apply()

    // The spirit level's zero: flat left-right, flat front-back, on an edge.
    fun zero(name: String): Float = prefs().getFloat("zero:$name", 0f)

    fun setZero(name: String, v: Float) = prefs().edit().putFloat("zero:$name", v).apply()
}
