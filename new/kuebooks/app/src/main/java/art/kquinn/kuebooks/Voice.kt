// v2026.12.30.3
package art.kquinn.kuebooks

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as PhoneVoice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.text.BreakIterator
import java.util.Locale

/** How words are cut up for a voice, and what the voices are called. Plain Kotlin, so the checks can test it. */
object Speech {
    /** A sentence, or as much of one as is said in one breath: letters [from] to [to] of line [line]. */
    data class Piece(val line: Int, val from: Int, val to: Int)

    /** Longer than this, a sentence is said in parts. */
    private const val LONGEST = 700

    /** What ends with a stop and is no end of a sentence. */
    private val SHORT =
        Regex("(?:^|[\\s(\"\u201C\u2018])(?:[A-Z]|Mr|Mrs|Ms|Dr|St|Prof|Rev|Capt|Col|Gen|Sgt|No|vs|e\\.g|i\\.e)\\.\\s*$")

    fun pieces(lines: List<String>, locale: Locale = Locale.UK): List<Piece> {
        val out = ArrayList<Piece>()
        val cut = BreakIterator.getSentenceInstance(locale)
        for ((i, l) in lines.withIndex()) {
            cut.setText(l)
            var from = cut.first()
            var to = cut.next()
            while (to != BreakIterator.DONE) {
                if (to < l.length && SHORT.containsMatchIn(l.substring(from, to))) {
                    to = cut.next()
                    continue
                }
                var a = from
                while (to - a > LONGEST) {
                    val room = l.substring(a, a + LONGEST)
                    val at = maxOf(room.lastIndexOf(", "), room.lastIndexOf("; "), room.lastIndexOf(": "))
                    val end = a + (if (at > LONGEST / 3) at + 2 else room.lastIndexOf(' ').takeIf { it > 0 } ?: LONGEST)
                    add(out, l, i, a, end)
                    a = end
                }
                add(out, l, i, a, to)
                from = to
                to = cut.next()
            }
            if (from < l.length) add(out, l, i, from, l.length)
        }
        return out
    }

    /** Only what has something to say: a voice given a row of stars may say nothing, and never that it is done. */
    private fun add(out: MutableList<Piece>, l: String, line: Int, from: Int, to: Int) {
        val end = from + l.substring(from, to).trimEnd().length
        if (end > from && l.substring(from, end).any { it.isLetterOrDigit() }) out += Piece(line, from, end)
    }

    /** The word at letter [at] of [text]. */
    fun wordAt(text: String, at: Int): IntRange {
        var a = at.coerceIn(0, (text.length - 1).coerceAtLeast(0))
        var b = a
        while (a > 0 && !text[a - 1].isWhitespace()) a--
        while (b < text.length && !text[b].isWhitespace()) b++
        return a until b
    }

    /** A voice of the phone's, as it is told of. [online]: it needs the internet. */
    data class Kind(val id: String, val name: String, val locale: Locale, val online: Boolean)

    /** What is known of a voice before it has a name. */
    class Found(val id: String, val locale: Locale, val online: Boolean, val quality: Int)

    private val PEOPLE =
        mapOf(
            "GB" to "British",
            "US" to "American",
            "IE" to "Irish",
            "AU" to "Australian",
            "IN" to "Indian",
            "NG" to "Nigerian",
            "CA" to "Canadian",
            "NZ" to "New Zealand",
            "ZA" to "South African",
        )

    /** The voices with names a person can choose by, those of [home] first, those that need no internet first. */
    fun named(all: List<Found>, home: Locale): List<Kind> {
        fun base(id: String) = id.removeSuffix("-local").removeSuffix("-network")
        fun place(l: Locale) =
            if (l.language == "en") PEOPLE[l.country] ?: l.getDisplayCountry(Locale.UK).ifEmpty { "English" }
            else
                l.getDisplayLanguage(Locale.UK) +
                    l.getDisplayCountry(Locale.UK).let { if (it.isEmpty()) "" else ", $it" }
        return all.distinctBy { it.id }
            .groupBy { it.locale }
            .toList()
            .sortedWith(
                compareBy(
                    { (l, _) -> if (l.language == home.language) 0 else 1 },
                    { (l, _) -> if (l.country == home.country) 0 else if (l.country in PEOPLE) 1 else 2 },
                    { (l, _) -> place(l) },
                )
            )
            .flatMap { (l, voices) ->
                val order = voices.map { base(it.id) }.distinct().sorted()
                voices
                    // The one with no name of its own is the phone's usual voice again.
                    .filter { !(voices.size > 1 && it.id.endsWith("-language")) }
                    .sortedWith(compareBy({ order.indexOf(base(it.id)) }, { it.online }))
                    .map { v ->
                        val n = order.filter { !it.endsWith("-language") }.indexOf(base(v.id)) + 1
                        val name = if (order.size > 1 && n > 0) place(l) + " " + n else place(l)
                        Kind(v.id, name, l, v.online)
                    }
            }
    }
}

/**
 * Reading aloud with the phone's own voices, a sentence at a time, each word told of as it is said. It goes on with the
 * screen off or in another app ([ReadingService]). Everything here is called on the main thread.
 */
object Voice {
    /** What is being read from. */
    interface Source {
        val title: String
        val author: String
        val part: String

        /** The voice is at [word] of [sentence], letters of line [line]. No word when it doesn't say. */
        fun said(line: Int, sentence: IntRange, word: IntRange?)

        /** Nothing is being said now. */
        fun hush()

        /** The lines are at their end: the source goes on with [go], or stops. */
        fun ended()
    }

    /** A reading is going on, paused or not. */
    var speaking by mutableStateOf(false)
        private set

    var paused by mutableStateOf(false)
        private set

    var bookId by mutableStateOf("")
        private set

    var rate by mutableFloatStateOf(1f)
        private set

    var pitch by mutableFloatStateOf(1f)
        private set

    /** The voice chosen, or "" for the phone's own choice. */
    var chosen by mutableStateOf("")
        private set

    var kinds by mutableStateOf<List<Speech.Kind>>(emptyList())
        private set

    /** The voice chosen, as it is called on the screen. */
    fun name(): String = kinds.firstOrNull { it.id == chosen }?.name ?: "the phone's own voice"

    /** Minutes to the end of the sleep timer as it was set; 0 for none, [CHAPTER] for the end of the chapter. */
    var sleep by mutableIntStateOf(0)
        private set

    const val CHAPTER = -1
    val RATES = 0.5f..3.5f
    val PITCHES = 0.6f..1.6f

    /** Told of every change, for the notice and the lock screen. */
    var onChange: () -> Unit = {}

    var source: Source? = null
        private set

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var lines: List<String> = emptyList()
    private var pieces: List<Speech.Piece> = emptyList()
    private var at = 0

    /** How far into the piece the voice began, and the letter of the line it is at now. */
    private var skipped = 0
    private var letter = 0

    /** Changes when what was asked of the voice no longer counts. */
    private var turn = 0
    private var asked = -1

    /** The voice tells where it is. When it doesn't, that is reckoned from how fast it was before. */
    private var tells = false
    private var began = 0L
    private var each = 62f

    private fun prefs() = app.getSharedPreferences("reader", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        rate = prefs().getFloat("voice", 1f).coerceIn(RATES)
        pitch = prefs().getFloat("pitch", 1f).coerceIn(PITCHES)
        chosen = prefs().getString("voiceName", "").orEmpty()
    }

    /** Starts the phone's voice, then does [then]. */
    fun wake(then: () -> Unit = {}) {
        if (tts != null && ready) {
            then()
            return
        }
        tts?.shutdown()
        tts =
            TextToSpeech(app) { status ->
                main.post {
                    ready = status == TextToSpeech.SUCCESS
                    if (ready) {
                        tts?.setAudioAttributes(SPEECH)
                        tts?.setOnUtteranceProgressListener(heard)
                        listVoices()
                        then()
                    } else {
                        tts = null
                        Report.note("no voice: $status")
                        Shelf.told = "This phone has no voice to read with. Add one in its Text-to-speech settings."
                        stop()
                    }
                }
            }
    }

    private fun listVoices() {
        val home = Locale.getDefault()
        val all = runCatching {
            tts?.voices
        }
            .getOrNull()
            .orEmpty()
            .filter {
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }
        val mine = all.filter { it.locale.language == home.language || it.locale.language == "en" }.ifEmpty { all }
        kinds =
            Speech.named(
                mine.map { Speech.Found(it.name, it.locale, it.isNetworkConnectionRequired, it.quality) },
                home,
            )
    }

    private fun dress() {
        val t = tts ?: return
        t.setSpeechRate(rate)
        t.setPitch(pitch)
        val v: PhoneVoice? = if (chosen.isEmpty()) t.defaultVoice else t.voices?.firstOrNull { it.name == chosen }
        if (v != null && v.name != t.voice?.name) {
            t.voice = v
            tells = false
        }
    }

    // Going on, stopping

    /** Reads [all] of book [id] from [from] on. */
    fun start(context: Context, id: String, from: Source, all: List<String>, spot: Spot) {
        init(context)
        bookId = id
        source = from
        speaking = true
        paused = false
        hold()
        ReadingService.start(app)
        go(all, spot)
    }

    /** On with these [all], the next chapter or page of the same reading, from [spot]. */
    fun go(all: List<String>, spot: Spot = Spot()) {
        if (!speaking) return
        lines = all
        pieces = Speech.pieces(all)
        at = pieces.indexOfFirst { it.line > spot.line || (it.line == spot.line && it.to > spot.at) }
        if (at < 0) at = pieces.size
        val p = pieces.getOrNull(at)
        letter = if (p != null && p.line == spot.line) spot.at.coerceIn(p.from, p.to - 1) else p?.from ?: 0
        if (!paused) wake { speak() }
        onChange()
    }

    /** Says the piece it is at, from [letter] on, with the next lined up behind it so that there is no gap. */
    private fun speak() {
        if (!speaking || paused) return
        turn++
        asked = -1
        main.removeCallbacks(reckon)
        val t = tts ?: return
        val p = pieces.getOrNull(at)
        if (p == null) {
            t.stop()
            over()
            return
        }
        dress()
        skipped = (letter - p.from).coerceIn(0, p.to - p.from - 1)
        ask(at, skipped, TextToSpeech.QUEUE_FLUSH)
    }

    private fun ask(i: Int, skip: Int, how: Int) {
        val p = pieces.getOrNull(i) ?: return
        asked = i
        val words = lines[p.line].substring(p.from + skip, p.to)
        val ok = tts?.speak(words, how, null, "$turn:$i")
        if (ok != TextToSpeech.SUCCESS) {
            Report.note("the voice refused: $ok")
            ready = false
            if (how == TextToSpeech.QUEUE_FLUSH) wake { if (asked == i) speak() }
        }
    }

    private val heard =
        object : UtteranceProgressListener() {
            private fun mine(id: String?, then: (Int) -> Unit) {
                main.post {
                    val (t, i) = id?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return@post
                    if (speaking && !paused && t == turn) then(i)
                }
            }

            override fun onStart(utteranceId: String?) =
                mine(utteranceId) { i ->
                    if (i != at) {
                        at = i
                        skipped = 0
                    }
                    val p = pieces[i]
                    began = SystemClock.elapsedRealtime()
                    word(p.from + skipped, told = false)
                    if (asked <= i) ask(i + 1, 0, TextToSpeech.QUEUE_ADD)
                    main.removeCallbacks(reckon)
                    if (!tells) main.postDelayed(reckon, 350)
                    onChange()
                }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) =
                mine(utteranceId) { i ->
                    tells = true
                    main.removeCallbacks(reckon)
                    word(pieces[i].from + (if (i == at) skipped else 0) + start, told = true)
                }

            override fun onDone(utteranceId: String?) =
                mine(utteranceId) { i ->
                    val p = pieces[i]
                    val said = p.to - p.from - skipped
                    if (said > 20) each = each * 0.7f + 0.3f * ((SystemClock.elapsedRealtime() - began) * rate / said)
                    if (i == pieces.size - 1) {
                        at = pieces.size
                        over()
                    }
                }

            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = onError(utteranceId, 0)

            override fun onError(utteranceId: String?, errorCode: Int) =
                mine(utteranceId) { i ->
                    Report.note("the voice stopped at a sentence: $errorCode")
                    // A voice that needs the internet and has none gives way to the phone's own.
                    if (errorCode in LOST && chosen.isNotEmpty()) {
                        chosen = ""
                        Shelf.told = "That voice needs the internet. The phone's own voice reads on."
                    } else at = i + 1
                    letter = pieces.getOrNull(at)?.from ?: 0
                    speak()
                }
        }

    private val LOST =
        setOf(TextToSpeech.ERROR_NETWORK, TextToSpeech.ERROR_NETWORK_TIMEOUT, TextToSpeech.ERROR_NOT_INSTALLED_YET)

    /** Where a voice that doesn't say must be by now. */
    private val reckon =
        object : Runnable {
            override fun run() {
                if (!speaking || paused || tells) return
                val p = pieces.getOrNull(at) ?: return
                val gone = ((SystemClock.elapsedRealtime() - began) * rate / each).toInt()
                word((p.from + skipped + gone).coerceAtMost(p.to - 1), told = false)
                main.postDelayed(this, 160)
            }
        }

    private fun word(spot: Int, told: Boolean) {
        val p = pieces.getOrNull(at) ?: return
        letter = spot.coerceIn(p.from, p.to - 1)
        val w = Speech.wordAt(lines[p.line], letter)
        source?.said(p.line, p.from..p.to, w.takeIf { told || !tells })
    }

    private fun over() {
        source?.hush()
        if (sleep == CHAPTER) {
            sleep = 0
            pause()
            Shelf.told = "The end of the chapter."
            letter = 0
            source?.ended()
            return
        }
        source?.ended()
    }

    fun pause() {
        if (!speaking || paused) return
        paused = true
        turn++
        main.removeCallbacks(reckon)
        tts?.stop()
        onChange()
    }

    fun resume() {
        if (!speaking || !paused) return
        paused = false
        hold()
        wake { speak() }
        onChange()
    }

    fun toggle() = if (paused) resume() else pause()

    /** Back to the start of this sentence, or the one before when it has only begun; or on to the next. */
    fun step(by: Int) {
        if (!speaking || pieces.isEmpty()) return
        val p = pieces.getOrNull(at)
        val begun = p != null && letter - p.from > FAR_IN
        at = if (by < 0 && (begun || p == null)) minOf(at, pieces.size - 1) else (at + by).coerceIn(0, pieces.size)
        if (p == null && by < 0) at = pieces.size - 1
        letter = pieces.getOrNull(at)?.from ?: 0
        if (paused) pieces.getOrNull(at)?.let { source?.said(it.line, it.from..it.to, null) } else speak()
    }

    /** This many letters into a sentence, going back goes to its start. */
    private const val FAR_IN = 25

    fun stop() {
        if (!speaking) return
        speaking = false
        paused = false
        turn++
        sleep = 0
        main.removeCallbacks(reckon)
        main.removeCallbacks(sleeping)
        tts?.stop()
        source?.hush()
        source = null
        letGo()
        onChange()
    }

    // How it sounds

    /** Goes on in the new way once the finger has settled, not at every step of it. */
    private fun again() {
        main.removeCallbacks(settled)
        main.postDelayed(settled, 220)
    }

    private val settled = Runnable { if (speaking && !paused) speak() }

    fun changeRate(to: Float) {
        rate = (Math.round(to * 20) / 20f).coerceIn(RATES)
        prefs().edit().putFloat("voice", rate).apply()
        again()
        onChange()
    }

    fun changePitch(to: Float) {
        pitch = (Math.round(to * 20) / 20f).coerceIn(PITCHES)
        prefs().edit().putFloat("pitch", pitch).apply()
        again()
    }

    /** Takes voice [id] ("" for the phone's own); when nothing is being read it says a few words, to be judged by. */
    fun choose(id: String) {
        chosen = id
        prefs().edit().putString("voiceName", id).apply()
        wake {
            if (speaking && !paused) speak()
            else {
                dress()
                turn++
                tts?.speak(SAMPLE, TextToSpeech.QUEUE_FLUSH, null, "sample")
            }
        }
    }

    private const val SAMPLE = "This is how I sound when I read to you."

    /** Says [words] once, as when a word is looked up. A reading going on is paused. */
    fun say(words: String) {
        pause()
        wake {
            dress()
            tts?.speak(words.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "word")
        }
    }

    // The sleep timer

    private val sleeping = Runnable {
        sleep = 0
        pause()
    }

    fun sleepIn(minutes: Int) {
        main.removeCallbacks(sleeping)
        sleep = minutes
        if (minutes > 0) main.postDelayed(sleeping, minutes * 60_000L)
    }

    // Sharing the speaker with other apps

    private val SPEECH =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private var pausedForOther = false

    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(SPEECH)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(
                { change ->
                    when (change) {
                        AudioManager.AUDIOFOCUS_GAIN -> if (pausedForOther) resume()
                        AudioManager.AUDIOFOCUS_LOSS -> {
                            pausedForOther = false
                            pause()
                        }
                        else -> {
                            pausedForOther = speaking && !paused
                            pause()
                        }
                    }
                },
                main,
            )
            .build()
    }

    /** Headphones pulled out: it stops rather than read to the room. */
    private val unplugged =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = pause()
        }

    private var listening = false

    private fun hold() {
        pausedForOther = false
        app.getSystemService(AudioManager::class.java).requestAudioFocus(focus)
        if (!listening) {
            listening = true
            ContextCompat.registerReceiver(
                app,
                unplugged,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        claimButtons()
    }

    private fun letGo() {
        app.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
        if (listening) {
            listening = false
            runCatching { app.unregisterReceiver(unplugged) }
        }
    }

    /**
     * The buttons on headphones go to the app that last made a sound, and the voice is another app's: a moment of
     * silence of its own makes it this one.
     */
    private fun claimButtons() {
        runCatching {
            val rate = 8_000
            val quiet = ShortArray(rate / 5)
            val track =
                AudioTrack.Builder()
                    .setAudioAttributes(SPEECH)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(quiet.size * 2)
                    .build()
            track.write(quiet, 0, quiet.size)
            track.play()
            main.postDelayed({ runCatching { track.release() } }, 600)
        }
    }
}
