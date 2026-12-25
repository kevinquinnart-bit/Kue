// v2026.12.25
package kue.parts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.result.ActivityResult
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeUIViewController
import kue.base.Doors
import kue.base.Permissions
import kue.base.Phone
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionDenied
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.UIKit.UISheetPresentationControllerDetent
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.sheetPresentationController

/** Listening: the words the person says, for a search box or a question. */
fun speech() {
    val sound = AVAudioSession.sharedInstance()
    Permissions.ways["android.permission.RECORD_AUDIO"] =
        Permissions.Way(
            { sound.recordPermission() == AVAudioSessionRecordPermissionGranted },
            { sound.recordPermission() == AVAudioSessionRecordPermissionDenied },
            { done -> sound.requestRecordPermission { yes -> Phone.onMain { done(yes) } } },
        )
    Permissions.ways["kue.permission.LISTEN"] =
        Permissions.Way({ Ears.allowed }, { Ears.refused }) { done ->
            SFSpeechRecognizer.requestAuthorization { Phone.onMain { done(Ears.allowed) } }
        }
    Doors.asking[RecognizerIntent.ACTION_RECOGNIZE_SPEECH] = { how, done -> Listening(how, done).open() }
}

private object Ears {
    val allowed
        get() =
            SFSpeechRecognizer.authorizationStatus() ==
                SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized

    val refused
        get() =
            SFSpeechRecognizer.authorizationStatus() ==
                SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusDenied
}

/** A sheet at the foot of the screen that shows the words as they are heard, and goes when the speaking stops. */
private class Listening(private val how: Intent, private val done: (ActivityResult) -> Unit) : RecognitionListener {
    private val by = SpeechRecognizer.createSpeechRecognizer(Phone.app)
    private var heard by mutableStateOf("")
    private var wrong by mutableStateOf("")
    private var level by mutableFloatStateOf(0f)
    private var page: UIViewController? = null
    private var over = false

    fun open() = Phone.onMain {
        val p =
            ComposeUIViewController({ enforceStrictPlistSanityCheck = false }) {
                val size by animateFloatAsState(0.7f + 0.3f * level)
                Column(
                    Modifier.fillMaxSize().background(PAGE).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val words = heard.ifEmpty { how.getStringExtra(RecognizerIntent.EXTRA_PROMPT) ?: "Say it" }
                    Text(
                        wrong.ifEmpty { words },
                        color = if (heard.isEmpty()) SOFT else Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Canvas(Modifier.size(96.dp)) {
                        drawCircle(ACCENT.copy(alpha = 0.18f), this.size.minDimension / 2 * size)
                        val u = this.size.minDimension / 24
                        val at = Offset(center.x - 3 * u, center.y - 7 * u)
                        drawRoundRect(ACCENT, at, Size(6 * u, 9 * u), CornerRadius(3 * u))
                        drawArc(
                            ACCENT,
                            0f,
                            180f,
                            false,
                            Offset(center.x - 5 * u, center.y - 6 * u),
                            Size(10 * u, 10 * u),
                            style = Stroke(1.4f * u, cap = StrokeCap.Round),
                        )
                        drawLine(
                            ACCENT,
                            center + Offset(0f, 4 * u),
                            center + Offset(0f, 7 * u),
                            1.4f * u,
                            StrokeCap.Round,
                        )
                    }
                    Text(
                        if (wrong.isEmpty()) "Stop" else "Close",
                        Modifier.clickable { close(null) }.padding(12.dp),
                        color = ACCENT,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        p.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
        p.sheetPresentationController?.let {
            it.detents = listOf(UISheetPresentationControllerDetent.mediumDetent())
            it.prefersGrabberVisible = true
        }
        page = p
        Phone.present(p)
        by.setRecognitionListener(this)
        by.startListening(how)
        watch()
    }

    /** Pulled down by the person, the sheet goes without a word. */
    private fun watch() {
        Handler(Looper.getMainLooper()).postDelayed({ look() }, 700)
    }

    private fun look() {
        if (over) return
        if (page?.presentingViewController == null) close(null) else watch()
    }

    private fun close(words: String?) {
        if (over) return
        over = true
        by.destroy()
        val said =
            if (words == null) ActivityResult(Activity.RESULT_CANCELED, null)
            else
                ActivityResult(
                    Activity.RESULT_OK,
                    Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(words)),
                )
        val p = page
        page = null
        if (p?.presentingViewController == null) done(said) else p.dismissViewControllerAnimated(true) { done(said) }
    }

    override fun onReadyForSpeech(params: Bundle?) {}

    override fun onBeginningOfSpeech() {}

    override fun onRmsChanged(rmsdB: Float) {
        level = ((rmsdB + 2) / 12).coerceIn(0f, 1f)
    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        level = 0f
    }

    override fun onPartialResults(partial: Bundle?) {
        partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard = it }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onResults(results: Bundle?) =
        close(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())

    override fun onError(error: Int) {
        level = 0f
        wrong =
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    "Not allowed to listen yet. Allow the microphone and Speech Recognition in the iPhone's Settings."
                SpeechRecognizer.ERROR_NETWORK -> "Listening needs the internet, which isn't answering."
                SpeechRecognizer.ERROR_AUDIO -> "The microphone gave no sound."
                else -> "Didn't catch that."
            }
    }

    private companion object {
        val PAGE = Color(0xFF0E1626)
        val SOFT = Color(0xFFB9C2D3)
        val ACCENT = Color(0xFFFFD23F)
    }
}
