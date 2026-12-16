package art.kquinn.kuesounds

import android.content.Context
import android.media.audiofx.BassBoost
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
     * least). [Tone] plays them.
     */
    val bands = intArrayOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
    val bandNames = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    /** The five points an own setting was kept as before 25 November 2026; spread over the ten bands by [spread]. */
    private val fivePoints = intArrayOf(60, 230, 910, 3_600, 14_000)

    /** A five-point setting as ten bands, each band taking the level of the curve at its own pitch. */
    private fun spread(five: List<Float>): List<Float> = bands.map { hz -> curve(hz.toDouble(), fivePoints, five) }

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

    private fun peaksText(peaks: List<Peak>) = peaks.joinToString(";") { it.hz.toString() + ":" + it.gain + ":" + it.width }
    private fun peaksFrom(text: String?): List<Peak>? = text?.takeIf { it.isNotBlank() }?.split(';')?.mapNotNull { one ->
        val f = one.split(':')
        if (f.size != 3) null else runCatching { Peak(f[0].toInt().coerceIn(LOW_HZ, HIGH_HZ), f[1].toFloat().coerceIn(-RANGE, RANGE), f[2].toFloat().coerceIn(0.1f, 6f)) }.getOrNull()
    }

    /** A ready-made setting: the level of each of the ten bands, in decibels. */
    class Preset(val name: String, vararg val db: Float)

    /**
     * The ready-made settings. Those most players share have the levels those players use (the ten-band set iTunes made
     * the usual one): Kevin's other player, CloudPlayer, has them, its Acoustic measured off his screenshot bar by bar (16
     * December 2026, "double check all the EQ settings ... a bit off"). KueSounds' own had been made up from five points
     * and were about half as strong, some a different shape.
     */
    val presets = listOf(
        Preset("Flat", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        Preset("Acoustic", 5f, 4.9f, 3.95f, 1.05f, 2.15f, 1.75f, 3.5f, 4.1f, 3.55f, 2.15f),
        Preset("Bass boost", 5.5f, 4.25f, 3.5f, 2.5f, 1.25f, 0f, 0f, 0f, 0f, 0f),
        Preset("Classical", 4.75f, 3.75f, 3f, 2.5f, -1.5f, -1.5f, 0f, 2.25f, 3.25f, 3.75f),
        // No player has one for these: the same as Acoustic, as it is mostly guitars, fiddles and voices.
        Preset("Country and folk", 5f, 4.9f, 3.95f, 1.05f, 2.15f, 1.75f, 3.5f, 4.1f, 3.55f, 2.15f),
        Preset("Dance", 3.6f, 6.55f, 5f, 0f, 1.9f, 3.65f, 5.15f, 4.55f, 3.6f, 0f),
        Preset("Electronic", 4.25f, 3.8f, 1.2f, 0f, -2.15f, 2.25f, 0.85f, 1.25f, 3.95f, 4.8f),
        Preset("Hip-hop", 5f, 4.25f, 1.5f, 3f, -1f, -1f, 1.5f, -0.5f, 2f, 3f),
        Preset("Jazz", 4f, 3f, 1.5f, 2.25f, -1.5f, -1.5f, 0f, 1.5f, 3f, 3.75f),
        Preset("Latin", 4.5f, 3f, 0f, 0f, -1.5f, -1.5f, -1.5f, 0f, 3f, 4.5f),
        Preset("Piano", 3f, 2f, 0f, 2.5f, 3f, 1.5f, 3.5f, 4.5f, 3f, 3.5f),
        Preset("Pop", -1.5f, -1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f, -1.5f),
        Preset("Rock", 5f, 4f, 3f, 1.5f, -0.5f, -1f, 0.5f, 2.5f, 3.5f, 4.5f),
        Preset("Soul and R&B", 2.6f, 6.9f, 5.65f, 1.35f, -2.2f, -1.5f, 2.3f, 2.65f, 3f, 3.75f),
        Preset("Treble boost", 0f, 0f, 0f, 0f, 0f, 1.25f, 2.5f, 3.5f, 4.25f, 5.5f),
        Preset("Vocal", -1.5f, -3f, -3f, 1.5f, 3.75f, 3.75f, 3f, 1.5f, 0f, -1.5f),
        // KueSounds' own. Warm voices is what Kevin picked by ear for podcasts and books (13 December 2026: "the best for
        // this is the bass boost"), kept as it sounded then.
        Preset("Warm voices", 6f, 6f, 5.5f, 4.2f, 1.9f, 0f, 0f, 0f, 0f, 0f),
        // Warm, not tinny (Kevin, 13 December 2026): the body of the voice kept, the hiss above taken down.
        Preset("Clear voices", 3f, 3f, 2.5f, 1.95f, 1.45f, 1f, 1f, 0.7f, -1.35f, -3f),
        Preset("Late night, softer", -2f, -2f, -0.9f, 0.1f, 1.15f, 1.95f, 1.45f, 0.75f, -1.2f, -2f),
        Preset("Your own", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    )
    val OWN = presets.size - 1

    /** The settings in the order they were kept by number before 16 December 2026; by name since, so the list can change. */
    private val before = listOf("Flat", "Bass boost", "Treble boost", "Clear voices", "Vocal", "Rock", "Pop", "Dance", "Jazz", "Classical", "Acoustic", "Country and folk", "Late night, softer", "Soul and R&B", "Your own")

    private fun named(name: String) = presets.indexOfFirst { it.name == name }

    /**
     * The ready-made setting for a kind of music (Kevin, 26 November 2026: "a soul or classical file can have the
     * correct sound profile switch for playback as the song comes on"). Null when the kind isn't one of these.
     */
    fun presetFor(kind: String): Int? {
        val g = kind.lowercase()
        fun has(vararg w: String) = w.any { it in g }
        val words = g.split(' ', '/', ',', ';', '-', '&', '(', ')')
        val name = when {
            has("blues rock", "jazz rock") -> "Rock"
            has("indie folk", "acoustic folk") -> "Country and folk"
            has("classical", "opera", "baroque", "orchestra", "symphon", "chamber", "choral", "concerto") -> "Classical"
            has("soul", "r&b", "rnb", "rhythm and blues", "funk", "gospel", "motown") -> "Soul and R&B"
            has("jazz", "blues", "swing", "big band") -> "Jazz"
            has("hip hop", "hip-hop", "grime") || "rap" in words || "trap" in words -> "Hip-hop"
            has("reggaeton", "salsa", "bossa", "samba", "flamenco", "tango") || "latin" in words && "world" !in words -> "Latin"
            has("reggae", "dancehall") || "dub" in words || "ska" in words -> "Bass boost"
            has("dance", "house", "disco") -> "Dance"
            has("electronic", "electro", "techno", "trance", "edm", "dubstep", "ambient", "drum and bass") -> "Electronic"
            has("rock", "metal", "punk", "grunge", "indie", "alternative") -> "Rock"
            has("folk", "country", "irish", "celtic", "bluegrass", "americana", "traditional") -> "Country and folk"
            has("acoustic", "singer-songwriter", "singer/songwriter") -> "Acoustic"
            // Podcasts and books on Adaptive get Warm voices: what Kevin chose as Bass boost, 13 December 2026, by ear:
            // "the best for this is the bass boost, clearer to hear and easier on the ear, can't hear any background noise".
            has("spoken", "comedy", "audiobook") -> "Warm voices"
            "piano" in words -> "Piano"
            has("pop") -> "Pop"
            else -> return null
        }
        return named(name).takeIf { it >= 0 }
    }

    /**
     * The ready-made setting for a song: by its own genre, else by the genre KueSounds shows for it, else by what the
     * rest of its artist's songs are. Kevin, 16 December 2026, marked on a song whose genre is Soundtrack: that says
     * where a song is from, not how it sounds, so a soul singer's film song now gets the setting for soul.
     */
    fun presetFor(t: Track): Int? = presetFor(t, Scanner.data)

    internal fun presetFor(t: Track, d: LibraryData): Int? = byGenre(t, d) ?: byArtist(t, d) ?: byRemix(t)

    /**
     * A remix with nothing else to go by has the dance setting: "Never Enough (Bright Light Bright Light Remix)" on "The
     * Remixes" (Kevin's marked picture, 16 December 2026). A remix by an artist whose other songs say goes by them.
     */
    private val remixed = Regex("""\bremix(?:es|ed)?\b""", RegexOption.IGNORE_CASE)
    private fun byRemix(t: Track): Int? = if (remixed.containsMatchIn(t.title)) named("Dance").takeIf { it >= 0 } else null

    private fun byGenre(t: Track, d: LibraryData): Int? = presetFor(Library.genreOf(t, d)) ?: presetFor(Library.shownGenre(t, d))

    private class Usual(val id: String, val data: LibraryData, val preset: Int?)
    /** The last song worked out, as the screens ask again each time they are drawn. */
    @Volatile private var usual: Usual? = null

    private fun byArtist(t: Track, d: LibraryData): Int? {
        usual?.let { if (it.id == t.id && it.data === d) return it.preset }
        val who = Library.mainArtist(t.artist)
        val preset = if (who.isBlank() || t.artist == Library.UNKNOWN_ARTIST || Catalogue.isVarious(t.artist)) null
        else d.tracks.asSequence().filter { it.id != t.id && Library.mainArtist(it.artist) == who }
            .mapNotNull { byGenre(it, d) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        usual = Usual(t.id, d, preset)
        return preset
    }

    /** What is playing on Adaptive and why, for under Follow the genre: [p] as set for all music, [t] the song. */
    internal fun whyWords(p: Profile, t: Track, d: LibraryData): String {
        val genre = Library.genreOf(t, d).ifBlank { Library.shownGenre(t, d) }
        byGenre(t, d)?.let { return presets[it].name + ", for " + genre }
        byArtist(t, d)?.let { return presets[it].name + ", as for other " + t.artist + " songs" }
        byRemix(t)?.let { return presets[it].name + ", as it's a remix" }
        val now = if (p.parametric || p.preset == OWN) "Your own setting" else presets[p.preset].name
        return now + if (genre.isBlank()) ". This song's genre isn't known." else ". There's no special setting for $genre."
    }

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
        /** The pre-amp: the whole sound up or down before the bars, in decibels (CloudPlayer has one above its bars). */
        val preamp: Float = 0f,
    ) {
        /** The ten bands as they play now. */
        val levels: List<Float> get() = if (!eqOn) List(10) { 0f } else if (parametric) bands.map { peaksAt(it.toDouble(), peaks) } else if (preset == OWN) own else presets[preset].db.toList()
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

    /**
     * Which setting was kept: by its name, else by its old [number] ("Your own" was 13 until Soul and R&B came in, 26
     * November 2026; [moved] says it was kept after that).
     */
    internal fun keptPreset(name: String?, number: Int, moved: Boolean): Int {
        val said = name ?: if (number == 13 && !moved) "Your own" else before.getOrNull(number)
        return named(said.orEmpty()).coerceAtLeast(0)
    }

    fun profile(kind: Kind): Profile {
        if (!::app.isInitialized) return Profile()
        val p = prefs()
        val k = kind.name + "."
        return Profile(
            // Off until chosen: nothing sounds different until the person turns it on.
            eqOn = p.getBoolean(k + "eq", false),
            preset = keptPreset(p.getString(k + "presetName", null), p.getInt(k + "preset", if (kind == Kind.PODCASTS) 3 else 0), p.contains(k + "presets2"))
                // Bass boost chosen for podcasts before 16 December 2026 stays as it sounded then, now called Warm voices.
                .let { if (kind == Kind.PODCASTS && !p.contains(k + "presetName") && presets[it].name == "Bass boost") named("Warm voices") else it },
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
            preamp = p.getFloat(k + "preamp", 0f).coerceIn(-RANGE, RANGE),
        )
    }

    fun save(kind: Kind, profile: Profile) {
        val k = kind.name + "."
        prefs().edit().apply {
            putBoolean(k + "eq", profile.eqOn)
            putString(k + "presetName", presets[profile.preset].name)
            putFloat(k + "preamp", profile.preamp)
            profile.own.forEachIndexed { i, v -> putFloat(k + "own" + i, v) }
            putInt(k + "bass", profile.bass)
            putInt(k + "surround", profile.surround)
            putInt(k + "louder", profile.louder)
            putBoolean(k + "skip", profile.skipSilence)
            putBoolean(k + "follow", profile.followKind)
            putBoolean(k + "param", profile.parametric)
            putInt(k + "voice", profile.voiceBoost)
            putString(k + "peaks", peaksText(profile.peaks))
        }.apply()
        changes++
        onChange?.invoke()
    }

    fun change(kind: Kind, edit: (Profile) -> Profile) = save(kind, edit(profile(kind)))

    /** Which profile a playing item takes: an episode or a radio station the podcast one, a song the music one. */
    // Books are spoken, so they take the podcasts and radio profile (30 November 2026).
    fun kindOf(mediaId: String): Kind = if (mediaId.startsWith("pod:") || mediaId.startsWith("radio:") || mediaId.startsWith(Books.PREFIX)) Kind.PODCASTS else Kind.MUSIC

    /** The level at [hz] between two points either side, on the scale the ear hears. */
    private fun curve(hz: Double, at: IntArray, levels: List<Float>): Float {
        if (hz <= at.first()) return levels.first()
        if (hz >= at.last()) return levels.last()
        val i = at.indexOfLast { it <= hz }
        val a = ln(at[i].toDouble())
        val b = ln(at[i + 1].toDouble())
        val t = ((ln(hz) - a) / (b - a)).toFloat()
        return levels[i] + (levels[i + 1] - levels[i]) * t
    }

    /** The phone's own deep bass, surround and louder on the player's sound, made again when its sound line changes. */
    class Effects(session: Int) {
        private val bass = runCatching { BassBoost(0, session) }.getOrNull()
        private val surround = runCatching { Virtualizer(0, session) }.getOrNull()
        private val louder = runCatching { LoudnessEnhancer(session) }.getOrNull()

        /** Which of them this phone has, for the settings to say. */
        val missing: List<String> = listOfNotNull(
            "deep bass".takeIf { bass == null },
            "surround".takeIf { surround == null }, "louder".takeIf { louder == null },
        )

        fun apply(p: Profile) {
            bass?.let { b -> runCatching { if (b.strengthSupported) b.setStrength((p.bass * 10).toShort()); b.enabled = p.bass > 0 } }
            surround?.let { v -> runCatching { if (v.strengthSupported) v.setStrength((p.surround * 10).toShort()); v.enabled = p.surround > 0 } }
            // Up to 8 decibels louder: more than that and loud songs break up.
            louder?.let { l -> runCatching { l.setTargetGain(p.louder * 8); l.enabled = p.louder > 0 } }
        }

        fun release() {
            runCatching { bass?.release() }
            runCatching { surround?.release() }
            runCatching { louder?.release() }
        }
    }

    /** What the phone lacks of the three, said by the player once it has tried them. */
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
