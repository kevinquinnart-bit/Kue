// v2026.12.31
package androidx.camera.view

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executor
import kotlinx.cinterop.useContents
import kue.parts.eye.Eye
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIColor
import platform.UIKit.UIInterfaceOrientationUnknown
import platform.UIKit.UIView

/** The camera as a page looks through it, and what drives it. */
class LifecycleCameraController(context: Context) {
    internal val eye = Eye(near = true)
    private var photos = false
    private var open = false

    var cameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        set(to) {
            if (field == to) return
            field = to
            if (open) begin()
        }

    fun setEnabledUseCases(what: Int) {
        photos = what and IMAGE_CAPTURE != 0
    }

    fun bindToLifecycle(owner: LifecycleOwner) {
        open = true
        begin()
    }

    private fun begin() = eye.open(cameraSelector.front, if (photos) Eye.For.PHOTO else Eye.For.PAGE)

    fun unbind() {
        open = false
        eye.close()
    }

    fun setLinearZoom(to: Float) = eye.zoom(to)

    fun enableTorch(on: Boolean) = eye.light(on)

    fun takePicture(on: Executor, told: ImageCapture.OnImageCapturedCallback) = eye.photo { b ->
        on.execute {
            if (b == null) told.onError(ImageCaptureException(ImageCapture.ERROR_CAPTURE_FAILED, "no photo came"))
            else told.onCaptureSuccess(ImageProxy(b.width, b.height, ImageInfo(0, 0), emptyArray(), { b }, {}))
        }
    }

    companion object {
        const val IMAGE_CAPTURE = 1
        const val IMAGE_ANALYSIS = 2
        const val VIDEO_CAPTURE = 4
    }
}

/** Where on the page the camera is seen. */
class PreviewView(context: Context) : View(context) {
    enum class ImplementationMode {
        PERFORMANCE,
        COMPATIBLE,
    }

    enum class ScaleType {
        FILL_START,
        FILL_CENTER,
        FILL_END,
        FIT_START,
        FIT_CENTER,
        FIT_END,
    }

    var implementationMode = ImplementationMode.PERFORMANCE
    var scaleType = ScaleType.FILL_CENTER

    private val room = Room()

    override val native: UIView
        get() = room

    var controller: LifecycleCameraController? = null
        set(to) {
            field = to
            room.look(to?.eye)
        }

    /** What is seen now, as much of it as the page shows. */
    val bitmap: Bitmap?
        get() = room.bounds.useContents { controller?.eye?.picture(size.width, size.height) }

    private class Room : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
        private var eye: Eye? = null
        private var seen: AVCaptureVideoPreviewLayer? = null

        init {
            backgroundColor = UIColor.blackColor
            clipsToBounds = true
        }

        fun look(to: Eye?) {
            seen?.removeFromSuperlayer()
            eye = to
            seen =
                to?.let { AVCaptureVideoPreviewLayer(session = it.session) }?.also {
                    it.videoGravity = AVLayerVideoGravityResizeAspectFill
                    layer.addSublayer(it)
                }
            setNeedsLayout()
        }

        override fun layoutSubviews() {
            super.layoutSubviews()
            CATransaction.begin()
            CATransaction.setDisableActions(true)
            seen?.setFrame(bounds)
            CATransaction.commit()
            // The iPhone counts the ways up a page can be and the ways up a picture can be alike.
            val way = window?.windowScene?.interfaceOrientation ?: return
            if (way == UIInterfaceOrientationUnknown) return
            seen?.connection?.let { if (it.supportsVideoOrientation) it.videoOrientation = way }
            eye?.turned(way)
        }
    }
}
