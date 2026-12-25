// v2026.12.25
package kue.parts

import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive

/** Videos and sound, played by the iPhone's own player. */
fun film() {}

/** Sound is heard even with the phone's ring switch off, as for any film or song. */
internal fun aloud() {
    val session = AVAudioSession.sharedInstance()
    session.setCategory(AVAudioSessionCategoryPlayback, null)
    session.setActive(true, null)
}
