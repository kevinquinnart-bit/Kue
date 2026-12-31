// v2026.12.31
package art.kquinn.kuesounds

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Headphones made to sound as they should: each pair's own faults, as measured, evened out under whatever else is set. */
object Phones {
    /** A pair in the list: its name, who measured it, and where its figures are. */
    data class Pair(val name: String, val by: String, val path: String)

    /** What evens a pair out: the level at each of the ten bands, and how far the whole is turned down to leave room. */
    data class Curve(val name: String, val levels: List<Float>, val preamp: Float)

    private const val LIST = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/"

    // Reading the list and the figures: plain Kotlin

    /** Those whose measuring is trusted most come first when a pair was measured by several. */
    private val BEST = listOf("oratory1990", "crinacle", "Rtings", "Innerfidelity")

    fun parse(index: String): List<Pair> =
        Regex("(?m)^- \\[(.+?)\\]\\(\\./(.+)\\) by (.+?)(?: on .*)?$").findAll(index).map { Pair(it.groupValues[1], it.groupValues[3].trim(), it.groupValues[2]) }.toList()

    private fun plain(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    /** The pairs with every word of [words] in their name, the best measured of each once. */
    fun find(all: List<Pair>, words: String, most: Int = 40): List<Pair> {
        val w = plain(words).split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty()) return emptyList()
        fun rank(p: Pair) = BEST.indexOf(p.by).let { if (it < 0) BEST.size else it }
        return all.filter { p -> plain(p.name).let { n -> w.all { it in n } } }.sortedWith(compareBy({ rank(it) })).distinctBy { plain(it.name) }.sortedBy { it.name.length }.take(most)
    }

    /** The pairs most like what a Bluetooth pair calls itself ("WH-1000XM4", "Kevin's AirPods Pro"). */
    fun like(all: List<Pair>, device: String): List<Pair> {
        val own = plain(device.replace(Regex("(?i)^.*['\u2019]s\\s+"), "")).split(' ').filter { it.length > 1 && it !in PLAIN }
        if (own.isEmpty()) return emptyList()
        // Every word, then without the maker, whose name may not be in it.
        return find(all, own.joinToString(" "), 6)
    }

    private val PLAIN = setOf("le", "the", "headphones", "headset", "earbuds", "bluetooth", "stereo", "audio")

    fun curve(name: String, text: String): Curve? {
        val levels = MutableList(10) { 0f }
        var n = 0
        for (m in Regex("Fc (\\d+) Hz Gain (-?[\\d.]+) dB").findAll(text)) {
            val hz = m.groupValues[1].toInt()
            val i = Sound.bands.indices.minBy { kotlin.math.abs(Sound.bands[it] - hz) }
            levels[i] = m.groupValues[2].toFloat().coerceIn(-Sound.RANGE, Sound.RANGE)
            n++
        }
        val pre = Regex("Preamp: (-?[\\d.]+) dB").find(text)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        return if (n < 5) null else Curve(name, levels, pre.coerceIn(-15f, 0f))
    }

    // On this phone

    private lateinit var app: Context
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** What is plugged in or connected by Bluetooth and plays the music; "" for the phone's own speaker. */
    var connected by mutableStateOf("")
        private set

    /** The curve in use now; null for none. */
    var now by mutableStateOf<Curve?>(null)
        private set

    /** Told when [now] changes, so the player takes it up. Set by the player. */
    var onChange: (() -> Unit)? = null

    private fun prefs() = app.getSharedPreferences("headphones", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val am = app.getSystemService(AudioManager::class.java) ?: return
        am.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = look(am)

                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = look(am)
            },
            main,
        )
        look(am)
    }

    private fun look(am: AudioManager) {
        val all = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val d = WORN.firstNotNullOfOrNull { type -> all.firstOrNull { it.type == type } }
        connected =
            when (d?.type) {
                null -> ""
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> WIRED
                else -> d.productName?.toString()?.ifBlank { null } ?: "Headphones"
            }
        takeUp()
    }

    private fun takeUp() {
        val v = if (connected.isEmpty()) null else prefs().getString("for:$connected", null)
        val next = v?.split('|')?.takeIf { it.size == 3 }?.let { (n, l, p) -> runCatching { Curve(n, l.split(',').map { it.toFloat() }, p.toFloat()) }.getOrNull() }
        if (next == now) return
        now = next
        onChange?.invoke()
    }

    /** Kept for what is connected now, and used whenever it is again. */
    fun use(c: Curve?) {
        if (connected.isEmpty()) return
        prefs().edit().apply { if (c == null) remove("for:$connected") else putString("for:$connected", c.name.replace('|', ' ') + "|" + c.levels.joinToString(",") + "|" + c.preamp) }.apply()
        takeUp()
    }

    private fun get(url: String): String =
        Drive.http.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) r.body.string() else throw IOException("answered " + r.code) }

    /** The whole list, fetched once and kept a month. */
    suspend fun list(): List<Pair> =
        withContext(Dispatchers.IO) {
            val f = File(app.cacheDir, "headphones.md")
            if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 30L * 86_400_000) f.writeText(get(LIST + "INDEX.md"))
            parse(f.readText())
        }

    suspend fun fetch(p: Pair): Curve? =
        withContext(Dispatchers.IO) {
            val last = p.path.substringAfterLast('/')
            curve(p.name, get(LIST + p.path.replace(" ", "%20") + "/" + last + "%20FixedBandEQ.txt"))
        }

    const val WIRED = "Wired headphones"
    private val WORN = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
}
