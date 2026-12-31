// v2026.12.31
package androidx.camera.core

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import kotlin.concurrent.Volatile
import kue.parts.eye.Eye

/** Which of the cameras. */
class CameraSelector private constructor(internal val front: Boolean) {
    class Builder {
        private var front = false

        fun requireLensFacing(to: Int): Builder = apply { front = to == LENS_FACING_FRONT }

        fun build(): CameraSelector = CameraSelector(front)
    }

    companion object {
        const val LENS_FACING_FRONT = 0
        const val LENS_FACING_BACK = 1
        val DEFAULT_BACK_CAMERA = CameraSelector(false)
        val DEFAULT_FRONT_CAMERA = CameraSelector(true)
    }
}

/** When a picture was taken, in billionths of a second, and how far it has to be turned to stand upright. */
class ImageInfo internal constructor(val timestamp: Long, val rotationDegrees: Int)

/** One picture from the camera, to be let go of when it has been looked at. */
class ImageProxy
internal constructor(
    val width: Int,
    val height: Int,
    val imageInfo: ImageInfo,
    val planes: Array<PlaneProxy>,
    private val drawn: () -> Bitmap,
    private val done: () -> Unit,
) {
    class PlaneProxy internal constructor(val buffer: ByteBuffer, val rowStride: Int, val pixelStride: Int)

    private var closed = false

    fun toBitmap(): Bitmap = drawn()

    fun close() {
        if (closed) return
        closed = true
        done()
        after?.invoke()
    }

    internal var after: (() -> Unit)? = null
}

/** Something the camera is used for. */
abstract class UseCase internal constructor()

/** Each picture as it comes, looked at by the app. One that comes while the last is still looked at is passed over. */
class ImageAnalysis private constructor() : UseCase() {
    fun interface Analyzer {
        fun analyze(image: ImageProxy)
    }

    @Volatile private var by: Pair<Executor, Analyzer>? = null
    @Volatile private var busy = false

    fun setAnalyzer(on: Executor, by: Analyzer) {
        this.by = on to by
    }

    fun clearAnalyzer() {
        by = null
    }

    internal fun seen(image: ImageProxy) {
        val (on, a) = by ?: return image.close()
        if (busy) return image.close()
        busy = true
        image.after = { busy = false }
        // Whoever looks may have gone in the meantime.
        runCatching { on.execute { a.analyze(image) } }.onFailure { image.close() }
    }

    class Builder {
        fun setBackpressureStrategy(to: Int): Builder = this

        fun setTargetRotation(to: Int): Builder = this

        fun setOutputImageFormat(to: Int): Builder = this

        fun build(): ImageAnalysis = ImageAnalysis()
    }

    companion object {
        const val STRATEGY_KEEP_ONLY_LATEST = 0
        const val STRATEGY_BLOCK_PRODUCER = 1
        const val OUTPUT_IMAGE_FORMAT_YUV_420_888 = 1
    }
}

class ImageCaptureException(val imageCaptureError: Int, message: String, cause: Throwable? = null) :
    Exception(message, cause)

object ImageCapture {
    const val ERROR_UNKNOWN = 0
    const val ERROR_CAPTURE_FAILED = 2

    abstract class OnImageCapturedCallback {
        open fun onCaptureStarted() {}

        open fun onCaptureSuccess(image: ImageProxy) {}

        open fun onError(e: ImageCaptureException) {}
    }
}

class CameraControl internal constructor(private val eye: Eye) {
    fun enableTorch(on: Boolean) = eye.light(on)

    fun setLinearZoom(to: Float) = eye.zoom(to)
}

class Camera internal constructor(eye: Eye) {
    val cameraControl = CameraControl(eye)
}
