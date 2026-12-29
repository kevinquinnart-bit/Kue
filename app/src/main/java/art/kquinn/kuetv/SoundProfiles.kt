// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sound to suit what's on. Each profile is a few tone changes: bass, speech and treble. [low] and [high] are shelves
 * (dB) at [lowHz] and [highHz]; [mid] is a lift or dip (dB) around [midHz].
 */
enum class SoundStyle(
    val label: String,
    val lowHz: Float,
    val low: Float,
    val midHz: Float,
    val mid: Float,
    val highHz: Float,
    val high: Float,
) {
    NORMAL("Normal", 100f, 0f, 2500f, 0f, 9000f, 0f),
    /** The commentary brought forward over the crowd. */
    SPORT("Sport", 120f, -2f, 2500f, 4f, 8000f, 1f),
    /** Fuller bass for the effects and score, a touch more speech and sparkle. */
    FILM("Film", 80f, 4f, 3000f, 1.5f, 10000f, 2f),
    /** The narrator's voice clearer, less boom. */
    DOCUMENTARY("Documentary", 150f, -1.5f, 3000f, 3f, 9000f, 0.5f),
    /** More bass and treble, as a music system's "loudness". */
    MUSIC("Music", 90f, 3.5f, 1000f, -1f, 9000f, 3f);

    val flat: Boolean
        get() = low == 0f && mid == 0f && high == 0f
}

object SoundProfile {
    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    /** Whether the player picks the sound to suit what's on. On unless turned off. */
    fun auto(context: Context): Boolean = prefs(context).getBoolean("soundToSuit", true)

    fun auto(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("soundToSuit", on).apply()
        Choices.touch()
    }

    /** What the sound is being shaped as now; read by [StyleProcessor] as it plays, so a change is heard at once. */
    @Volatile var current: SoundStyle = SoundStyle.NORMAL

    // Words that say what something is. A word ending in * is the start of a word ("documentar*": documentary,
    // documentaries, documentario). Matched whole, whatever the capitals or accents. Several languages, so a list from
    // any provider is read, not only a UK one.
    private val sportWords =
        listOf(
            "sport*",
            "deporte*",
            "desporto*",
            "calcio",
            "futbol",
            "football",
            "soccer",
            "espn",
            "eurosport",
            "dazn",
            "bein",
            "tnt sports",
            "supersport*",
            "premier league",
            "champions league",
            "europa league",
            "fa cup",
            "efl",
            "spfl",
            "la liga",
            "laliga",
            "serie a",
            "bundesliga",
            "ligue 1",
            "grand prix",
            "formula 1",
            "f1",
            "motogp",
            "nascar",
            "indycar",
            "cricket",
            "rugby",
            "golf",
            "tennis",
            "wimbledon",
            "boxing",
            "darts",
            "snooker",
            "ufc",
            "wwe",
            "mma",
            "nfl",
            "nba",
            "nhl",
            "mlb",
            "gaa",
            "hurling",
            "athletics",
            "olympic*",
            "cycling",
            "racing",
            "racecourse",
            "match of the day",
            "live football",
            "super league",
        )
    private val filmWords =
        listOf(
            "movie*",
            "cinema*",
            "film",
            "films",
            "film4",
            "filmes",
            "peliculas",
            "pelicula",
            "cine",
            "kino",
            "box office",
        )
    private val documentaryWords =
        listOf(
            "documentar*",
            "documental*",
            "doku*",
            "docuseries",
            "docs",
            "discovery",
            "nat geo",
            "national geographic",
            "history",
            "animal planet",
            "smithsonian",
            "natural history",
            "wildlife",
            "science",
        )
    private val musicWords =
        listOf(
            "music*",
            "musica",
            "musique",
            "musik",
            "mtv",
            "vh1",
            "kerrang",
            "the box",
            "4music",
            "clubland",
            "radio",
            "jazz",
            "concert*",
            "live music",
            "music videos",
            "chart show",
            "glastonbury",
            "hits",
        )
    // A programme's own words are only used on a general channel, and only the plainest signs, as a drama's blurb can
    // mention music, a film or Boxing Day.
    private val programmeSport =
        sportWords - setOf("sport*", "football", "racing", "golf", "cycling", "boxing", "cricket", "tennis")
    private val programmeFilm = listOf("feature film", "movie")
    private val programmeDocumentary = listOf("documentar*", "docuseries", "natural history")
    private val programmeMusic = listOf("concert*", "live music", "music videos", "chart show", "glastonbury")
    // "Arsenal v Chelsea", "Leinster vs Munster": a match.
    private val match = Regex("""\S\s+(v|vs)\.?\s+\S""", RegexOption.IGNORE_CASE)

    /**
     * Picks the sound for something playing. A film (not live, [film]) is Film. Otherwise the channel's [name] and the
     * list it is in ([group]) decide ("UK | Sports", "Sky Cinema", "Discovery", "MTV Hits"); on a general channel (BBC
     * One, say), the programme on now ([title] and [about]) does. Anything else is Normal.
     */
    fun pick(name: String, group: String, title: String, about: String, film: Boolean): SoundStyle {
        if (film) return SoundStyle.FILM
        val channel = words("$name $group")
        when {
            has(channel, sportWords) -> return SoundStyle.SPORT
            has(channel, filmWords) -> return SoundStyle.FILM
            has(channel, documentaryWords) -> return SoundStyle.DOCUMENTARY
            has(channel, musicWords) -> return SoundStyle.MUSIC
        }
        val programme = words("$title $about")
        return when {
            match.containsMatchIn(title) || has(programme, programmeSport) -> SoundStyle.SPORT
            has(programme, programmeDocumentary) -> SoundStyle.DOCUMENTARY
            has(programme, programmeMusic) -> SoundStyle.MUSIC
            has(programme, programmeFilm) -> SoundStyle.FILM
            else -> SoundStyle.NORMAL
        }
    }

    private val accents = Regex("\\p{M}+")
    private val between = Regex("[^a-z0-9]+")

    /** Lower case, no accents, only letters and numbers, one space between, with a space at each end. */
    private fun words(text: String): String {
        val plain = Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "").lowercase()
        return " " + plain.replace(between, " ").trim() + " "
    }

    /** The words above are written as [words] gives them, so each only needs its spaces: none after a start of one. */
    private fun has(text: String, list: Collection<String>): Boolean = list.any { w ->
        text.contains(if (w.endsWith("*")) " " + w.dropLast(1) else " $w ")
    }
}

/**
 * The sound shaped by [SoundProfile.current]: a bass shelf, a lift or dip in the middle, and a treble shelf, each one
 * standard filter per channel. Lifts are made room for first, then anything near full is rounded off softly (as volume
 * boost does), so nothing crackles. Normal leaves the sound exactly as it came. Works on ordinary sound (16-bit); Dolby
 * or DTS sent on to the TV or sound bar is left alone. The samples are taken out before the output is written, as the
 * player can hand back this processor's own last output as its next input (see [BoostProcessor]).
 */
@OptIn(UnstableApi::class)
class StyleProcessor : BaseAudioProcessor() {
    private var style: SoundStyle = SoundStyle.NORMAL
    private var filters: Array<Array<Biquad>> = emptyArray()
    private var room = 1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        style = SoundStyle.NORMAL
        filters = emptyArray()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val want = SoundProfile.current
        if (want != style || filters.size != channels)
            setUp(want, channels, inputAudioFormat.sampleRate.coerceAtLeast(1).toFloat())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val samples = ShortArray(input.remaining() / 2)
        for (i in samples.indices) samples[i] = input.short
        val leftover = ByteArray(input.remaining())
        input.get(leftover)
        val out = replaceOutputBuffer(samples.size * 2 + leftover.size)
        if (style.flat) {
            for (v in samples) out.putShort(v)
        } else {
            for (i in samples.indices) {
                val chain = filters[i % channels]
                var x = samples[i] / 32768f * room
                for (f in chain) x = f.run(x)
                out.putShort((BoostProcessor.softLimit(x) * 32767f).toInt().toShort())
            }
        }
        out.put(leftover)
        out.flip()
    }

    private fun setUp(want: SoundStyle, channels: Int, rate: Float) {
        // A change of style keeps each filter's last samples, so the sound carries on without a click.
        val old = filters
        style = want
        filters =
            Array(channels) { c ->
                arrayOf(
                        Biquad.lowShelf(rate, want.lowHz, want.low),
                        Biquad.peak(rate, want.midHz, want.mid, 1f),
                        Biquad.highShelf(rate, want.highHz, want.high),
                    )
                    .also { made -> old.getOrNull(c)?.forEachIndexed { k, was -> made.getOrNull(k)?.keepFrom(was) } }
            }
        // Room for the biggest lift: half of it taken off the whole, the rest left to the soft rounding.
        val most = maxOf(want.low, want.mid, want.high, 0f)
        room = 10f.pow(-most / 2f / 20f)
    }

    @Deprecated("Media3 calls this until it is dropped")
    override fun onFlush() {
        filters.forEach { chain -> chain.forEach { it.clear() } }
    }

    override fun onReset() {
        filters = emptyArray()
        style = SoundStyle.NORMAL
    }
}

/** One standard tone filter (the "audio EQ cookbook" kind). */
class Biquad
private constructor(
    private val b0: Float,
    private val b1: Float,
    private val b2: Float,
    private val a1: Float,
    private val a2: Float,
) {
    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    fun run(x: Float): Float {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = x
        y2 = y1
        y1 = y
        return y
    }

    fun clear() {
        x1 = 0f
        x2 = 0f
        y1 = 0f
        y2 = 0f
    }

    fun keepFrom(other: Biquad) {
        x1 = other.x1
        x2 = other.x2
        y1 = other.y1
        y2 = other.y2
    }

    companion object {
        private fun made(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Biquad(
                (b0 / a0).toFloat(),
                (b1 / a0).toFloat(),
                (b2 / a0).toFloat(),
                (a1 / a0).toFloat(),
                (a2 / a0).toFloat(),
            )

        private fun w(rate: Float, hz: Float) = 2 * PI * hz.coerceAtMost(rate * 0.45f) / rate

        fun peak(rate: Float, hz: Float, db: Float, q: Float): Biquad {
            val a = 10.0.pow(db / 40.0)
            val w0 = w(rate, hz)
            val alpha = sin(w0) / (2 * q)
            return made(1 + alpha * a, -2 * cos(w0), 1 - alpha * a, 1 + alpha / a, -2 * cos(w0), 1 - alpha / a)
        }

        fun lowShelf(rate: Float, hz: Float, db: Float): Biquad {
            val a = 10.0.pow(db / 40.0)
            val w0 = w(rate, hz)
            val alpha = sin(w0) / 2 * sqrt(2.0)
            val c = cos(w0)
            val s = 2 * sqrt(a) * alpha
            return made(
                a * ((a + 1) - (a - 1) * c + s),
                2 * a * ((a - 1) - (a + 1) * c),
                a * ((a + 1) - (a - 1) * c - s),
                (a + 1) + (a - 1) * c + s,
                -2 * ((a - 1) + (a + 1) * c),
                (a + 1) + (a - 1) * c - s,
            )
        }

        fun highShelf(rate: Float, hz: Float, db: Float): Biquad {
            val a = 10.0.pow(db / 40.0)
            val w0 = w(rate, hz)
            val alpha = sin(w0) / 2 * sqrt(2.0)
            val c = cos(w0)
            val s = 2 * sqrt(a) * alpha
            return made(
                a * ((a + 1) + (a - 1) * c + s),
                -2 * a * ((a - 1) + (a + 1) * c),
                a * ((a + 1) + (a - 1) * c - s),
                (a + 1) - (a - 1) * c + s,
                2 * ((a - 1) - (a + 1) * c),
                (a + 1) - (a - 1) * c - s,
            )
        }
    }
}

/** The name of the list each live channel is in ("UK | Sports"), by the channel's id, for [SoundProfile.pick]. */
object ChannelLists {
    @Volatile var byChannel: Map<String, String> = emptyMap()

    fun update(library: Library) {
        val names = library.liveCategories.associate { it.id to it.name }
        byChannel = library.channels.associate { it.id to names[it.categoryId].orEmpty() }
    }
}
