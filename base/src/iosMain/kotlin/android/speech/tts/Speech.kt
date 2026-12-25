// v2026.12.25
package android.speech.tts

import android.content.Context
import android.os.Bundle
import android.os.Handler
import java.util.Locale
import kotlinx.cinterop.ObjCSignatureOverride
import kue.base.Phone
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesisVoiceQualityEnhanced
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.setActive
import platform.darwin.NSObject

abstract class UtteranceProgressListener {
    abstract fun onStart(utteranceId: String?)

    abstract fun onDone(utteranceId: String?)

    abstract fun onError(utteranceId: String?)

    open fun onError(utteranceId: String?, code: Int) = onError(utteranceId)

    open fun onStop(utteranceId: String?, interrupted: Boolean) {}

    open fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {}
}

class Voice internal constructor(internal val of: AVSpeechSynthesisVoice) {
    val name: String
        get() = of.name

    val locale: Locale
        get() = Locale.forLanguageTag(of.language)

    val quality: Int
        get() = if (of.quality == AVSpeechSynthesisVoiceQualityEnhanced) QUALITY_VERY_HIGH else QUALITY_NORMAL

    val isNetworkConnectionRequired: Boolean
        get() = false

    val features: Set<String>
        get() = emptySet()

    companion object {
        const val QUALITY_NORMAL = 300
        const val QUALITY_HIGH = 400
        const val QUALITY_VERY_HIGH = 500
    }
}

/** The iPhone's own voice, reading words aloud. */
class TextToSpeech(context: Context, private val ready: OnInitListener) {
    constructor(context: Context, ready: OnInitListener, engine: String?) : this(context, ready)

    fun interface OnInitListener {
        fun onInit(status: Int)
    }

    private val mouth = AVSpeechSynthesizer()
    private var told: UtteranceProgressListener? = null
    private var rate = 1f
    private var pitch = 1f
    private var tongue = "en-GB"
    private val names = HashMap<AVSpeechUtterance, String?>()
    private val ears = Ears()

    var voice: Voice? = null

    var language: Locale
        get() = Locale.forLanguageTag(tongue)
        set(to) {
            setLanguage(to)
        }

    val voices: Set<Voice>
        get() =
            AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>().map { Voice(it) }.toSet()

    val isSpeaking: Boolean
        get() = mouth.speaking

    val defaultEngine: String
        get() = "apple"

    init {
        mouth.delegate = ears
        Handler().post { ready.onInit(SUCCESS) }
    }

    fun setLanguage(to: Locale): Int {
        tongue = to.toLanguageTag()
        return LANG_COUNTRY_AVAILABLE
    }

    fun isLanguageAvailable(to: Locale): Int = LANG_COUNTRY_AVAILABLE

    fun setSpeechRate(to: Float): Int {
        rate = to
        return SUCCESS
    }

    fun setPitch(to: Float): Int {
        pitch = to
        return SUCCESS
    }

    fun setOnUtteranceProgressListener(to: UtteranceProgressListener?): Int {
        told = to
        return SUCCESS
    }

    fun setAudioAttributes(to: Any?): Int = SUCCESS

    fun speak(words: CharSequence, how: Int, more: Bundle?, name: String?): Int {
        Phone.onMain {
            if (how == QUEUE_FLUSH) hush()
            // Reading goes on with the phone switched to silent, as a player's does.
            AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, null)
            AVAudioSession.sharedInstance().setActive(true, null)
            val u = AVSpeechUtterance.speechUtteranceWithString(words.toString())
            u.voice = voice?.of ?: AVSpeechSynthesisVoice.voiceWithLanguage(tongue)
            // Half is an ordinary pace here, and what is over it runs away much faster.
            u.rate = if (rate <= 1f) 0.5f * rate else (0.5f + (rate - 1f) * 0.13f).coerceAtMost(0.75f)
            u.pitchMultiplier = pitch.coerceIn(0.5f, 2f)
            names[u] = name
            mouth.speakUtterance(u)
        }
        return SUCCESS
    }

    private fun hush() {
        names.clear()
        mouth.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }

    fun stop(): Int {
        Phone.onMain { hush() }
        return SUCCESS
    }

    fun shutdown() {
        stop()
        told = null
    }

    private inner class Ears : NSObject(), AVSpeechSynthesizerDelegateProtocol {
        @ObjCSignatureOverride
        override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didStartSpeechUtterance: AVSpeechUtterance) {
            if (didStartSpeechUtterance in names) told?.onStart(names[didStartSpeechUtterance])
        }

        @ObjCSignatureOverride
        override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) {
            if (didFinishSpeechUtterance !in names) return
            val name = names.remove(didFinishSpeechUtterance)
            told?.onDone(name)
        }
    }

    companion object {
        const val SUCCESS = 0
        const val ERROR = -1
        const val QUEUE_FLUSH = 0
        const val QUEUE_ADD = 1
        const val LANG_AVAILABLE = 0
        const val LANG_COUNTRY_AVAILABLE = 1
        const val LANG_MISSING_DATA = -1
        const val LANG_NOT_SUPPORTED = -2

        fun getMaxSpeechInputLength(): Int = 4000
    }
}
