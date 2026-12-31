// v2026.12.31
package android.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.lang.Runnable
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.cinterop.get
import kue.base.Permissions
import kue.base.Phone
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDuckOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSLocale
import platform.Speech.SFSpeechAudioBufferRecognitionRequest
import platform.Speech.SFSpeechRecognitionTask
import platform.Speech.SFSpeechRecognizer

object RecognizerIntent {
    const val ACTION_RECOGNIZE_SPEECH = "android.speech.action.RECOGNIZE_SPEECH"
    const val EXTRA_BIASING_STRINGS = "android.speech.extra.BIASING_STRINGS"
    const val EXTRA_CALLING_PACKAGE = "calling_package"
    const val EXTRA_ENABLE_FORMATTING = "android.speech.extra.ENABLE_FORMATTING"
    const val EXTRA_LANGUAGE = "android.speech.extra.LANGUAGE"
    const val EXTRA_LANGUAGE_MODEL = "android.speech.extra.LANGUAGE_MODEL"
    const val EXTRA_MAX_RESULTS = "android.speech.extra.MAX_RESULTS"
    const val EXTRA_PARTIAL_RESULTS = "android.speech.extra.PARTIAL_RESULTS"
    const val EXTRA_PREFER_OFFLINE = "android.speech.extra.PREFER_OFFLINE"
    const val EXTRA_PROMPT = "android.speech.extra.PROMPT"
    const val EXTRA_RESULTS = "android.speech.extra.RESULTS"
    const val EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS =
        "android.speech.extras.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS"
    const val EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS =
        "android.speech.extras.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS"
    const val FORMATTING_OPTIMIZE_QUALITY = "quality"
    const val LANGUAGE_MODEL_FREE_FORM = "free_form"
    const val LANGUAGE_MODEL_WEB_SEARCH = "web_search"
}

interface RecognitionListener {
    fun onReadyForSpeech(params: Bundle?)

    fun onBeginningOfSpeech()

    fun onRmsChanged(rmsdB: Float)

    fun onBufferReceived(buffer: ByteArray?)

    fun onEndOfSpeech()

    fun onError(error: Int)

    fun onResults(results: Bundle?)

    fun onPartialResults(partial: Bundle?)

    fun onEvent(eventType: Int, params: Bundle?)
}

/** The iPhone's own listening: words as they are heard, ending by itself when the speaking stops. */
class SpeechRecognizer private constructor(private val own: Boolean) {
    private val main = Handler(Looper.getMainLooper())
    private var told: RecognitionListener? = null
    private var engine: AVAudioEngine? = null
    private var asked: SFSpeechAudioBufferRecognitionRequest? = null
    private var task: SFSpeechRecognitionTask? = null
    private var heard = ""
    /** Goes up by one with each go, so nothing from an old one is taken for the new. */
    private var go = 0
    private var quiet = QUIET
    private var names: List<String> = emptyList()

    fun setRecognitionListener(to: RecognitionListener?) {
        told = to
    }

    fun startListening(how: Intent) {
        cancel()
        val mine = go
        Permissions.ask(listOf("android.permission.RECORD_AUDIO", LISTEN)) { said ->
            if (mine != go) return@ask
            quiet = how.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, QUIET)
            names = how.getStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS).orEmpty()
            if (said.values.all { it }) begin(how.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE) ?: "en-GB")
            else told?.onError(ERROR_INSUFFICIENT_PERMISSIONS)
        }
    }

    private fun begin(language: String) {
        val by = SFSpeechRecognizer(NSLocale(language))
        if (!by.available) return told?.onError(ERROR_NETWORK) ?: Unit
        val mine = go
        val ask = SFSpeechAudioBufferRecognitionRequest()
        ask.shouldReportPartialResults = true
        if (own) ask.requiresOnDeviceRecognition = true
        if (names.isNotEmpty()) ask.contextualStrings = names.take(100)
        val s = AVAudioSession.sharedInstance()
        was = s.category?.takeIf { it != AVAudioSessionCategoryRecord }
        s.setCategory(
            AVAudioSessionCategoryRecord,
            AVAudioSessionModeMeasurement,
            AVAudioSessionCategoryOptionDuckOthers,
            null,
        )
        s.setActive(true, null)
        val e = AVAudioEngine()
        val node = e.inputNode
        val kind = node.outputFormatForBus(0u)
        if (kind.sampleRate <= 0.0) {
            back()
            return told?.onError(ERROR_AUDIO) ?: Unit
        }
        node.installTapOnBus(0u, 2048u, kind) { buffer, _ ->
            buffer ?: return@installTapOnBus
            ask.appendAudioPCMBuffer(buffer)
            val loud = loudness(buffer)
            Phone.onMain { if (mine == go) told?.onRmsChanged(loud) }
        }
        e.prepare()
        if (!e.startAndReturnError(null)) {
            back()
            return told?.onError(ERROR_AUDIO) ?: Unit
        }
        engine = e
        asked = ask
        heard = ""
        told?.onReadyForSpeech(null)
        task =
            by.recognitionTaskWithRequest(ask) { result, error ->
                Phone.onMain {
                    if (mine == go)
                        hear(result?.bestTranscription?.formattedString, result?.final == true, error != null)
                }
            }
        wait(FIRST)
    }

    private fun hear(words: String?, last: Boolean, wrong: Boolean) {
        if (!words.isNullOrBlank()) {
            if (heard.isEmpty()) told?.onBeginningOfSpeech()
            if (words != heard) {
                heard = words
                told?.onPartialResults(bundle(words))
                wait(quiet)
            }
        }
        if (last || wrong) finish()
    }

    private val hush = Runnable {
        told?.onEndOfSpeech()
        if (heard.isEmpty()) finish()
        else {
            // The last words may still be on their way.
            hold()
            asked?.endAudio()
            main.postDelayed(late, 1500)
        }
    }

    private val late = Runnable { finish() }

    private fun wait(millis: Long) {
        main.removeCallbacks(hush)
        main.postDelayed(hush, millis)
    }

    private fun finish() {
        val words = heard
        val to = told
        cancel()
        if (words.isBlank()) to?.onError(ERROR_SPEECH_TIMEOUT) else to?.onResults(bundle(words))
    }

    private fun bundle(words: String) = Bundle().apply { putStringArrayList(RESULTS_RECOGNITION, arrayListOf(words)) }

    /** Lets the microphone go. */
    private fun hold() {
        val e = engine ?: return
        engine = null
        e.inputNode.removeTapOnBus(0u)
        e.stop()
        back()
    }

    private var was: String? = null

    /** What the app plays is heard again: an iPhone set only to listen makes no sound. */
    private fun back() {
        val s = AVAudioSession.sharedInstance()
        s.setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
        s.setCategory(was ?: AVAudioSessionCategoryPlayback, null)
    }

    fun stopListening() {
        main.removeCallbacks(hush)
        main.post(hush)
    }

    fun cancel() {
        go++
        main.removeCallbacks(hush)
        main.removeCallbacks(late)
        hold()
        task?.cancel()
        task = null
        asked = null
        heard = ""
    }

    fun destroy() {
        cancel()
        told = null
    }

    companion object {
        const val RESULTS_RECOGNITION = "results_recognition"
        const val ERROR_NETWORK_TIMEOUT = 1
        const val ERROR_NETWORK = 2
        const val ERROR_AUDIO = 3
        const val ERROR_SERVER = 4
        const val ERROR_CLIENT = 5
        const val ERROR_SPEECH_TIMEOUT = 6
        const val ERROR_NO_MATCH = 7
        const val ERROR_RECOGNIZER_BUSY = 8
        const val ERROR_INSUFFICIENT_PERMISSIONS = 9
        internal const val LISTEN = "kue.permission.LISTEN"
        /** How long nothing at all is waited for, and how long a pause ends the speaking. */
        private const val FIRST = 7000L
        private const val QUIET = 1600L

        fun isRecognitionAvailable(context: Context): Boolean = SFSpeechRecognizer(NSLocale("en-GB")).available

        fun createSpeechRecognizer(context: Context): SpeechRecognizer = SpeechRecognizer(false)

        /** Whether the iPhone can do it all by itself, with nothing sent to Apple. */
        fun isOnDeviceRecognitionAvailable(context: Context): Boolean =
            SFSpeechRecognizer(NSLocale("en-GB")).supportsOnDeviceRecognition

        fun createOnDeviceSpeechRecognizer(context: Context): SpeechRecognizer = SpeechRecognizer(true)

        /** From about -2, silence, to 10, as Android counts it. */
        private fun loudness(b: AVAudioPCMBuffer): Float {
            val floats = b.floatChannelData?.get(0) ?: return -2f
            val n = b.frameLength.toInt()
            if (n == 0) return -2f
            var sum = 0.0
            for (i in 0 until n) sum += floats[i].toDouble() * floats[i]
            val db = 20 * log10(sqrt(sum / n) + 1e-6)
            return ((db + 55) / 45 * 12 - 2).coerceIn(-2.0, 10.0).toFloat()
        }
    }
}
