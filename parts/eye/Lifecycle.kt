// v2026.12.31
package androidx.camera.lifecycle

import android.content.Context
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.UseCase
import androidx.lifecycle.LifecycleOwner
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kue.parts.eye.Eye

/** Opens the camera for something the app does with each picture. An iPhone stops it itself while the app is away. */
class ProcessCameraProvider private constructor() {
    private var open: Pair<Eye, List<UseCase>>? = null

    fun bindToLifecycle(owner: LifecycleOwner, which: CameraSelector, vararg uses: UseCase): Camera {
        unbindAll()
        val eye = Eye(near = false)
        open = eye to uses.toList()
        val looks = uses.filterIsInstance<ImageAnalysis>()
        eye.open(which.front, Eye.For.FRAMES, onFrame = { p -> if (looks.isEmpty()) p.close() else looks.first().seen(p) })
        return Camera(eye)
    }

    fun unbind(vararg uses: UseCase) {
        if (open?.second?.any { it in uses } == true) unbindAll()
    }

    fun unbindAll() {
        open?.first?.close()
        open = null
    }

    companion object {
        private val one = ProcessCameraProvider()

        fun getInstance(context: Context): ListenableFuture<ProcessCameraProvider> = Futures.immediateFuture(one)
    }
}
