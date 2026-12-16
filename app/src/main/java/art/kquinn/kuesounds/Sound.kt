package art.kquinn.kuesounds

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.ln

/**
 * How KueSounds sounds (Kevin, 25 November 2026): a graphic equaliser with ready-made settings and one of your own,
 * deep bass, surround and louder, kept as two profiles: one for music, one for podcasts (speech wants different
 * settings). The player switches profile by itself as it moves between a song and an episode.
 */
object Sound {
    enum class Kind(val label: String) { MUSIC("Music"), PODCASTS("Podcasts and radio") }

    /**
     * The ten bands of the graphic equaliser, in hertz (Kevin, 25 November 2026: CloudPlayer's 10-band equaliser as the
     * least). Set exactly on phones with Android 9 or later; on older ones the phone's own bands follow them.
     */
    val bands = intArrayOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
    val bandNames = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    /** The five points the ready-made settings were first written for; spread over the ten bands by [spread]. */
    private val fivePoints = intArrayOf(60, 230, 910, 3_600, 14_000)

    /** A five-point setting as ten bands, each band taking the level of the curve at its own pitch. */
    fun spread(five: List<Float>): List<Float> = bands.map { hz -> curve(hz.toDouble(), fivePoints, five) }

    /** The most each band goes up or down, in decibels. */
    const val RANGE = 12f

    /**
     * One point of the parametric equaliser (the spec's "parametric equaliser", 8 December 2026): the pitch it is
     * centred on in hertz, how far up or down in decibels, and how wide in octaves (the width at half its height).
     */
    data class Peak(val hz: Int = 1_000, val gain: Float = 0f, val width: Float = 1f)

    /** The points a parametric equaliser starts with: low, low middle, middle, presence and air, all flat. */
    val startPeaks = listOf(Peak(80, 0f, 1.5f), Peak(300, 0f, 1.5f), Peak(1_000, 0f, 1.5f), Peak(3_500, 0f, 1.5f), Peak(10_000, 0f, 1.5f))

    /** The lowest and highest pitch a point can be set to. */
    const val LOW_HZ = 20
    const val HIGH_HZ = 20_000

    /** The gain the parametric points give at [hz]: each point a bell on the ear's scale, added together. */
    fun peaksAt(hz: Double, peaks: List<Peak>): Float {
        var sum = 0.0
        for (k in peaks) {
            if (k.gain == 0f) continue
            val octaves = kotlin.math.ln(hz / k.hz) / kotlin.math.ln(2.0)
            val sigma = (k.width.coerceIn(0.1f, 6f) / 2.355).toDouble()
            sum += k.gain * kotlin.math.exp(-0.5 * (octaves / sigma) * (octaves / sigma))
        }
        return sum.toFloat().coerceIn(-RANGE, RANGE)
    }

    /** Third-octave pitches the sound is shaped at on Android 9 and later, fine enough for a narrow parametric point. */
    val fine = intArrayOf(20, 25, 32, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1_000, 1_250, 1_600, 2_000, 2_500, 3_150, 4_000, 5_000, 6_300, 8_000, 10_000, 12_500, 16_000)

    private fun peaksText(peaks: List<Peak>) = peaks.joinToString(";") { it.hz.toString() + ":" + it.gain + ":" + it.width }
    private fun peaksFrom(text: String?): List<Peak>? = text?.takeIf { it.isNotBlank() }?.split(';')?.mapNotNull { one ->
        val f = one.split(':')
        if (f.size != 3) null else runCatching { Peak(f[0].toInt().coerceIn(LOW_HZ, HIGH_HZ), f[1].toFloat().coerceIn(-RANGE, RANGE), f[2].toFloat().coerceIn(0.1f, 6f)) }.getOrNull()
    }

    class Preset(val name: String, val db: FloatArray)

    val presets = listOf(
        Preset("Flat", floatArrayOf(0f, 0f, 0f, 0f, 0f)),
        Preset("Bass boost", floatArrayOf(6f, 4f, 0f, 0f, 0f)),
        Preset("Treble boost", floatArrayOf(0f, 0f, 0f, 3f, 6f)),
        // Warm, not tinny (Kevin, 13 December 2026: the old one, low cut and the top lifted, "sounds a bit tinny with
        // background scratch"): the body of the voice kept, a little lift where words are, the hiss above taken down.
        Preset("Clear voices", floatArrayOf(3f, 2f, 1f, 1f, -3f)),
        Preset("Vocal", floatArrayOf(-2f, -1f, 2f, 4f, 2f)),
        Preset("Rock", floatArrayOf(4f, 2f, -1f, 2f, 4f)),
        Preset("Pop", floatArrayOf(-1f, 2f, 4f, 2f, -1f)),
        Preset("Dance", floatArrayOf(5f, 3f, 0f, 2f, 3f)),
        Preset("Jazz", floatArrayOf(3f, 1f, -1f, 1f, 3f)),
        Preset("Classical", floatArrayOf(4f, 2f, -1f, 2f, 3f)),
        Preset("Acoustic", floatArrayOf(3f, 2f, 1f, 2f, 2f)),
        Preset("Country and folk", floatArrayOf(2f, 1f, 2f, 3f, 2f)),
        Preset("Late night, softer", floatArrayOf(-2f, 0f, 2f, 1f, -2f)),
        // Added 26 November 2026 for following the kind of music: warm low end, smooth voice.
        Preset("Soul and R&B", floatArrayOf(4f, 3f, 1f, 2f, 1f)),
        Preset("Your own", floatArrayOf(0f, 0f, 0f, 0f, 0f)),
    )
    val OWN = presets.size - 1

    private fun named(name: String) = presets.indexOfFirst { it.name == name }

    /**
     * The ready-made setting for a kind of music (Kevin, 26 November 2026: "a soul or classical file can have the
     * correct sound profile switch for playback as the song comes on"). Null when the kind isn't one of these.
     */
    fun presetFor(kind: String): Int? {
        val g = kind.lowercase()
        fun has(vararg w: String) = w.any { it in g }
        val name = when {
            has("classical", "opera", "baroque", "orchestra", "symphon", "chamber", "choral", "concerto") -> "Classical"
            has("soul", "r&b", "rnb", "rhythm and blues", "funk", "gospel", "motown") -> "Soul and R&B"
            has("jazz", "blues", "swing", "big band") -> "Jazz"
            has("hip hop", "hip-hop", "rap", "reggae", "dub", "grime", "trap", "dancehall") -> "Bass boost"
            has("dance", "house", "techno", "trance", "edm", "electronic", "disco", "garage", "drum and bass", "electro") -> "Dance"
            has("rock", "metal", "punk", "grunge", "indie", "alternative") -> "Rock"
            has("folk", "country", "irish", "celtic", "bluegrass", "americana", "traditional") -> "Country and folk"
            has("acoustic", "singer-songwriter", "singer/songwriter") -> "Acoustic"
            // Podcasts and books on Adaptive get Bass boost: Kevin, 13 December 2026, by ear: "the best for this is the
            // bass boost, clearer to hear and easier on the ear, can't hear any background noise".
            has("spoken", "comedy", "audiobook") -> "Bass boost"
            has("pop") -> "Pop"
            else -> return null
        }
        return named(name).takeIf { it >= 0 }
    }

    /** The ready-made setting for a song: by its own genre, else by the genre KueSounds shows for it. */
    fun presetFor(t: Track): Int? = presetFor(Library.genreOf(t, Scanner.data)) ?: presetFor(Library.shownGenre(t, Scanner.data))

    /** What is kept for a song whose sound is off. */
    private const val SONG_OFF = "off"
    private const val SONG_OWN = "own:"
    private fun songKey(id: String) = "song.$id"

    /**
     * A sound chosen in the player belongs to the song playing and no other (Kevin, 16 December 2026, marked on "Country
     * and folk", which had stayed on for every song: "needs to adapt per song"). Kept by the setting's name, so adding
     * settings later moves nothing. Settings > Sound profiles still sets one sound for all music.
     */
    fun songChoice(id: String): String? = if (!::app.isInitialized || id.isEmpty()) null else prefs().getString(songKey(id), null)

    private fun keepForSong(id: String, choice: String?) {
        prefs().edit().apply { if (choice == null) remove(songKey(id)) else putString(songKey(id), choice) }.apply()
        changes++
        onChange?.invoke()
    }
    fun presetForSong(id: String, preset: Int) = keepForSong(id, presets[preset].name)
    fun offForSong(id: String) = keepForSong(id, SONG_OFF)
    fun ownForSong(id: String, levels: List<Float>) = keepForSong(id, SONG_OWN + levels.joinToString(","))

    /** Back to Adaptive: this song's own choice forgotten, and every song taking the setting for its genre. */
    fun adaptive(id: String) {
        prefs().edit().remove(songKey(id)).apply()
        // A genre with no setting of its own plays Flat, not whatever was picked last.
        change(Kind.MUSIC) { it.copy(followKind = true, eqOn = true, parametric = false, preset = if (it.followKind) it.preset else 0) }
    }

    /** [p] as the choice kept for the song [id] makes it; null when that song has none. */
    fun forSong(p: Profile, id: String): Profile? = chosen(p, songChoice(id))

    internal fun chosen(p: Profile, choice: String?): Profile? {
        if (choice == null) return null
        if (choice == SONG_OFF) return p.copy(eqOn = false, followKind = false)
        if (choice.startsWith(SONG_OWN)) {
            val levels = choice.removePrefix(SONG_OWN).split(',').mapNotNull { it.toFloatOrNull()?.coerceIn(-RANGE, RANGE) }
            return if (levels.size != bands.size) null else p.copy(eqOn = true, followKind = false, parametric = false, preset = OWN, own = levels)
        }
        val i = named(choice)
        return if (i < 0) null else p.copy(eqOn = true, followKind = false, parametric = false, preset = i)
    }

    /** What plays for song [t]: the sound chosen for it, else its genre's when Adaptive is on, else the one for all music. */
    fun forTrack(p: Profile, t: Track): Profile =
        forSong(p, t.id) ?: if (p.followKind) presetFor(t)?.let { p.copy(eqOn = true, preset = it, parametric = false) } ?: p else p

    /** What the music profile plays for a song of [kind]: its kind's setting when following, else the one chosen. */
    fun forKind(p: Profile, kind: String): Profile {
        if (!p.followKind) return p
        val preset = presetFor(kind) ?: return p
        return p.copy(eqOn = true, preset = preset, parametric = false)
    }

    /** The setting the playing song took by its kind, for the screen ("Soul and R&B, for Soul"); "" when none. */
    var following by mutableStateOf("")

    /** The setting the playing song took by its kind (-1: none), so the screen shows what is really playing. */
    var followingPreset by mutableStateOf(-1)

    /** One profile: whether the equaliser is on, which setting, your own bands, and the three extras (0 to 100). */
    data class Profile(
        val eqOn: Boolean = false,
        val preset: Int = 0,
        val own: List<Float> = List(10) { 0f },
        val bass: Int = 0,
        val surround: Int = 0,
        val louder: Int = 0,
        /** Podcasts: silences in an episode skipped over. */
        val skipSilence: Boolean = false,
        /** Music: each song takes the setting made for its kind of music as it comes on. */
        val followKind: Boolean = false,
        /** The parametric equaliser instead of the bars: [peaks] shape the sound. */
        val parametric: Boolean = false,
        val peaks: List<Peak> = startPeaks,
        /**
         * Voice boost, 0 to 100 (the spec's "voice boost made for speech", 8 December 2026): voices lifted where the
         * ear picks out words, low rumble taken down, and loud and quiet stretches evened out.
         */
        val voiceBoost: Int = 0,
    ) {
        /** Whether anything shapes the sound: the equaliser, or voice boost. */
        val shaping: Boolean get() = eqOn || voiceBoost > 0
        /** The ten bands as they play now. */
        val levels: List<Float> get() = if (!eqOn) List(10) { 0f } else if (parametric) bands.map { peaksAt(it.toDouble(), peaks) } else if (preset == OWN) own else spread(presets[preset].db.toList())

        /** The gain at [hz] as it plays now, in decibels. */
        fun gain(hz: Double): Float {
            val eq = if (!eqOn) 0f else if (parametric) peaksAt(hz, peaks) else gainAt(hz, levels)
            if (voiceBoost <= 0) return eq
            val v = voiceBoost.coerceIn(0, 100) / 100f
            return (eq + peaksAt(hz, listOf(Peak(2_500, 6f * v, 2f), Peak(70, -6f * v, 1.6f)))).coerceIn(-RANGE, RANGE)
        }
    }

    private lateinit var app: Context
    private fun prefs() = app.getSharedPreferences("sound", Context.MODE_PRIVATE)

    /** Goes up by one on every change, so the screens and the player see it. */
    var changes by mutableIntStateOf(0)
        private set

    /** What the player does on a change: put the settings on the sound now. Set by [PlaybackService]. */
    var onChange: (() -> Unit)? = null

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
        // Once (Kevin, 13 December 2026: Bass boost is the best for podcasts by ear): the spoken-word sound that was on
        // Clear voices goes on Adaptive, which plays Bass boost for episodes and books. Changeable as ever after.
        runCatching {
            if (!prefs().getBoolean("voices2", false)) {
                prefs().edit().putBoolean("voices2", true).apply()
                val p = profile(Kind.PODCASTS)
                if (p.eqOn && !p.followKind && !p.parametric && p.preset == named("Clear voices")) save(Kind.PODCASTS, p.copy(followKind = true))
            }
        }
        // Once (Kevin, 16 December 2026: "needs to adapt per song"): one ready-made setting left on for all music goes
        // back to Adaptive. Your own bars and the parametric equaliser, set by hand, are left alone.
        runCatching {
            if (!prefs().getBoolean("persong1", false)) {
                prefs().edit().putBoolean("persong1", true).apply()
                val m = profile(Kind.MUSIC)
                if (m.eqOn && !m.followKind && !m.parametric && m.preset != OWN) save(Kind.MUSIC, m.copy(followKind = true, preset = 0))
            }
        }
    }

    fun profile(kind: Kind): Profile {
        if (!::app.isInitialized) return Profile()
        val p = prefs()
        val k = kind.name + "."
        return Profile(
            // Off until chosen: nothing sounds different until the person turns it on.
            eqOn = p.getBoolean(k + "eq", false),
            // "Your own" moved from 13 to 14 when Soul and R&B came in (26 November 2026).
            preset = p.getInt(k + "preset", if (kind == Kind.PODCASTS) 3 else 0).let { if (it == 13 && !p.contains(k + "presets2")) OWN else it }.coerceIn(0, OWN),
            // Your own setting, kept as ten bands since 25 November 2026; one kept as five before that is spread over ten.
            own = if (p.contains(k + "own9")) (0 until 10).map { p.getFloat(k + "own" + it, 0f) }
            else spread((0 until 5).map { p.getFloat(k + "own" + it, 0f) }),
            bass = p.getInt(k + "bass", 0),
            surround = p.getInt(k + "surround", 0),
            louder = p.getInt(k + "louder", 0),
            skipSilence = p.getBoolean(k + "skip", false),
            followKind = p.getBoolean(k + "follow", false),
            parametric = p.getBoolean(k + "param", false),
            voiceBoost = p.getInt(k + "voice", 0),
            peaks = peaksFrom(p.getString(k + "peaks", null)) ?: startPeaks,
        )
    }

    fun save(kind: Kind, profile: Profile) {
        val k = kind.name + "."
        prefs().edit().apply {
            putBoolean(k + "eq", profile.eqOn)
            putInt(k + "preset", profile.preset)
            profile.own.forEachIndexed { i, v -> putFloat(k + "own" + i, v) }
            putInt(k + "bass", profile.bass)
            putInt(k + "surround", profile.surround)
            putInt(k + "louder", profile.louder)
            putBoolean(k + "skip", profile.skipSilence)
            putBoolean(k + "follow", profile.followKind)
            putBoolean(k + "param", profile.parametric)
            putInt(k + "voice", profile.voiceBoost)
            putString(k + "peaks", peaksText(profile.peaks))
            putBoolean(k + "presets2", true)
        }.apply()
        changes++
        onChange?.invoke()
    }

    fun change(kind: Kind, edit: (Profile) -> Profile) = save(kind, edit(profile(kind)))

    /** Which profile a playing item takes: an episode or a radio station the podcast one, a song the music one. */
    // Books are spoken, so they take the podcasts and radio profile (30 November 2026).
    fun kindOf(mediaId: String): Kind = if (mediaId.startsWith("pod:") || mediaId.startsWith("radio:") || mediaId.startsWith(Books.PREFIX)) Kind.PODCASTS else Kind.MUSIC

    /**
     * The gain for a frequency, in decibels, from the five bands: in a straight line between the two either side,
     * measured on the scale the ear hears (each doubling of pitch the same step).
     */
    fun gainAt(hz: Double, levels: List<Float>): Float = curve(hz, bands, levels)

    private fun curve(hz: Double, at: IntArray, levels: List<Float>): Float {
        if (hz <= at.first()) return levels.first()
        if (hz >= at.last()) return levels.last()
        val i = at.indexOfLast { it <= hz }
        val a = ln(at[i].toDouble())
        val b = ln(at[i + 1].toDouble())
        val t = ((ln(hz) - a) / (b - a)).toFloat()
        return levels[i] + (levels[i + 1] - levels[i]) * t
    }

    /** The phone's own sound effects on the player's sound, made again when the player's sound changes. */
    class Effects(session: Int) {
        // Android 9 and later: an equaliser of KueSounds' own on the phone's sound, shaped at thirty pitches a third of
        // an octave apart (8 December 2026, for the parametric equaliser's narrow points); a phone that won't take
        // thirty gets the ten bands as before.
        private fun dynamics(session: Int, count: Int): android.media.audiofx.DynamicsProcessing? = if (android.os.Build.VERSION.SDK_INT >= 28) runCatching {
            val config = android.media.audiofx.DynamicsProcessing.Config.Builder(
                android.media.audiofx.DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, count, false, 0, false, 0, false,
            ).build()
            android.media.audiofx.DynamicsProcessing(0, session, config)
        }.getOrNull() else null
        private val pitches: IntArray
        private val exact: android.media.audiofx.DynamicsProcessing?
        init {
            val many = dynamics(session, fine.size)
            if (many != null) { exact = many; pitches = fine } else { exact = dynamics(session, bands.size); pitches = bands }
        }
        private val eq = if (exact != null) null else runCatching { Equalizer(0, session) }.getOrNull()
        private val bass = runCatching { BassBoost(0, session) }.getOrNull()
        private val surround = runCatching { Virtualizer(0, session) }.getOrNull()
        private val louder = runCatching { LoudnessEnhancer(session) }.getOrNull()

        /** Which of them this phone has, for the settings to say. */
        val missing: List<String> = listOfNotNull(
            "the equaliser".takeIf { eq == null && exact == null }, "deep bass".takeIf { bass == null },
            "surround".takeIf { surround == null }, "louder".takeIf { louder == null },
        )

        fun apply(p: Profile) {
            exact?.let { d ->
                runCatching {
                    for (ch in 0 until 2) {
                        val eqs = d.getPreEqByChannelIndex(ch)
                        for (b in pitches.indices) {
                            // Each band reaches up to halfway (on the ear's scale) to the next one.
                            val top = if (b == pitches.lastIndex) 20_000f else kotlin.math.sqrt(pitches[b].toFloat() * pitches[b + 1])
                            eqs.setBand(b, android.media.audiofx.DynamicsProcessing.EqBand(true, top, p.gain(pitches[b].toDouble())))
                        }
                        eqs.isEnabled = p.shaping
                        d.setPreEqByChannelIndex(ch, eqs)
                    }
                    d.enabled = p.shaping
                }
            }
            eq?.let { e ->
                runCatching {
                    val range = e.bandLevelRange
                    for (b in 0 until e.numberOfBands) {
                        val hz = e.getCenterFreq(b.toShort()) / 1000.0
                        val mb = (p.gain(hz) * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                        e.setBandLevel(b.toShort(), mb.toShort())
                    }
                    e.enabled = p.shaping
                }
            }
            bass?.let { b -> runCatching { if (b.strengthSupported) b.setStrength((p.bass * 10).toShort()); b.enabled = p.bass > 0 } }
            surround?.let { v -> runCatching { if (v.strengthSupported) v.setStrength((p.surround * 10).toShort()); v.enabled = p.surround > 0 } }
            // Up to 8 decibels louder: more than that and loud songs break up.
            louder?.let { l -> runCatching { l.setTargetGain(p.louder * 8); l.enabled = p.louder > 0 } }
        }

        fun release() {
            runCatching { exact?.release() }
            runCatching { eq?.release() }
            runCatching { bass?.release() }
            runCatching { surround?.release() }
            runCatching { louder?.release() }
        }
    }

    /** What the phone lacks of the four, said by the player once it has tried them. */
    var missing: List<String> = emptyList()
        internal set
}

/**
 * Even loudness (Kevin, 25 November 2026, from CloudPlayer's "loudness normalization"): a slow, gentle volume hand that
 * brings quiet songs up and loud ones down to the same level, so the volume needn't be touched between them. It listens
 * over about three seconds, so it doesn't pump with the beat, and never lifts a song more than 9 decibels.
 */
object Leveller : androidx.media3.common.audio.BaseAudioProcessor() {
    @Volatile var on = false

    /** The level aimed for (as a share of full scale, measured as the average power over a few seconds). */
    private const val TARGET = 0.16
    private const val MOST_UP = 2.8
    private const val MOST_DOWN = 0.4
    private var power = TARGET * TARGET
    private var gain = 1.0
    private var rate = 44_100
    private var channels = 2

    override fun onConfigure(inputAudioFormat: androidx.media3.common.audio.AudioProcessor.AudioFormat): androidx.media3.common.audio.AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != androidx.media3.common.C.ENCODING_PCM_16BIT) return androidx.media3.common.audio.AudioProcessor.AudioFormat.NOT_SET
        rate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        if (!on) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val start = inputBuffer.position()
        val samples = size / 2
        var sum = 0.0
        for (i in 0 until samples) {
            val v = inputBuffer.getShort(start + i * 2) / 32768.0
            sum += v * v
        }
        val frames = (samples / channels).coerceAtLeast(1)
        // About three seconds to follow a change.
        val keep = Math.exp(-frames.toDouble() / (rate * 3.0))
        power = power * keep + (sum / samples) * (1 - keep)
        val wanted = (TARGET / Math.sqrt(power.coerceAtLeast(1e-7))).coerceIn(MOST_DOWN, MOST_UP)
        // The change spread across this piece of sound, so it is never heard as a step.
        val from = gain
        for (i in 0 until samples) {
            val g = from + (wanted - from) * i / samples
            var v = inputBuffer.getShort(start + i * 2) * g
            // Peaks rounded off softly rather than clipped.
            if (v > 24_000) v = 24_000 + (v - 24_000) / (1 + (v - 24_000) / 8_767)
            if (v < -24_000) v = -24_000 + (v + 24_000) / (1 - (v + 24_000) / 8_767)
            out.putShort(v.toInt().coerceIn(-32768, 32767).toShort())
        }
        gain = wanted
        inputBuffer.position(start + samples * 2)
        if (inputBuffer.hasRemaining()) out.put(inputBuffer)
        out.flip()
    }

    override fun onFlush() {
        // A new song starts from where the last one's level was: the hand moves on from there.
    }
}

/**
 * Volume inside KueSounds (Kevin, 9 December 2026: on his phone volume step 1 is too loud and 0 is silent). Every song,
 * episode, book, station and relax sound goes through here on its way out and is turned down by the amount set, so the
 * phone's lowest step can be made quieter still. The change is spread over each piece of sound, so a move of the slider
 * is never heard as a click.
 */
object FineVolume : androidx.media3.common.audio.BaseAudioProcessor() {
    /** The lowest the slider goes: 38 decibels down, near silent but never off. */
    const val LEAST = 5

    /** How much of the sound goes through, 1 being all of it: set from [PlayPrefs.fineVolume]. */
    @Volatile var gain = 1f

    /** Set while the wake-up alarm is sounding, so a quiet setting never stops it waking you. */
    @Volatile var bypass = false

    private var now = 1f

    /** The share of the sound let through at a slider place: 0.4 decibels a step, so each step sounds alike. */
    fun gainFor(level: Int): Float {
        val l = level.coerceIn(LEAST, 100)
        return if (l >= 100) 1f else Math.pow(10.0, -(100 - l) * 0.4 / 20.0).toFloat()
    }

    /** The share in use now, for sounds that don't come through here (the crossfade's old song, the meditation bell). */
    fun current(): Float = if (bypass) 1f else gain

    override fun onConfigure(inputAudioFormat: androidx.media3.common.audio.AudioProcessor.AudioFormat): androidx.media3.common.audio.AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != androidx.media3.common.C.ENCODING_PCM_16BIT) return androidx.media3.common.audio.AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val target = current()
        if (target == 1f && now == 1f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        scale(inputBuffer, out, now, target)
        now = target
        out.flip()
    }

    /** [input]'s sound into [out], turned down from [from] at its start to [to] at its end. */
    internal fun scale(input: java.nio.ByteBuffer, out: java.nio.ByteBuffer, from: Float, to: Float) {
        val start = input.position()
        val samples = input.remaining() / 2
        for (i in 0 until samples) {
            val g = from + (to - from) * i / samples
            out.putShort((input.getShort(start + i * 2) * g).toInt().coerceIn(-32768, 32767).toShort())
        }
        input.position(start + samples * 2)
        if (input.hasRemaining()) out.put(input)
    }
}
