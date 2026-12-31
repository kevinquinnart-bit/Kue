// v2026.12.31
package art.kquinn.kuesounds

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.ln
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Music in step: songs whose beat is near the walker's or runner's own steps, each eased a little quicker or slower,
 * at its own pitch, until a foot falls on every beat. The steps are felt by the phone; nothing leaves it.
 */
object InStep : SensorEventListener {
    /** On, and following. */
    var on by mutableStateOf(false)
        private set

    /** Steps a minute as felt now; 0 when still. */
    var steps by mutableStateOf(0f)
        private set

    /** A pace chosen by hand, for a treadmill or a race; 0 to follow the feet. */
    var chosen by mutableStateOf(0)

    /** How fast the song is being played to fit. */
    var speed by mutableStateOf(1f)
        private set

    val aim: Float
        get() = if (chosen > 0) chosen.toFloat() else steps

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var cadence = Cadence()
    private var sensors: SensorManager? = null
    private lateinit var app: Context

    fun start(context: Context) {
        if (on) return
        app = context.applicationContext
        cadence = Cadence()
        steps = 0f
        on = true
        sensors = app.getSystemService(SensorManager::class.java)
        sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors?.registerListener(this, it, 20_000, main) }
        main.post(tick)
    }

    fun stop() {
        if (!on) return
        on = false
        sensors?.unregisterListener(this)
        sensors = null
        main.removeCallbacks(tick)
        speed = 1f
        Playing.tune(1f, 0f)
    }

    private val tick =
        object : Runnable {
            override fun run() {
                if (!on) return
                steps = cadence.steps()
                follow()
                main.postDelayed(this, 2_000)
            }
        }

    /** The song playing, brought to the steps a little at a time, or left alone when it is too far from them. */
    private fun follow() {
        val bpm = Beat.of(Playing.currentId) ?: 0f
        val to = if (aim > 0 && bpm > 0 && Beat.fits(bpm, aim)) Beat.speedFor(bpm, aim) else if (aim > 0) 1f else speed
        // No more than two hundredths at once: a change that is felt, not heard.
        val next = speed + (to - speed).coerceIn(-0.02f, 0.02f)
        if (abs(next - speed) > 0.002f) {
            speed = next
            Playing.tune(speed, 0f)
        }
    }

    override fun onSensorChanged(e: SensorEvent) = cadence.add(SystemClock.elapsedRealtime(), e.values[0], e.values[1], e.values[2])

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit

    /** The songs that go with [aim] steps a minute: the nearest first, but not in the same order each time. */
    fun fitting(songs: List<Track>, beats: Map<String, Float>, aim: Float, shuffle: (List<Track>) -> List<Track> = { it.shuffled() }): List<Track> {
        val fit = songs.filter { t -> (beats[t.id] ?: 0f).let { it > 0 && Beat.fits(it, aim) } }
        val (near, far) = fit.partition { abs(ln(Beat.speedFor(beats.getValue(it.id), aim))) < 0.04f }
        return shuffle(near) + shuffle(far)
    }

    // Finding the beat of songs that haven't been played

    var finding by mutableStateOf("")
        private set

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Goes through [songs] a few at a time until stopped: those on the phone first, the rest only as data is allowed. */
    fun find(context: Context, songs: List<Track>) {
        if (job?.isActive == true) return
        job =
            scope.launch {
                val left = songs.filter { Beat.of(it.id) == null }.sortedBy { if (it.id in Offline.saved) 0 else 1 }
                for ((i, t) in left.withIndex()) {
                    if (!isActive) break
                    if (t.id !in Offline.saved && !PlayPrefs.mayUseData(context)) {
                        finding = ""
                        return@launch
                    }
                    finding = "Listening to song " + (i + 1) + " of " + left.size
                    withContext(Dispatchers.IO) { runCatching { Beat.find(t) }.onFailure { Beat.keep(t.id, null) } }
                }
                finding = ""
            }
    }

    fun stopFinding() {
        job?.cancel()
        finding = ""
    }
}
