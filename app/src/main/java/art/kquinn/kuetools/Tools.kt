// v2026.12.31
package art.kquinn.kuetools

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One tool on the front page. [also]: other words someone might look for it by. */
data class Tool(val key: String, val name: String, val line: String, val icon: String, val also: String = "")

/** The tools, and what KueTools keeps: settings, the calculator's past sums, the level's zero. */
object Tools {
    /** The front page, one group after another. */
    val groups =
        listOf(
            "Sums" to
                listOf(
                    Tool("calc", "Calculator", "Sums, with what came before", ToolIcons.CALC, "add maths"),
                    Tool("sums", "Everyday sums", "Split a bill, better buy, VAT, paint", ToolIcons.SUMS, "tip percent fuel trip hang pictures drip tap cheaper price discount"),
                    Tool("convert", "Converter", "Units, money, cooking and more", ToolIcons.CONVERT, "currency euros dollars cups grams oven miles kilometres stone pounds data pressure mpg"),
                    Tool("dates", "Dates", "Days between, ages, so long from now", ToolIcons.DATES, "age born birthday weeks calendar"),
                ),
            "Measure" to
                listOf(
                    Tool("level", "Spirit level", "Flat on its back, or on an edge", ToolIcons.LEVEL, "bubble angle straight"),
                    Tool("ruler", "Ruler", "Centimetres and inches on the screen", ToolIcons.RULER, "length inch"),
                    Tool("tall", "How tall?", "Trees, houses and ceilings", ToolIcons.TALL, "height distance far measure"),
                    Tool("speed", "Speed", "How fast, how far, how high", ToolIcons.SPEED, "speedometer mph altitude gps distance"),
                    Tool("compass", "Compass", "Which way you are facing", ToolIcons.COMPASS, "north direction"),
                    Tool("light", "Light meter", "Enough to read by, or for a plant", ToolIcons.LIGHT, "lux bright"),
                    Tool("shake", "Shake and spin", "Washing machines and engines", ToolIcons.SHAKE, "vibration rpm seismometer"),
                ),
            "Listen" to
                listOf(
                    Tool("sound", "Sound meter", "How loud it is around you", ToolIcons.SOUND, "decibel noise db"),
                    Tool("chirp", "Chirp finder", "Which alarm is chirping", ToolIcons.CHIRP, "smoke alarm battery beep"),
                    Tool("hum", "What's that noise?", "A hum's note, and what makes it", ToolIcons.HUM, "frequency hertz buzz"),
                    Tool("tuner", "Tuner", "Guitar, ukulele, violin and more", ToolIcons.TUNER, "music pitch note string"),
                    Tool("beat", "Metronome", "A steady beat", ToolIcons.BEAT, "music bpm tempo"),
                ),
            "Look" to
                listOf(
                    Tool("torch", "Torch", "The camera light, or the screen", ToolIcons.TORCH, "flashlight sos"),
                    Tool("magnify", "Magnifier", "Small print made big, and read out", ToolIcons.MAGNIFY, "zoom glass read text"),
                    Tool("codes", "Codes", "Read a QR code safely, or make one", ToolIcons.CODES, "qr barcode scan wifi guest"),
                    Tool("metal", "Metal finder", "Screws, nails and studs in a wall", ToolIcons.METAL, "stud detector magnet"),
                ),
            "Everyday" to
                listOf(
                    Tool("timer", "Timers", "As many as you like at once", ToolIcons.TIMER, "countdown egg alarm"),
                    Tool("watch", "Stopwatch", "With laps", ToolIcons.WATCH, "time lap race"),
                    Tool("count", "Counter", "One more, one more", ToolIcons.COUNT, "tally clicker"),
                    Tool("decide", "Decide for me", "Coin, dice, a name from a hat, teams", ToolIcons.DICE, "random toss roll pick choose"),
                    Tool("wifi", "Wi-Fi walk", "Find the weak rooms", ToolIcons.WIFI, "wifi signal internet router dead spot"),
                    Tool("check", "Phone check", "Before you buy or sell one", ToolIcons.CHECK, "test battery screen second hand"),
                ),
        )

    val all = groups.flatMap { it.second }

    /** The tools with every word of [typed] in their names or what they do. */
    fun find(typed: String): List<Tool> {
        val words = typed.lowercase().split(' ').filter { it.isNotEmpty() }
        return all.filter { t -> (t.name + " " + t.line + " " + t.also).lowercase().let { w -> words.all { it in w } } }
    }

    /** The last few used, the latest first. */
    var used by mutableStateOf<List<String>>(emptyList())
        private set

    fun use(key: String) {
        used = (listOf(key) + used.filter { it != key }).take(4)
        keep("used", used.joinToString(" "))
    }

    /** Small things a tool keeps for the next time. */
    fun kept(name: String, start: String): String = prefs().getString("kept:$name", start) ?: start

    fun keep(name: String, v: String) = prefs().edit().putString("kept:$name", v).apply()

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
        used = kept("used", "").split(' ').filter { k -> all.any { it.key == k } }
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
