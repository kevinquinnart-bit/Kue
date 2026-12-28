// v2026.12.28
package art.kquinn.kuetools

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What KueTools shows on KuePhone's home screen (see [KuePanelProvider]): "Tools", the torch switched on and off from
 * there, then the calculator, compass and spirit level, each opening KueTools at that tool.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("tools" to "Tools")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "tools") return emptyList()
        watch(context)
        return listOf(
            PanelRow("line", "Torch", if (torchOn) "On" else "Off", "torch"),
            PanelRow("button", "Calculator", "", "open:calc"),
            PanelRow("button", "Compass", "", "open:compass"),
            PanelRow("button", "Level", "", "open:level"),
        )
    }

    fun act(context: Context, action: String): String? {
        if (action != "torch") return null
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = light(cm) ?: return "This phone has no light"
        watch(context)
        val want = !torchOn
        return runCatching {
            cm.setTorchMode(id, want)
            torchOn = want
            if (want) "Torch on" else "Torch off"
        }
            .getOrElse { "The light is busy. Another app may be using the camera." }
    }

    /** The back camera's light, or any. */
    private fun light(cm: CameraManager): String? = runCatching {
        cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
        }
            ?: cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
    }
        .getOrNull()

    /**
     * Whether the phone's torch is lit, from here or anywhere else. One lit from here goes out when KueTools closes.
     * Asks Android, which answers in a moment: not for the main thread.
     */
    fun torchIsLit(context: Context): Boolean {
        val thread = HandlerThread("torch").apply { start() }
        val lit = AtomicBoolean()
        val heard =
            object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(camera: String, on: Boolean) {
                    if (on) lit.set(true)
                }
            }
        runCatching {
            val cameras = context.getSystemService(CameraManager::class.java)
            cameras.registerTorchCallback(heard, Handler(thread.looper))
            SystemClock.sleep(300)
            cameras.unregisterTorchCallback(heard)
        }
        thread.quitSafely()
        return lit.get()
    }

    /** Whether the torch is on, kept up to date by Android once asked. */
    @Volatile private var torchOn = false
    private var watching = false

    private fun watch(context: Context) {
        if (watching) return
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = light(cm) ?: return
        runCatching {
            cm.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == id) torchOn = enabled
                    }
                },
                Handler(Looper.getMainLooper()),
            )
            watching = true
        }
    }

    /** A tool asked for from KuePhone's panel, waiting for the screen to open it. */
    var asked by mutableStateOf<String?>(null)

    fun opened(intent: Intent?) {
        val where = intent?.getStringExtra(KuePanelProvider.OPEN) ?: return
        intent.removeExtra(KuePanelProvider.OPEN)
        if (where.isNotEmpty()) asked = where
    }
}
