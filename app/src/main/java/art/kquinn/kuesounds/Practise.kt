// v2026.12.31
package art.kquinn.kuesounds

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.math.pow
import kotlin.math.roundToInt

/** A stretch of a song to go over: from [a] to [b], called [name]. */
data class Bit(val name: String, val a: Long, val b: Long)

/** Learning a tune by ear: a stretch played round and round, slower without going lower, and in another key. */
object Practise {
    var a by mutableStateOf(-1L)
    var b by mutableStateOf(-1L)
    var speed by mutableStateOf(1f)
        private set

    /** Semitones up or down. */
    var key by mutableStateOf(0)
        private set

    /** Each time round a little quicker, up to full speed. */
    var climbing by mutableStateOf(false)

    /** Times round since the stretch was set. */
    var rounds by mutableStateOf(0)
        private set

    private var song = ""
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var going = false

    fun open() {
        if (going) return
        going = true
        main.post(tick)
    }

    /** Leaving the page: everything as it was. */
    fun close() {
        going = false
        main.removeCallbacks(tick)
        clear()
        speed = 1f
        key = 0
        climbing = false
        Playing.tune(1f, 0f)
    }

    fun clear() {
        a = -1
        b = -1
        rounds = 0
    }

    fun set(speed: Float = this.speed, key: Int = this.key) {
        this.speed = (speed * 20).roundToInt() / 20f
        this.key = key.coerceIn(-7, 7)
        Playing.tune(this.speed, this.key.toFloat())
    }

    fun from(at: Long) {
        a = at.coerceAtLeast(0)
        if (b in 0..a + LEAST) b = -1
        rounds = 0
    }

    fun to(at: Long) {
        if (a < 0) a = 0
        b = at.coerceAtLeast(a + LEAST)
        rounds = 0
        Playing.seekTo(a)
    }

    private val tick =
        object : Runnable {
            override fun run() {
                if (!going) return
                if (Playing.currentId != song) {
                    song = Playing.currentId
                    clear()
                }
                if (b > 0 && Playing.positionMs() >= b) {
                    Playing.seekTo(a.coerceAtLeast(0))
                    rounds++
                    if (climbing && rounds % 3 == 0 && speed < 1f) set(speed + 0.05f)
                }
                main.postDelayed(this, 40)
            }
        }

    /** The shortest stretch. */
    const val LEAST = 500L

    // Kept with each song

    private fun prefs(c: Context) = c.getSharedPreferences("bits", Context.MODE_PRIVATE)

    fun kept(c: Context, id: String): List<Bit> = runCatching { Gson().fromJson<List<Bit>>(prefs(c).getString(id, "[]"), object : TypeToken<List<Bit>>() {}.type) }.getOrNull().orEmpty()

    fun keep(c: Context, id: String, all: List<Bit>) = prefs(c).edit().putString(id, Gson().toJson(all)).apply()

    /** What a player's pitch is for [semitones]. */
    fun pitch(semitones: Float): Float = 2f.pow(semitones / 12f)

    fun time(ms: Long): String = "%d:%02d.%d".format(ms / 60_000, ms / 1_000 % 60, ms / 100 % 10)

    /** Beats a minute from when someone tapped, in milliseconds; 0 for too few. */
    fun tapped(times: List<Long>): Float {
        val t = times.takeLast(9)
        if (t.size < 4) return 0f
        return 60_000f * (t.size - 1) / (t.last() - t.first()).coerceAtLeast(1)
    }
}
