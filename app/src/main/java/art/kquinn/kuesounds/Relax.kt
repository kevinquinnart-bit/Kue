// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Sleep, relaxing and focus sounds. Every sound is made on the phone, so nothing needs the internet or costs anything:
 * a minute of it is drawn once, its ends blended so it loops with no seam, kept as a file and played round and round by
 * KueSounds' own player (so the pull-down, the sleep timer, the car and casting all work with it).
 */
object Relax {
    /** One sound to mix: its key, name, drawn icon, and which pages show it first. */
    class Sound(val key: String, val name: String, val icon: String, val note: String = "")

    val sounds =
        listOf(
            Sound("rain", "Rain", MoreIcons.RAIN),
            Sound("storm", "Thunderstorm", MoreIcons.RAIN, "Rain with far-off thunder"),
            Sound("ocean", "Ocean waves", MoreIcons.WAVES),
            Sound("stream", "Stream", MoreIcons.WAVES),
            Sound("wind", "Wind", MoreIcons.WIND),
            Sound("fire", "Campfire", MoreIcons.FIRE),
            Sound("birds", "Birdsong", MoreIcons.BIRD),
            Sound("forest", "Forest", MoreIcons.TREE, "Leaves in the breeze, birds now and then"),
            Sound("crickets", "Night crickets", MoreIcons.MOON),
            Sound("fan", "Fan", MoreIcons.FAN),
            Sound("white", "White noise", MoreIcons.NOISE, "Bright, covers every sound"),
            Sound("pink", "Pink noise", MoreIcons.NOISE, "Softer, like steady rain"),
            Sound("brown", "Brown noise", MoreIcons.NOISE, "Deep and low, good for focus and sleep"),
            Sound("bowls", "Singing bowls", MoreIcons.BOWL),
            Sound("delta", "Deep sleep tones", MoreIcons.HEADPHONES, "2 Hz beat, wear headphones"),
            Sound("theta", "Calm tones", MoreIcons.HEADPHONES, "6 Hz beat, wear headphones"),
            Sound("alpha", "Focus tones", MoreIcons.HEADPHONES, "10 Hz beat, wear headphones"),
            Sound("beta", "Alert tones", MoreIcons.HEADPHONES, "16 Hz beat, wear headphones"),
        )

    fun sound(key: String) = sounds.firstOrNull { it.key == key }

    /**
     * A mix: its name, the line under it, each sound's loudness (0 to 1) and, for your own mixes, where each sits from
     * left (-1) to right (1); a sound not in [pans] sits in the middle.
     */
    class Mix(
        val name: String,
        val below: String,
        val icon: String,
        val parts: Map<String, Float>,
        val pans: Map<String, Float> = emptyMap(),
    )

    val sleepMixes =
        listOf(
            Mix("Rain on the window", "Steady rain", MoreIcons.RAIN, mapOf("rain" to 0.8f, "brown" to 0.25f)),
            Mix(
                "Ocean at night",
                "Slow waves on the shore",
                MoreIcons.WAVES,
                mapOf("ocean" to 0.9f, "crickets" to 0.15f),
            ),
            Mix("Thunderstorm", "Heavy rain, distant thunder", MoreIcons.RAIN, mapOf("storm" to 0.9f)),
            Mix("Fan", "A steady fan's hum", MoreIcons.FAN, mapOf("fan" to 0.9f)),
            Mix("Brown noise", "Deep, even rumble", MoreIcons.NOISE, mapOf("brown" to 0.9f)),
            Mix("Deep sleep", "Slow tones under soft rain", MoreIcons.MOON, mapOf("delta" to 0.5f, "pink" to 0.25f)),
        )
    val relaxMixes =
        listOf(
            Mix("Forest morning", "Birds over a light breeze", MoreIcons.BIRD, mapOf("birds" to 0.7f, "wind" to 0.25f)),
            Mix("By the stream", "Running water", MoreIcons.WAVES, mapOf("stream" to 0.8f, "birds" to 0.2f)),
            Mix("Campfire", "Crackling fire at night", MoreIcons.FIRE, mapOf("fire" to 0.8f, "crickets" to 0.25f)),
            Mix("Seaside", "Waves and wind", MoreIcons.WAVES, mapOf("ocean" to 0.8f, "wind" to 0.2f)),
            Mix(
                "Summer night",
                "Crickets and a warm breeze",
                MoreIcons.MOON,
                mapOf("crickets" to 0.6f, "wind" to 0.15f),
            ),
            Mix("Pink noise", "Soft, steady", MoreIcons.NOISE, mapOf("pink" to 0.8f)),
        )
    val focusMixes =
        listOf(
            Mix("Brown noise", "The favourite for focus", MoreIcons.NOISE, mapOf("brown" to 0.9f)),
            Mix("Rain", "Steady rain", MoreIcons.RAIN, mapOf("rain" to 0.8f)),
            Mix(
                "Focus tones",
                "10 Hz beat under soft noise",
                MoreIcons.HEADPHONES,
                mapOf("alpha" to 0.5f, "brown" to 0.3f),
            ),
            Mix(
                "Alert tones",
                "16 Hz beat under soft noise",
                MoreIcons.HEADPHONES,
                mapOf("beta" to 0.45f, "pink" to 0.25f),
            ),
            Mix("White noise", "Covers chatter around you", MoreIcons.NOISE, mapOf("white" to 0.6f)),
            Mix("Fan", "A steady hum", MoreIcons.FAN, mapOf("fan" to 0.9f)),
        )
    val meditateMixes =
        listOf(
            Mix("Singing bowls", "Slow, ringing bowls", MoreIcons.BOWL, mapOf("bowls" to 0.8f)),
            Mix("Calm tones", "6 Hz beat, soft noise", MoreIcons.HEADPHONES, mapOf("theta" to 0.5f, "pink" to 0.2f)),
            Mix("Stream", "Running water", MoreIcons.WAVES, mapOf("stream" to 0.7f)),
            Mix("Ocean", "Slow waves", MoreIcons.WAVES, mapOf("ocean" to 0.8f)),
            Mix("Silence", "Only the bells", MoreIcons.BELL, mapOf("quiet" to 1f)),
        )

    /** Free ambient stations from SomaFM (listener-funded, no adverts), for when you want music rather than sounds. */
    val stations =
        listOf(
            Triple("Drone Zone", "Atmospheric ambient, no beats", "https://ice1.somafm.com/dronezone-128-mp3"),
            Triple("Deep Space One", "Deep ambient electronic", "https://ice1.somafm.com/deepspaceone-128-mp3"),
            Triple("Groove Salad", "Chilled beats and grooves", "https://ice1.somafm.com/groovesalad-128-mp3"),
            Triple("Fluid", "Instrumental hip hop, lo-fi", "https://ice1.somafm.com/fluid-128-mp3"),
        )

    // Your own mixes

    private lateinit var app: Context

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("relax", Context.MODE_PRIVATE)

    // Kept as "name|rain=0.8@-0.3,wind=0.25@0", the number after @ being left (-1) to right (1). Mixes kept before
    // there was a left and right have no @, and sit in the middle.
    fun ownMixes(): List<Mix> {
        if (!::app.isInitialized) return emptyList()
        return prefs()
            .getStringSet("mixes", emptySet())
            .orEmpty()
            .mapNotNull { line ->
                val name = line.substringBefore('|')
                val bits = line.substringAfter('|').split(',').filter { it.substringBefore('=').isNotEmpty() }
                val parts = bits.associate { p ->
                    p.substringBefore('=') to (p.substringAfter('=').substringBefore('@').toFloatOrNull() ?: 0f)
                }
                val pans = bits.associate { p ->
                    p.substringBefore('=') to (p.substringAfter('@', "0").toFloatOrNull() ?: 0f)
                }
                if (parts.isEmpty()) null
                else
                    Mix(
                        name,
                        parts.keys.mapNotNull { sound(it)?.name }.joinToString(" · "),
                        MoreIcons.HEADPHONES,
                        parts,
                        pans,
                    )
            }
            .sortedBy { it.name }
    }

    fun saveMix(name: String, parts: Map<String, Float>, pans: Map<String, Float> = emptyMap()) {
        val line =
            name.replace('|', ' ') +
                "|" +
                parts
                    .filterValues { it > 0f }
                    .entries
                    .joinToString(",") { it.key + "=" + it.value + "@" + (pans[it.key] ?: 0f) }
        val set =
            prefs().getStringSet("mixes", emptySet()).orEmpty().filter { it.substringBefore('|') != name }.toSet() +
                line
        prefs().edit().putStringSet("mixes", set).apply()
    }

    fun forgetMix(name: String) {
        prefs()
            .edit()
            .putStringSet(
                "mixes",
                prefs().getStringSet("mixes", emptySet()).orEmpty().filter { it.substringBefore('|') != name }.toSet(),
            )
            .apply()
    }

    // Making the sound

    const val RATE = 44_100
    private const val SECONDS = 60
    private const val FADE = 2

    /** The loop file for a mix, drawn the first time it is wanted (a second or two), then kept. */
    fun fileFor(parts: Map<String, Float>, pans: Map<String, Float> = emptyMap()): File {
        val keep = parts.filterValues { it > 0.01f }.toSortedMap()
        val side = keep.keys.associateWith { (((pans[it] ?: 0f).coerceIn(-1f, 1f)) * 100).toInt() }
        val name =
            keep.entries
                .joinToString("_") {
                    it.key + (it.value * 100).toInt() + (side[it.key]?.takeIf { s -> s != 0 }?.let { s -> "p$s" } ?: "")
                }
                .ifEmpty { "quiet100" }
        val dir = File(app.filesDir, "relax").apply { mkdirs() }
        val f = File(dir, "$name.wav")
        if (f.exists() && f.length() > 44) return f
        // Only the last 8 mixes kept, about 10 MB each.
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(7)?.forEach { it.delete() }
        render(keep, side.mapValues { it.value / 100f }, f)
        return f
    }

    private fun render(parts: Map<String, Float>, pans: Map<String, Float>, out: File) {
        val n = RATE * (SECONDS + FADE)
        val left = FloatArray(n)
        val right = FloatArray(n)
        for ((key, level) in parts) {
            if (level <= 0f || key == "quiet") continue
            val (l, r) = layer(key, n, Random(key.hashCode()))
            // Moved to the left turns the right side down, and the other way round; the middle leaves both as they are.
            val pan = pans[key] ?: 0f
            val lg = level * (if (pan > 0f) 1f - pan else 1f)
            val rg = level * (if (pan < 0f) 1f + pan else 1f)
            for (i in 0 until n) {
                left[i] += l[i] * lg
                right[i] += r[i] * rg
            }
        }
        // The last two seconds blended into the first two, so the minute loops with no seam.
        val loop = RATE * SECONDS
        val fade = RATE * FADE
        for (i in 0 until fade) {
            val a = sqrt(i.toFloat() / fade)
            val b = sqrt(1f - i.toFloat() / fade)
            left[i] = left[i] * a + left[loop + i] * b
            right[i] = right[i] * a + right[loop + i] * b
        }
        // Brought to a comfortable level, never clipping.
        var peak = 0.0001f
        for (i in 0 until loop) {
            peak = maxOf(peak, abs(left[i]), abs(right[i]))
        }
        val gain = if (parts.isEmpty() || parts.keys.all { it == "quiet" }) 0f else minOf(0.7f / peak, 4f)
        writeWav(out, left, right, loop, gain)
    }

    private fun writeWav(f: File, l: FloatArray, r: FloatArray, frames: Int, gain: Float) {
        val tmp = File(f.path + ".part")
        RandomAccessFile(tmp, "rw").use { raf ->
            raf.setLength(0)
            val data = frames * 4
            val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            head
                .put("RIFF".toByteArray())
                .putInt(36 + data)
                .put("WAVE".toByteArray())
                .put("fmt ".toByteArray())
                .putInt(16)
                .putShort(1)
                .putShort(2)
                .putInt(RATE)
                .putInt(RATE * 4)
                .putShort(4)
                .putShort(16)
                .put("data".toByteArray())
                .putInt(data)
            raf.write(head.array())
            val buf = ByteBuffer.allocate(RATE * 4).order(ByteOrder.LITTLE_ENDIAN)
            var i = 0
            while (i < frames) {
                buf.clear()
                val end = minOf(frames, i + RATE)
                for (k in i until end) {
                    buf.putShort((l[k] * gain).coerceIn(-1f, 1f).times(32767).toInt().toShort())
                    buf.putShort((r[k] * gain).coerceIn(-1f, 1f).times(32767).toInt().toShort())
                }
                raf.write(buf.array(), 0, buf.position())
                i = end
            }
        }
        tmp.renameTo(f)
    }

    /** A slow wobble that repeats a whole number of times in the minute, so the loop doesn't jump. */
    private fun lfo(i: Int, cycles: Int, phase: Double = 0.0) = sin(2 * PI * cycles * i / (RATE * SECONDS) + phase)

    private class Noise(val rnd: Random) {
        var b0 = 0.0
        var b1 = 0.0
        var b2 = 0.0
        var b3 = 0.0
        var b4 = 0.0
        var b5 = 0.0
        var b6 = 0.0
        var brown = 0.0

        fun white() = rnd.nextDouble() * 2 - 1

        /** Paul Kellet's pink noise. */
        fun pink(): Double {
            val w = white()
            b0 = 0.99886 * b0 + w * 0.0555179
            b1 = 0.99332 * b1 + w * 0.0750759
            b2 = 0.96900 * b2 + w * 0.1538520
            b3 = 0.86650 * b3 + w * 0.3104856
            b4 = 0.55000 * b4 + w * 0.5329522
            b5 = -0.7616 * b5 - w * 0.0168980
            val p = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362
            b6 = w * 0.115926
            return p * 0.11
        }

        fun brown(): Double {
            brown = (brown + 0.02 * white()) / 1.02
            return brown * 3.5
        }
    }

    /** A simple low-pass and high-pass, one pole each. */
    private class OnePole(cut: Double) {
        private val a = exp(-2 * PI * cut / RATE)
        private var y = 0.0

        fun low(x: Double): Double {
            y = (1 - a) * x + a * y
            return y
        }

        fun high(x: Double): Double = x - low(x)
    }

    /** A band-pass whose centre can move (the usual two-pole kind). */
    private class Band(var centre: Double, val q: Double) {
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun run(x: Double): Double {
            val w = 2 * PI * centre / RATE
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha
            val y = (alpha * x - alpha * x2 + 2 * cos(w) * y1 - (1 - alpha) * y2) / a0
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    private fun layer(key: String, n: Int, rnd: Random): Pair<FloatArray, FloatArray> {
        val l = FloatArray(n)
        val r = FloatArray(n)
        val nl = Noise(Random(rnd.nextInt()))
        val nr = Noise(Random(rnd.nextInt()))
        when (key) {
            "white" ->
                for (i in 0 until n) {
                    l[i] = (nl.white() * 0.5).toFloat()
                    r[i] = (nr.white() * 0.5).toFloat()
                }
            "pink" ->
                for (i in 0 until n) {
                    l[i] = nl.pink().toFloat()
                    r[i] = nr.pink().toFloat()
                }
            "brown" ->
                for (i in 0 until n) {
                    l[i] = nl.brown().toFloat()
                    r[i] = nr.brown().toFloat()
                }
            "fan" -> {
                val fl = OnePole(900.0)
                val fr = OnePole(900.0)
                for (i in 0 until n) {
                    val hum = 0.04 * sin(2 * PI * 100.0 * i / RATE) + 0.02 * sin(2 * PI * 200.0 * i / RATE)
                    val wob = 1 + 0.05 * lfo(i, 47)
                    l[i] = ((fl.low(nl.pink()) * 2.2 + hum) * wob).toFloat()
                    r[i] = ((fr.low(nr.pink()) * 2.2 + hum) * wob).toFloat()
                }
            }
            "rain" -> rain(l, r, nl, nr, rnd, 1.0)
            "storm" -> {
                rain(l, r, nl, nr, rnd, 1.4)
                // Thunder: a few long, low rolls in the minute.
                val low = OnePole(120.0)
                for (k in 0 until 3) {
                    val at = rnd.nextInt(RATE * 3, RATE * (SECONDS - 6))
                    val len = RATE * rnd.nextInt(5, 9)
                    val size = 0.5 + rnd.nextDouble() * 0.6
                    for (j in 0 until len) {
                        val i = at + j
                        if (i >= n) break
                        val env = (1 - exp(-j / (RATE * 0.15))) * exp(-j / (RATE * 1.8)) * (1 + 0.4 * sin(j * 0.00025))
                        val v = (low.low(nl.brown()) * 6 * env * size).toFloat()
                        l[i] += v
                        r[i] += v * 0.9f
                    }
                }
            }
            "ocean" -> {
                // Waves of 8 to 12 seconds, whole waves to the minute.
                val starts = ArrayList<Int>()
                var t = 0
                while (t < n) {
                    starts += t
                    t += RATE * (8 + rnd.nextInt(5))
                }
                val hl = OnePole(3000.0)
                val hr = OnePole(3000.0)
                for (w in starts.indices) {
                    val s = starts[w]
                    val e = if (w + 1 < starts.size) starts[w + 1] else n
                    val len = (e - s).toDouble()
                    val pan = 0.5 + (rnd.nextDouble() - 0.5) * 0.5
                    for (i in s until e) {
                        val p = (i - s) / len
                        val swell = if (p < 0.55) (p / 0.55).let { it * it } else exp(-(p - 0.55) * 5)
                        val body = nl.brown() * 1.6 + hl.low(nl.pink()) * 1.2
                        val bodyR = nr.brown() * 1.6 + hr.low(nr.pink()) * 1.2
                        val v = 0.15 + 0.85 * swell
                        l[i] = (body * v * (1.2 - pan)).toFloat()
                        r[i] = (bodyR * v * (0.2 + pan)).toFloat()
                    }
                }
            }
            "stream" -> {
                val bl = Band(900.0, 0.7)
                val br = Band(1100.0, 0.7)
                val ph = DoubleArray(6) { rnd.nextDouble() * 2 * PI }
                for (i in 0 until n) {
                    val g = 0.6 + 0.2 * lfo(i, 173, ph[0]) + 0.15 * lfo(i, 311, ph[1]) + 0.1 * lfo(i, 487, ph[2])
                    val g2 = 0.6 + 0.2 * lfo(i, 199, ph[3]) + 0.15 * lfo(i, 293, ph[4]) + 0.1 * lfo(i, 521, ph[5])
                    l[i] = (bl.run(nl.white()) * 0.9 * g + nl.pink() * 0.15).toFloat()
                    r[i] = (br.run(nr.white()) * 0.9 * g2 + nr.pink() * 0.15).toFloat()
                }
            }
            "wind" -> {
                val bl = Band(400.0, 1.2)
                val br = Band(450.0, 1.2)
                for (i in 0 until n) {
                    val c = 380 + 220 * lfo(i, 5) + 120 * lfo(i, 11, 1.3)
                    bl.centre = c
                    br.centre = c * 1.1
                    val gust = 0.45 + 0.35 * lfo(i, 4, 0.7) + 0.2 * lfo(i, 9, 2.1)
                    l[i] = (bl.run(nl.white()) * 1.6 * gust).toFloat()
                    r[i] = (br.run(nr.white()) * 1.6 * gust).toFloat()
                }
            }
            "fire" -> {
                val low = OnePole(500.0)
                for (i in 0 until n) {
                    val v = (low.low(nl.brown()) * 1.2).toFloat()
                    l[i] = v
                    r[i] = v * 0.95f
                }
                // Crackles: short sharp clicks, some bigger pops.
                var i = 0
                while (i < n) {
                    i += rnd.nextInt(RATE / 40, RATE / 5)
                    val size = if (rnd.nextInt(12) == 0) 0.9 else 0.15 + rnd.nextDouble() * 0.35
                    val len = rnd.nextInt(RATE / 1000, RATE / 250)
                    val pan = rnd.nextDouble()
                    for (j in 0 until len) {
                        val k = i + j
                        if (k >= n) break
                        val v = nl.white() * size * exp(-j * 6.0 / len)
                        l[k] += (v * (1 - pan * 0.7)).toFloat()
                        r[k] += (v * (0.3 + pan * 0.7)).toFloat()
                    }
                }
            }
            "birds" -> {
                for (i in 0 until n) {
                    l[i] = (nl.pink() * 0.05).toFloat()
                    r[i] = (nr.pink() * 0.05).toFloat()
                }
                var at = rnd.nextInt(RATE)
                while (at < n) {
                    // A bird's phrase: a few chirps, each a quick sweep.
                    val base = 2200 + rnd.nextDouble() * 2600
                    val chirps = rnd.nextInt(2, 7)
                    val pan = rnd.nextDouble()
                    var t = at
                    for (c in 0 until chirps) {
                        val len = (RATE * (0.04 + rnd.nextDouble() * 0.1)).toInt()
                        val sweep = (rnd.nextDouble() - 0.4) * 1800
                        var ph = 0.0
                        for (j in 0 until len) {
                            val k = t + j
                            if (k >= n) break
                            val p = j.toDouble() / len
                            ph += 2 * PI * (base + sweep * p + 300 * sin(p * PI * 6)) / RATE
                            val v = sin(ph) * sin(PI * p) * 0.35
                            l[k] += (v * (1 - pan)).toFloat()
                            r[k] += (v * pan).toFloat()
                        }
                        t += len + rnd.nextInt(RATE / 30, RATE / 8)
                    }
                    at = t + rnd.nextInt(RATE / 2, RATE * 4)
                }
            }
            "forest" -> {
                // Leaves stirring in a light breeze (a higher, softer rustle than the wind), with birds now and then.
                val bl = Band(2600.0, 0.9)
                val br = Band(2900.0, 0.9)
                val ph = DoubleArray(4) { rnd.nextDouble() * 2 * PI }
                for (i in 0 until n) {
                    val g = 0.35 + 0.3 * lfo(i, 6, ph[0]) + 0.15 * lfo(i, 13, ph[1])
                    val g2 = 0.35 + 0.3 * lfo(i, 7, ph[2]) + 0.15 * lfo(i, 11, ph[3])
                    l[i] = (bl.run(nl.white()) * 0.55 * g + nl.pink() * 0.06).toFloat()
                    r[i] = (br.run(nr.white()) * 0.55 * g2 + nr.pink() * 0.06).toFloat()
                }
                val (bl2, br2) = layer("birds", n, Random(rnd.nextInt()))
                for (i in 0 until n) {
                    l[i] += bl2[i] * 0.45f
                    r[i] += br2[i] * 0.45f
                }
            }
            "crickets" -> {
                for (i in 0 until n) {
                    l[i] = (nl.pink() * 0.04).toFloat()
                    r[i] = (nr.pink() * 0.04).toFloat()
                }
                for (c in 0 until 3) {
                    val f = 4300.0 + c * 260 + rnd.nextDouble() * 100
                    val pan = 0.2 + 0.3 * c
                    val period = (RATE * (0.45 + c * 0.07)).toInt()
                    val offset = rnd.nextInt(period)
                    for (i in 0 until n) {
                        val p = (i + offset) % period
                        val inPulse = p < RATE * 0.12
                        if (!inPulse) continue
                        val buzz = 0.5 + 0.5 * sin(2 * PI * 32 * p / RATE)
                        val v = sin(2 * PI * f * i / RATE) * buzz * 0.18 * sin(PI * p / (RATE * 0.12))
                        l[i] += (v * (1 - pan)).toFloat()
                        r[i] += (v * pan).toFloat()
                    }
                }
            }
            "bowls" -> {
                // A bowl struck every 15 seconds, its tones ringing and slowly beating.
                val tones = doubleArrayOf(1.0, 2.71, 5.15, 8.4)
                val strikes = listOf(0, 15, 30, 45, 60).map { it * RATE }
                for ((s, at) in strikes.withIndex()) {
                    val f0 = if (s % 2 == 0) 196.0 else 164.8
                    for (j in 0 until RATE * 15 + RATE * FADE) {
                        val i = at + j
                        if (i >= n) break
                        var v = 0.0
                        for ((k, m) in tones.withIndex()) v +=
                            sin(2 * PI * f0 * m * j / RATE + k) *
                                exp(-j / (RATE * (7.0 - k * 1.4))) *
                                (0.5 / (k + 1)) *
                                (1 + 0.1 * sin(2 * PI * 0.9 * j / RATE))
                        val a = (v * minOf(1.0, j / (RATE * 0.01))).toFloat()
                        l[i] += a
                        r[i] += a * 0.92f
                    }
                }
            }
            "delta",
            "theta",
            "alpha",
            "beta" -> {
                // Two close tones, one in each ear; the brain hears the difference as a slow beat.
                val beat =
                    when (key) {
                        "delta" -> 2.0
                        "theta" -> 6.0
                        "alpha" -> 10.0
                        else -> 16.0
                    }
                val carrier =
                    when (key) {
                        "delta" -> 120.0
                        "theta" -> 150.0
                        "alpha" -> 200.0
                        else -> 220.0
                    }
                for (i in 0 until n) {
                    l[i] = (sin(2 * PI * carrier * i / RATE) * 0.3).toFloat()
                    r[i] = (sin(2 * PI * (carrier + beat) * i / RATE) * 0.3).toFloat()
                }
            }
        }
        return l to r
    }

    private fun rain(l: FloatArray, r: FloatArray, nl: Noise, nr: Noise, rnd: Random, heavy: Double) {
        val hl = OnePole(500.0)
        val hr = OnePole(500.0)
        val sl = OnePole(7000.0)
        val sr = OnePole(7000.0)
        for (i in l.indices) {
            val swell = 0.85 + 0.15 * lfo(i, 3, 0.4)
            l[i] = (sl.low(hl.high(nl.pink())) * 1.8 * heavy * swell).toFloat()
            r[i] = (sr.low(hr.high(nr.pink())) * 1.8 * heavy * swell).toFloat()
        }
        // Drops close by.
        var i = 0
        while (i < l.size) {
            i += rnd.nextInt(RATE / 200, RATE / (40 * heavy).toInt().coerceAtLeast(1))
            val len = rnd.nextInt(RATE / 800, RATE / 200)
            val size = (0.05 + rnd.nextDouble() * 0.25) * heavy
            val pan = rnd.nextDouble()
            for (j in 0 until len) {
                val k = i + j
                if (k >= l.size) break
                val v = nl.white() * size * exp(-j * 5.0 / len)
                l[k] += (v * (1 - pan)).toFloat()
                r[k] += (v * pan).toFloat()
            }
        }
    }

    // The meditation bell

    /** A bell (a struck bowl, 6 seconds), made once and kept, for the meditation timer. */
    fun bell(): File {
        val f = File(app.filesDir, "relax-bell.wav")
        if (f.exists() && f.length() > 44) return f
        val n = RATE * 7
        val l = FloatArray(n)
        val r = FloatArray(n)
        val tones = doubleArrayOf(1.0, 2.76, 5.4, 8.9)
        for (j in 0 until n) {
            var v = 0.0
            for ((k, m) in tones.withIndex()) v +=
                sin(2 * PI * 528.0 * m * j / RATE + k) * exp(-j / (RATE * (2.6 - k * 0.5))) * (0.6 / (k + 1))
            val a = (v * minOf(1.0, j / (RATE * 0.003))).toFloat()
            l[j] = a
            r[j] = a
        }
        writeWav(f, l, r, n, 0.8f)
        return f
    }
}
