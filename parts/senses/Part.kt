// v2026.12.25
package kue.parts

import android.content.Context
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import kue.base.Permissions
import kue.base.Phone
import kue.base.Services
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionDenied
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted

/** The phone's sensors, the camera's light and the microphone. */
fun senses() {
    Services.makers[SensorManager::class] = { SensorManager() }
    Services.makers[CameraManager::class] = { CameraManager() }
    Services.names[Context.SENSOR_SERVICE] = SensorManager::class
    Services.names[Context.CAMERA_SERVICE] = CameraManager::class
    val session = AVAudioSession.sharedInstance()
    Permissions.ways["android.permission.RECORD_AUDIO"] =
        Permissions.Way(
            { session.recordPermission() == AVAudioSessionRecordPermissionGranted },
            { session.recordPermission() == AVAudioSessionRecordPermissionDenied },
        ) { done ->
            session.requestRecordPermission { yes -> Phone.onMain { done(yes) } }
        }
}
