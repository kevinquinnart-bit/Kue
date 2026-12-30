// v2026.12.30
package android.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import java.io.File
import kue.base.Res
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionPortBluetoothA2DP
import platform.AVFAudio.AVAudioSessionPortBluetoothHFP
import platform.AVFAudio.AVAudioSessionPortBluetoothLE
import platform.AVFAudio.AVAudioSessionPortDescription
import platform.AVFAudio.AVAudioSessionPortHeadphones
import platform.AVFAudio.AVAudioSessionPortUSBAudio
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.currentRoute
import platform.AVFAudio.otherAudioPlaying
import platform.AVFAudio.outputVolume
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.darwin.NSObjectProtocol

class AudioAttributes private constructor(val usage: Int, val contentType: Int) {
    class Builder {
        private var usage = 0
        private var kind = 0

        fun setUsage(to: Int): Builder = apply { usage = to }

        fun setContentType(to: Int): Builder = apply { kind = to }

        fun setFlags(to: Int): Builder = this

        fun build(): AudioAttributes = AudioAttributes(usage, kind)
    }

    companion object {
        const val USAGE_UNKNOWN = 0
        const val USAGE_MEDIA = 1
        const val USAGE_VOICE_COMMUNICATION = 2
        const val USAGE_ALARM = 4
        const val USAGE_NOTIFICATION = 5
        const val USAGE_NOTIFICATION_RINGTONE = 6
        const val USAGE_ASSISTANCE_NAVIGATION_GUIDANCE = 12
        const val USAGE_ASSISTANCE_SONIFICATION = 13
        const val USAGE_ASSISTANT = 16
        const val CONTENT_TYPE_SPEECH = 1
        const val CONTENT_TYPE_MUSIC = 2
        const val CONTENT_TYPE_MOVIE = 3
        const val CONTENT_TYPE_SONIFICATION = 4
    }
}

class AudioFocusRequest private constructor(internal val told: AudioManager.OnAudioFocusChangeListener?) {
    class Builder(how: Int) {
        private var told: AudioManager.OnAudioFocusChangeListener? = null

        fun setAudioAttributes(to: AudioAttributes): Builder = this

        fun setAcceptsDelayedFocusGain(to: Boolean): Builder = this

        fun setWillPauseWhenDucked(to: Boolean): Builder = this

        fun setOnAudioFocusChangeListener(to: AudioManager.OnAudioFocusChangeListener): Builder = apply { told = to }

        fun setOnAudioFocusChangeListener(to: AudioManager.OnAudioFocusChangeListener, by: Handler): Builder = apply {
            told = to
        }

        fun build(): AudioFocusRequest = AudioFocusRequest(told)
    }
}

/** Where sound comes out. */
class AudioDeviceInfo internal constructor(private val port: AVAudioSessionPortDescription) {
    val isSink = true
    val isSource = false

    val id: Int
        get() = port.UID.hashCode()

    val productName: CharSequence
        get() = port.portName

    val type: Int
        get() =
            when (port.portType) {
                AVAudioSessionPortHeadphones -> TYPE_WIRED_HEADPHONES
                AVAudioSessionPortUSBAudio -> TYPE_USB_HEADSET
                AVAudioSessionPortBluetoothA2DP -> TYPE_BLUETOOTH_A2DP
                AVAudioSessionPortBluetoothHFP -> TYPE_BLUETOOTH_SCO
                AVAudioSessionPortBluetoothLE -> TYPE_BLE_HEADSET
                else -> TYPE_BUILTIN_SPEAKER
            }

    companion object {
        const val TYPE_BUILTIN_EARPIECE = 1
        const val TYPE_BUILTIN_SPEAKER = 2
        const val TYPE_WIRED_HEADSET = 3
        const val TYPE_WIRED_HEADPHONES = 4
        const val TYPE_BLUETOOTH_SCO = 7
        const val TYPE_BLUETOOTH_A2DP = 8
        const val TYPE_HDMI = 9
        const val TYPE_USB_HEADSET = 22
        const val TYPE_BLE_HEADSET = 26
        const val TYPE_BLE_SPEAKER = 27
    }
}

abstract class AudioDeviceCallback {
    open fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {}

    open fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {}
}

/** The phone's sound. Only the person can set how loud an iPhone is, with its buttons. */
class AudioManager {
    fun interface OnAudioFocusChangeListener {
        fun onAudioFocusChange(focus: Int)
    }

    private val watched = HashMap<AudioDeviceCallback, NSObjectProtocol>()

    val spatializer = Spatializer()
    var mode = MODE_NORMAL
    var isSpeakerphoneOn = false
    var isMicrophoneMute = false
    val ringerMode = RINGER_MODE_NORMAL

    val isMusicActive: Boolean
        get() = AVAudioSession.sharedInstance().otherAudioPlaying

    fun getStreamMaxVolume(stream: Int): Int = STEPS

    fun getStreamMinVolume(stream: Int): Int = 0

    fun getStreamVolume(stream: Int): Int = (AVAudioSession.sharedInstance().outputVolume * STEPS + 0.5f).toInt()

    fun setStreamVolume(stream: Int, to: Int, flags: Int) {}

    fun adjustStreamVolume(stream: Int, way: Int, flags: Int) {}

    fun adjustVolume(way: Int, flags: Int) {}

    fun isStreamMute(stream: Int): Boolean = getStreamVolume(stream) == 0

    fun requestAudioFocus(how: AudioFocusRequest): Int = AUDIOFOCUS_REQUEST_GRANTED

    fun abandonAudioFocusRequest(how: AudioFocusRequest): Int = AUDIOFOCUS_REQUEST_GRANTED

    fun getDevices(which: Int): Array<AudioDeviceInfo> =
        AVAudioSession.sharedInstance()
            .currentRoute
            .outputs
            .filterIsInstance<AVAudioSessionPortDescription>()
            .map { AudioDeviceInfo(it) }
            .toTypedArray()

    fun registerAudioDeviceCallback(told: AudioDeviceCallback, by: Handler?) {
        var was = getDevices(GET_DEVICES_OUTPUTS)
        told.onAudioDevicesAdded(was)
        watched[told] =
            NSNotificationCenter.defaultCenter.addObserverForName(
                AVAudioSessionRouteChangeNotification,
                null,
                NSOperationQueue.mainQueue,
            ) {
                val now = getDevices(GET_DEVICES_OUTPUTS)
                val fresh = now.filter { n -> was.none { it.id == n.id } }
                val gone = was.filter { o -> now.none { it.id == o.id } }
                was = now
                if (gone.isNotEmpty()) told.onAudioDevicesRemoved(gone.toTypedArray())
                if (fresh.isNotEmpty()) told.onAudioDevicesAdded(fresh.toTypedArray())
            }
    }

    fun unregisterAudioDeviceCallback(told: AudioDeviceCallback) {
        watched.remove(told)?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
    }

    companion object {
        /** Never told of here: a reader or player listens for headphones pulled out itself. */
        const val ACTION_AUDIO_BECOMING_NOISY = "android.media.AUDIO_BECOMING_NOISY"
        private const val STEPS = 16
        const val STREAM_VOICE_CALL = 0
        const val STREAM_SYSTEM = 1
        const val STREAM_RING = 2
        const val STREAM_MUSIC = 3
        const val STREAM_ALARM = 4
        const val STREAM_NOTIFICATION = 5
        const val STREAM_DTMF = 8
        const val ADJUST_LOWER = -1
        const val ADJUST_SAME = 0
        const val ADJUST_RAISE = 1
        const val FLAG_SHOW_UI = 1
        const val AUDIOFOCUS_GAIN = 1
        const val AUDIOFOCUS_GAIN_TRANSIENT = 2
        const val AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK = 3
        const val AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE = 4
        const val AUDIOFOCUS_LOSS = -1
        const val AUDIOFOCUS_LOSS_TRANSIENT = -2
        const val AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3
        const val AUDIOFOCUS_REQUEST_GRANTED = 1
        const val AUDIOFOCUS_REQUEST_FAILED = 0
        const val MODE_NORMAL = 0
        const val MODE_IN_COMMUNICATION = 3
        const val RINGER_MODE_SILENT = 0
        const val RINGER_MODE_VIBRATE = 1
        const val RINGER_MODE_NORMAL = 2
        const val GET_DEVICES_OUTPUTS = 2
    }
}

/** Sound from all round, which an iPhone does by itself with the headphones that can. */
class Spatializer {
    val immersiveAudioLevel = SPATIALIZER_IMMERSIVE_LEVEL_NONE
    val isEnabled = false
    val isAvailable = false

    companion object {
        const val SPATIALIZER_IMMERSIVE_LEVEL_NONE = 0
    }
}

/** Short sounds, ready to play at once. */
class SoundPool private constructor() {
    private val all = HashMap<Int, AVAudioPlayer>()
    private var told: OnLoadCompleteListener? = null

    fun interface OnLoadCompleteListener {
        fun onLoadComplete(pool: SoundPool, id: Int, status: Int)
    }

    fun setOnLoadCompleteListener(to: OnLoadCompleteListener?) {
        told = to
    }

    fun load(path: String, priority: Int): Int = keep(NSURL.fileURLWithPath(path))

    fun load(context: Context, id: Int, priority: Int): Int =
        keep(NSURL.fileURLWithPath(Res.inside("raw/" + Res.raws.getValue(id)).path))

    private fun keep(at: NSURL): Int {
        if (!File(at.path.orEmpty()).exists()) return 0
        val p = AVAudioPlayer(at, null)
        p.prepareToPlay()
        val id = all.size + 1
        all[id] = p
        Handler().post { told?.onLoadComplete(this, id, 0) }
        return id
    }

    fun play(id: Int, left: Float, right: Float, priority: Int, loop: Int, rate: Float): Int {
        val p = all[id] ?: return 0
        p.volume = (left + right) / 2
        p.numberOfLoops = loop.toLong()
        p.setCurrentTime(0.0)
        return if (p.play()) id else 0
    }

    fun stop(id: Int) {
        all[id]?.stop()
    }

    fun setVolume(id: Int, left: Float, right: Float) {
        all[id]?.volume = (left + right) / 2
    }

    fun release() {
        for (p in all.values) p.stop()
        all.clear()
    }

    class Builder {
        fun setMaxStreams(to: Int): Builder = this

        fun setAudioAttributes(to: AudioAttributes): Builder = this

        fun build(): SoundPool = SoundPool()
    }
}

/** An iPhone's ringtone can only be chosen in its own Settings. */
object RingtoneManager {
    const val TYPE_RINGTONE = 1
    const val TYPE_NOTIFICATION = 2
    const val TYPE_ALARM = 4
    const val ACTION_RINGTONE_PICKER = "android.intent.action.RINGTONE_PICKER"

    fun getDefaultUri(type: Int): Uri? = null

    fun getActualDefaultRingtoneUri(context: Context, type: Int): Uri? = null

    fun setActualDefaultRingtoneUri(context: Context, type: Int, to: Uri?) {}
}
