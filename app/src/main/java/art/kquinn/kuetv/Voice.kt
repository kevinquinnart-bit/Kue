package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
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
 * Searching by voice (Kevin, 16 December 2026: "we need to add a voice search or command to the app"). Where the
 * device lends its speech recognition to apps (a phone, a Google TV), the mic on Search listens there. Fire TV keeps
 * its remote's mic for Alexa, so a Fire TV is searched from KueTV on the phone: what is said there is sent over the
 * Wi-Fi and the TV opens Search with those words.
 */
object VoiceSearch {
    /** Words sent to search for, waiting for the main screen; [asks] goes up with each, so the same words twice search twice. */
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

    fun listen(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a channel, film or series")
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    /** "search for Match of the Day", "find Gladiator", "play BBC One": the words to look for. */
    fun cleaned(said: String): String =
        said.trim().replace(Regex("^(please\\s+)?(search( for)?|find|look( for| up)?|play|watch|put on|show( me)?)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(please|on kue ?tv)$", RegexOption.IGNORE_CASE), "").trim()
}

/** Listens once and hands over what was heard; null when this device can't listen for an app. */
@Composable
fun rememberVoice(onWords: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val can = remember { VoiceSearch.available(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        val words = VoiceSearch.cleaned(said)
        Report.note("Voice", (if (words.isEmpty()) "nothing heard" else "heard \"$words\"") + " (answer " + result.resultCode + (if (result.data == null) ", no words sent back" else "") + ")")
        if (words.isNotEmpty()) onWords(words)
    }
    if (!can) return null
    return {
        runCatching { launcher.launch(VoiceSearch.listen()) }.onFailure {
            Report.note("Voice", "couldn't listen: " + it.javaClass.simpleName)
            kueToast(context, "This device wouldn't listen.")
        }
    }
}
