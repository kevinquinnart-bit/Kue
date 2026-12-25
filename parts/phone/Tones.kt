// v2026.12.25
package android.media

import platform.AudioToolbox.AudioServicesPlaySystemSound

/** The sounds of a phone's keys: 0 to 9, then the star and the hash. */
class ToneGenerator(stream: Int, volume: Int) {
    fun startTone(which: Int, ms: Int): Boolean {
        AudioServicesPlaySystemSound((1200 + which).toUInt())
        return true
    }

    fun release() {}

    companion object {
        const val TONE_DTMF_S = 10
        const val TONE_DTMF_P = 11
    }
}
