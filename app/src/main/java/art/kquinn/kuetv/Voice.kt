// v2026.12.24
package art.kquinn.kuetv

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Searching by voice. Where the device lends its speech recognition to apps (a phone, a Google TV), the mic on Search
 * listens there. Fire TV keeps its remote's mic for Alexa, so a Fire TV is searched from KueTV on the phone: what is
 * said there is sent over the Wi-Fi and the TV opens Search with those words.
 */
object VoiceSearch {
    /**
     * Words sent to search for, waiting for the main screen; [asks] goes up with each, so the same words twice search
     * twice.
     */
    var pending by mutableStateOf<String?>(null)
    var asks by mutableIntStateOf(0)
        private set

    fun ask(words: String) {
        pending = words
        asks++
    }

    /** Whether this device listens for an app. */
    fun available(context: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false) ||
            runCatching { context.packageManager.queryIntentActivities(listen(), 0).isNotEmpty() }.getOrDefault(false)

    fun listen(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a channel, film or series")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    /** "search for Match of the Day", "find Gladiator", "play BBC One": the words to look for. */
    fun cleaned(said: String): String =
        said
            .trim()
            .replace(
                Regex(
                    "^(please\\s+)?(search( for)?|find|look( for| up)?|play|watch|put on|show( me)?)\\s+",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(Regex("\\s+(please|on kue ?tv)$", RegexOption.IGNORE_CASE), "")
            // "a programme called A Place in the Sun": just the name.
            .replace(
                Regex(
                    "^(an? |the )?(tv |television )?(programme|program|film|movie|series|show|channel)\\s+(called|named)\\s+",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .trim()
}

/**
 * Listening inside KueTV, with KueTV's own card, rather than through Google's voice box. The device's own speech
 * recognition is used directly: the words show on the card as they are heard, and it stops by itself when the speaking
 * stops. Back stops it.
 */
object VoiceListen {
    var on by mutableStateOf(false)
        private set

    /** What has been heard so far. */
    var heard by mutableStateOf("")
        private set

    /** How loud the microphone is now, 0 to 1, for the card's mic. */
    var level by mutableStateOf(0f)
        private set

    private var rec: SpeechRecognizer? = null
    private var loudest = -100f

    fun start(context: Context, onWords: (String) -> Unit) {
        stop()
        val r = runCatching {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
            .getOrElse {
                Report.note("Voice", "couldn't start listening: " + it.javaClass.simpleName)
                kueToast(context, "This device wouldn't listen.")
                return
            }
        rec = r
        heard = ""
        level = 0f
        loudest = -100f
        on = true
        r.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Report.note("Voice", "listening")
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    if (rmsdB > loudest) loudest = rmsdB
                    level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onPartialResults(partial: Bundle?) {
                    partial
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { heard = it }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onResults(results: Bundle?) {
                    val said =
                        results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                            .ifBlank { heard }
                    val words = VoiceSearch.cleaned(said)
                    Report.note(
                        "Voice",
                        (if (words.isEmpty()) "nothing heard" else "heard \"$words\"") +
                            " (loudest " +
                            loudest.toInt() +
                            ")",
                    )
                    stop()
                    if (words.isNotEmpty()) onWords(words)
                    else kueToast(context, "Didn't catch that. Try again, speaking towards the TV.")
                }

                override fun onError(error: Int) {
                    Report.note("Voice", "stopped: error $error (loudest " + loudest.toInt() + ")")
                    stop()
                    kueToast(
                        context,
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "Didn't catch that. Try again, speaking towards the TV."
                            SpeechRecognizer.ERROR_AUDIO ->
                                "The microphone gave no sound. If the TV has a microphone switch, check it is on."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                            SpeechRecognizer.ERROR_SERVER ->
                                "Listening needs the internet, which isn't answering. Try again in a moment."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                "The voice part of the device is busy. Try again in a moment."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "KueTV hasn't been allowed the microphone."
                            else -> "Listening stopped. Try again."
                        },
                    )
                }
            }
        )
        runCatching {
            r.startListening(
                VoiceSearch.listen()
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            )
        }
            .onFailure {
                Report.note("Voice", "couldn't start listening: " + it.javaClass.simpleName)
                stop()
                kueToast(context, "This device wouldn't listen.")
            }
    }

    fun stop() {
        rec?.let { r ->
            runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
        rec = null
        on = false
        level = 0f
    }
}

/** Listens once and hands over what was heard; null when this device can't listen for an app. */
@Composable
fun rememberVoice(onWords: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val can = remember { VoiceSearch.available(context) }
    // Inside KueTV where the device lends its recognition to apps; Google's voice box only where it doesn't.
    val inApp = remember { runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            val words = VoiceSearch.cleaned(said)
            Report.note(
                "Voice",
                (if (words.isEmpty()) "nothing heard" else "heard \"$words\"") +
                    " (answer " +
                    result.resultCode +
                    (if (result.data == null) ", no words sent back" else "") +
                    ")",
            )
            if (words.isNotEmpty()) onWords(words)
        }
    // The microphone asked for once, the first time; the TV or phone shows its own question.
    val allow =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            Report.note("Voice", "microphone " + if (ok) "allowed" else "not allowed")
            if (ok) VoiceListen.start(context, onWords)
            else kueToast(context, "KueTV needs the microphone to listen. Allow it when asked.")
        }
    if (!can) return null
    return {
        if (inApp) {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                VoiceListen.start(context, onWords)
            else allow.launch(Manifest.permission.RECORD_AUDIO)
        } else
            runCatching { launcher.launch(VoiceSearch.listen()) }
                .onFailure {
                    Report.note("Voice", "couldn't listen: " + it.javaClass.simpleName)
                    kueToast(context, "This device wouldn't listen.")
                }
    }
}
