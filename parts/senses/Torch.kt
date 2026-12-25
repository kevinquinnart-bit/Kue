// v2026.12.25
package android.hardware.camera2

import android.os.Handler
import java.util.concurrent.CopyOnWriteArrayList
import kue.base.Phone
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureTorchModeOff
import platform.AVFoundation.AVCaptureTorchModeOn
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.hasTorch
import platform.AVFoundation.setTorchModeOnWithLevel
import platform.AVFoundation.torchMode

open class CameraAccessException(message: String) : Exception(message)

class CameraCharacteristics internal constructor() {
    class Key<T : Any> internal constructor(internal val value: T)

    @Suppress("UNCHECKED_CAST") operator fun <T : Any> get(what: Key<T>): T? = what.value

    companion object {
        val FLASH_INFO_AVAILABLE = Key(true)
        val LENS_FACING = Key(1)
        val FLASH_INFO_STRENGTH_MAXIMUM_LEVEL = Key(20)
        const val LENS_FACING_FRONT = 0
        const val LENS_FACING_BACK = 1
    }
}

/** The camera's light, and nothing else of the camera. */
class CameraManager internal constructor() {
    private val camera = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)?.takeIf { it.hasTorch }
    private val told = CopyOnWriteArrayList<TorchCallback>()

    val cameraIdList: Array<String>
        get() = if (camera == null) emptyArray() else arrayOf("0")

    fun getCameraCharacteristics(id: String): CameraCharacteristics = CameraCharacteristics()

    private fun light(level: Float) {
        val c = camera ?: throw CameraAccessException("no light")
        if (!c.lockForConfiguration(null)) throw CameraAccessException("the light is busy")
        if (level <= 0f) c.torchMode = AVCaptureTorchModeOff
        else if (!c.setTorchModeOnWithLevel(level.coerceIn(0.05f, 1f), null)) c.torchMode = AVCaptureTorchModeOn
        c.unlockForConfiguration()
        Phone.onMain { for (t in told) t.onTorchModeChanged("0", level > 0) }
    }

    fun setTorchMode(id: String, on: Boolean) = light(if (on) 1f else 0f)

    fun turnOnTorchWithStrengthLevel(id: String, level: Int) = light(level / 20f)

    fun registerTorchCallback(to: TorchCallback, handler: Handler?) {
        told += to
        to.onTorchModeChanged("0", camera?.torchMode == AVCaptureTorchModeOn)
    }

    fun unregisterTorchCallback(to: TorchCallback) {
        told -= to
    }

    open class TorchCallback {
        open fun onTorchModeChanged(cameraId: String, enabled: Boolean) {}

        open fun onTorchModeUnavailable(cameraId: String) {}
    }
}
