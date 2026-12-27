// v2026.12.27
package art.kquinn.kuediary

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Writing by speaking. The phone's own speech service listens, on the phone itself where it can, and what it hears is
 * put on the page; nothing is recorded or kept.
 */
object Voice {
    /** Where what is said is going, by name; null when not listening. */
    var at by mutableStateOf<String?>(null)
        private set

    /** The words so far, before the service has settled on them. */
    var heard by mutableStateOf("")
        private set

    /** How loud the voice is, 0 to 1. */
    var loud by mutableFloatStateOf(0f)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var now: SpeechRecognizer? = null
    private var give: ((String, Boolean) -> Unit)? = null
    private var first = true
    private var wrong = 0
    /** Whether the phone's own offline listening is worth trying: not once it has said no. */
    private var onPhone = true
    private var focus: AudioFocusRequest? = null

    fun possible(context: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false) || own(context)

    private fun own(context: Context): Boolean =
        onPhone &&
            Build.VERSION.SDK_INT >= 31 &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)

    /**
     * Listens, and hands each thing said to [said], with whether it is the first since the button was pressed. [long]
     * goes on through pauses until stopped, or until nothing has been said for a while; else it is one thing only.
     */
    fun start(context: Context, name: String, long: Boolean, said: (String, Boolean) -> Unit) {
        stop()
        val app = context.applicationContext
        at = name
        give = said
        first = true
        job =
            scope.launch {
                quieten(app)
                var silent = 0
                var missed = 0
                while (isActive) {
                    val got = hear(app, long)
                    if (got == null) {
                        if (++missed >= 3) {
                            Diary.told = why()
                            break
                        }
                        delay(350)
                    } else if (got.isBlank()) {
                        if (!long || ++silent >= 3) break
                    } else {
                        silent = 0
                        missed = 0
                        hand(got)
                        if (!long) break
                    }
                }
                finish()
            }
    }

    /** Stops listening; anything half heard still goes on the page. */
    fun stop() {
        if (at == null) return
        val left = heard
        job?.cancel()
        job = null
        if (left.isNotBlank()) hand(left)
        finish()
    }

    private fun hand(text: String) {
        heard = ""
        val f = first
        first = false
        give?.invoke(Dictation.tidy(text), f)
    }

    private fun finish() {
        close()
        at = null
        heard = ""
        give = null
        loudAgain()
    }

    private fun close() {
        now?.let { r ->
            runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
        now = null
        loud = 0f
    }

    /** Music waits while the person speaks. */
    private fun quieten(app: Context) {
        val ask =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
        audio = app.getSystemService(AudioManager::class.java)
        runCatching { audio?.requestAudioFocus(ask) }
        focus = ask
    }

    private var audio: AudioManager? = null

    private fun loudAgain() {
        focus?.let { f -> runCatching { audio?.abandonAudioFocusRequest(f) } }
        focus = null
    }

    /** What went wrong, and what to do about it. */
    private fun why(): String =
        when (wrong) {
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER -> "Your phone needs the internet to listen just now"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Your phone's speech service needs the microphone: allow it in the phone's settings"
            SpeechRecognizer.ERROR_AUDIO -> "Something else is using the microphone"
            LANGUAGE_NOT_KNOWN,
            LANGUAGE_NOT_HERE -> "Your phone's speech service doesn't have this language"
            else -> "Your phone can't listen just now. Try again in a moment ($wrong)"
        }

    /** SpeechRecognizer's ERROR_LANGUAGE_NOT_SUPPORTED and ERROR_LANGUAGE_UNAVAILABLE, named only from Android 12. */
    private const val LANGUAGE_NOT_KNOWN = 12
    private const val LANGUAGE_NOT_HERE = 13

    /** One go at it: what was said ("" for silence), or null when it couldn't listen. */
    private suspend fun hear(app: Context, long: Boolean): String? {
        if (own(app)) {
            once(app, long, true)?.let {
                return it
            }
            // Not here in this language, or not working: the phone's usual service from now on.
            if (wrong != SpeechRecognizer.ERROR_RECOGNIZER_BUSY && wrong != SpeechRecognizer.ERROR_CLIENT)
                onPhone = false
        }
        return once(app, long, false)
    }

    private suspend fun once(app: Context, long: Boolean, own: Boolean): String? =
        withTimeoutOrNull(if (long) 120_000L else 25_000L) {
            suspendCancellableCoroutine { c ->
                close()
                wrong = 0
                heard = ""
                val r =
                    runCatching {
                            if (own && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
                            else SpeechRecognizer.createSpeechRecognizer(app)
                        }
                        .getOrNull()
                if (r == null) {
                    c.resume(null)
                    return@suspendCancellableCoroutine
                }
                now = r
                fun end(what: String?) {
                    if (now === r) close()
                    if (c.isActive) c.resume(what)
                }
                c.invokeOnCancellation { if (now === r) close() }
                r.setRecognitionListener(
                    object : RecognitionListener {
                        override fun onReadyForSpeech(b: Bundle?) {}

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(db: Float) {
                            loud = ((db + 2f) / 12f).coerceIn(0f, 1f)
                        }

                        override fun onBufferReceived(b: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            loud = 0f
                        }

                        override fun onError(e: Int) {
                            if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                                end(heard)
                            else {
                                wrong = e
                                Report.note("voice: listening stopped, $e" + if (own) " (on the phone)" else "")
                                // What had been heard is worth having, whatever stopped it.
                                end(heard.ifBlank { null })
                            }
                        }

                        override fun onResults(b: Bundle?) = end(best(b).ifBlank { heard })

                        override fun onPartialResults(b: Bundle?) {
                            best(b).takeIf { it.isNotBlank() }?.let { heard = it }
                        }

                        override fun onEvent(type: Int, b: Bundle?) {}
                    }
                )
                // Time to think between words.
                val pause = if (long) 4_000L else 1_800L
                val ask =
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pause)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pause)
                if (long && Build.VERSION.SDK_INT >= 33)
                    ask.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                if (runCatching { r.startListening(ask) }.isFailure) end(null)
            }
        }

    private fun best(b: Bundle?): String =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private const val SQUARE = "M8.5 8.5h7v7h-7z"

    /**
     * The button that listens: tapped, it writes what is said into the place called [name]; tapped again, it stops.
     * [big] is the one on a page; the small one stands beside a line. [begin]: listens straight away.
     */
    @Composable
    fun Mic(
        name: String,
        modifier: Modifier = Modifier,
        big: Boolean = true,
        long: Boolean = true,
        begin: Boolean = false,
        onSaid: (String, Boolean) -> Unit,
    ) {
        // A place of its own for each name, so what is said last goes where it was meant.
        key(name) {
            val context = LocalContext.current
            val view = LocalView.current
            val said by rememberUpdatedState(onSaid)
            val on = at == name
            val go = { start(context, name, long) { text, f -> said(text, f) } }
            val ask =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                    if (ok) go() else Diary.told = "KueDiary needs the microphone to write what you say"
                }
            val press = {
                when {
                    at == name -> stop()
                    !possible(context) -> Diary.told = "This phone has no speech service to listen with"
                    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED -> go()
                    else -> ask.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            LaunchedEffect(Unit) { if (begin) press() }
            // Leaving the page stops it; the screen stays on while it listens.
            DisposableEffect(name) { onDispose { if (at == name) stop() } }
            DisposableEffect(on) {
                if (on) view.keepScreenOn = true
                onDispose { if (on) view.keepScreenOn = false }
            }
            Face(on, big, modifier, press)
        }
    }

    @Composable
    private fun Face(on: Boolean, big: Boolean, modifier: Modifier, onTap: () -> Unit) {
        val touch = remember { MutableInteractionSource() }
        val ring = K.Accent
        Box(
            with(KueMotion) { modifier.dips(touch, 0.92f) }
                .drawBehind {
                    if (on) drawCircle(ring.copy(alpha = 0.22f), size.minDimension / 2f * (1.12f + 0.5f * loud))
                }
                .then(if (big) Modifier.shadow(6.dp, CircleShape) else Modifier)
                .size(if (big) 62.dp else 44.dp)
                .clip(CircleShape)
                .then(if (big || on) Modifier.background(K.Accent) else Modifier)
                .clickable(touch, LocalIndication.current, role = Role.Button, onClick = onTap)
                .semantics {
                    contentDescription = if (on) "Stop listening" else "Speak"
                    if (on) stateDescription = "Listening"
                },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(
                if (on) SQUARE else KueSettings.Icons.MIC,
                if (big) 28.dp else 22.dp,
                if (big || on) K.OnAccent else K.Accent,
                filled = on,
            )
        }
    }
}

/** What was said, made ready for the page. Nothing of Android in it, tested on a computer. */
object Dictation {
    private val SIGNS =
        listOf(
            "new paragraph" to "\n\n",
            "new line" to "\n",
            "full stop" to ".",
            "question mark" to "?",
            "exclamation mark" to "!",
            "comma" to ",",
        )

    /** The signs people say aloud, as signs. */
    fun tidy(text: String): String {
        var t = text.trim()
        for ((word, sign) in SIGNS) t =
            Regex("[ ,.]*\\b$word\\b[.,]?[ ]*", RegexOption.IGNORE_CASE).replace(t) {
                if ('\n' in sign) sign else "$sign "
            }
        t = t.replace(Regex(" +\n"), "\n")
        // A letter after a sign that ends a sentence, or on a new line, is a capital.
        return Regex("((?<![ap]\\.m)[.?!]\\s+|\\n\\s*)(\\p{Ll})").replace(t.trimEnd(' ')) {
            it.groupValues[1] + it.groupValues[2].uppercase()
        }
    }

    /**
     * [said] put on the end of [before]. The [first] thing said carries on from what is there; each one after it is a
     * sentence of its own, as the speaker paused.
     */
    fun join(before: String, said: String, first: Boolean): String {
        val new = said.trim(' ')
        if (new.isEmpty()) return before
        val cap = new.replaceFirstChar { it.uppercase() }
        if (before.isBlank()) return cap
        val kept = before.trimEnd(' ')
        val last = kept.last()
        return when {
            new.first() in ".,?!\n" -> kept + new
            last == '\n' -> kept + cap
            last in ".?!…" -> "$kept $cap"
            first || last == ',' -> "$kept $new"
            else -> "$kept. $cap"
        }
    }
}
