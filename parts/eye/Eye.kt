// v2026.12.31
package kue.parts.eye

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.concurrent.Volatile
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.plus
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kue.base.synchronized
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureDevicePositionBack
import platform.AVFoundation.AVCaptureDevicePositionFront
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInDualWideCamera
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInTripleCamera
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInWideAngleCamera
import platform.AVFoundation.AVCaptureInput
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCapturePhoto
import platform.AVFoundation.AVCapturePhotoCaptureDelegateProtocol
import platform.AVFoundation.AVCapturePhotoOutput
import platform.AVFoundation.AVCapturePhotoSettings
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPreset640x480
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureSessionPresetPhoto
import platform.AVFoundation.AVCaptureTorchModeOff
import platform.AVFoundation.AVCaptureTorchModeOn
import platform.AVFoundation.AVCaptureVideoDataOutput
import platform.AVFoundation.AVCaptureVideoDataOutputSampleBufferDelegateProtocol
import platform.AVFoundation.AVCaptureVideoOrientation
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.defaultDeviceWithDeviceType
import platform.AVFoundation.fileDataRepresentation
import platform.AVFoundation.hasTorch
import platform.AVFoundation.torchMode
import platform.AVFoundation.videoZoomFactor
import platform.AVFoundation.virtualDeviceSwitchOverVideoZoomFactors
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.CIContext
import platform.CoreImage.CIImage
import platform.CoreImage.createCGImage
import platform.CoreImage.kCIImageApplyOrientationProperty
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMSampleBufferGetPresentationTimeStamp
import platform.CoreMedia.CMSampleBufferRef
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreVideo.CVPixelBufferGetBaseAddressOfPlane
import platform.CoreVideo.CVPixelBufferGetBytesPerRowOfPlane
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferRetain
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferLock_ReadOnly
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelFormatType_420YpCbCr8BiPlanarFullRange
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.posix.memcpy

/**
 * The iPhone's camera, open while something looks through it. Everything asked of it is done in turn away from the
 * page, as opening a camera takes a moment.
 *
 * [near]: the back cameras as one, so that the iPhone itself goes over to the one that sees close to.
 */
internal class Eye(private val near: Boolean) {
    enum class For {
        /** Small pictures, many a second, each looked at by the app. */
        FRAMES,
        /** A page the person looks through. */
        PAGE,
        /** The same, and the best photo it can take. */
        PHOTO,
    }

    val session = AVCaptureSession()
    private val line = dispatch_queue_create("kue.eye", null)
    private val heard = dispatch_queue_create("kue.eye.frames", null)
    private val film = AVCaptureVideoDataOutput()
    private val photo = AVCapturePhotoOutput()
    private var camera: AVCaptureDevice? = null
    private var zoom = 0f
    private var lit = false

    /** AVFoundation doesn't hold on to whoever it tells. */
    private var ear: Frames? = null
    private var taking: Taken? = null

    /** What was seen last, kept for [picture]. */
    private var last: CVPixelBufferRef? = null
    private val gate = Any()

    /** Which way up the page is, as AVFoundation counts it; null before there is one. */
    @Volatile private var way: AVCaptureVideoOrientation? = null

    fun open(front: Boolean, what: For, onFrame: ((ImageProxy) -> Unit)? = null, failed: (() -> Unit)? = null) =
        dispatch_async(line) {
            val side = if (front) AVCaptureDevicePositionFront else AVCaptureDevicePositionBack
            val kinds =
                (if (near && !front) listOf(AVCaptureDeviceTypeBuiltInTripleCamera, AVCaptureDeviceTypeBuiltInDualWideCamera)
                else emptyList()) + AVCaptureDeviceTypeBuiltInWideAngleCamera
            val one =
                kinds.firstNotNullOfOrNull { AVCaptureDevice.defaultDeviceWithDeviceType(it, AVMediaTypeVideo, side) }
            val from = one?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
            if (one == null || from == null) {
                failed?.invoke()
                return@dispatch_async
            }
            session.beginConfiguration()
            for (i in session.inputs.toList()) session.removeInput(i as AVCaptureInput)
            val size =
                when (what) {
                    For.FRAMES -> AVCaptureSessionPreset640x480
                    For.PAGE -> AVCaptureSessionPresetHigh
                    For.PHOTO -> AVCaptureSessionPresetPhoto
                }
            if (session.canSetSessionPreset(size)) session.sessionPreset = size
            if (session.canAddInput(from)) session.addInput(from)
            if (session.outputs.isEmpty()) {
                film.alwaysDiscardsLateVideoFrames = true
                film.videoSettings =
                    mapOf<Any?, Any?>(
                        CFBridgingRelease(platform.CoreFoundation.CFRetain(kCVPixelBufferPixelFormatTypeKey)) to
                            NSNumber(unsignedInt = kCVPixelFormatType_420YpCbCr8BiPlanarFullRange)
                    )
                if (session.canAddOutput(film)) session.addOutput(film)
                if (what == For.PHOTO && session.canAddOutput(photo)) session.addOutput(photo)
            }
            session.commitConfiguration()
            val told = Frames(this, onFrame)
            ear = told
            film.setSampleBufferDelegate(told, heard)
            camera = one
            turn()
            session.startRunning()
            near()
            light()
        }

    fun close() =
        dispatch_async(line) {
            film.setSampleBufferDelegate(null, null)
            ear = null
            session.stopRunning()
            for (i in session.inputs.toList()) session.removeInput(i as AVCaptureInput)
            camera = null
            keep(null)
        }

    /** From 0, as the eye sees it, to 1, as near as it goes: each step the same to look at. */
    fun zoom(part: Float) =
        dispatch_async(line) {
            zoom = part.coerceIn(0f, 1f)
            near()
        }

    private fun near() {
        val c = camera ?: return
        // Two or three cameras as one begin at the widest of them: where the main one takes over is as the eye sees it.
        val least = (c.virtualDeviceSwitchOverVideoZoomFactors.firstOrNull() as? NSNumber)?.doubleValue ?: 1.0
        val most = minOf(least * MOST, c.activeFormat.videoMaxZoomFactor)
        val wide = 1 / most + (1 - zoom) * (1 / least - 1 / most)
        if (!c.lockForConfiguration(null)) return
        c.videoZoomFactor = (1 / wide).coerceIn(1.0, c.activeFormat.videoMaxZoomFactor)
        c.unlockForConfiguration()
    }

    fun light(on: Boolean) =
        dispatch_async(line) {
            lit = on
            light()
        }

    private fun light() {
        val c = camera?.takeIf { it.hasTorch } ?: return
        if (!c.lockForConfiguration(null)) return
        c.torchMode = if (lit) AVCaptureTorchModeOn else AVCaptureTorchModeOff
        c.unlockForConfiguration()
    }

    /** The page has been turned: what is seen comes the right way up for it. */
    fun turned(to: AVCaptureVideoOrientation) {
        if (way == to) return
        way = to
        dispatch_async(line) { turn() }
    }

    private fun turn() {
        val to = way ?: return
        for (o in listOf<AVCaptureOutput>(film, photo)) {
            val c = o.connectionWithMediaType(AVMediaTypeVideo) ?: continue
            if (c.supportsVideoOrientation) c.videoOrientation = to
        }
    }

    // What it sees

    private fun keep(now: CVPixelBufferRef?) {
        val was = synchronized(gate) { last.also { last = now?.let { CVPixelBufferRetain(it) } } }
        if (was != null) CVPixelBufferRelease(was)
    }

    /** What it sees now, cut to the shape of a page [wide] by [tall]. */
    fun picture(wide: Double, tall: Double): Bitmap? {
        val now = synchronized(gate) { last?.let { CVPixelBufferRetain(it) } } ?: return null
        try {
            val whole = CIImage.imageWithCVPixelBuffer(now)
            val (w, h) = whole.extent.useContents { size.width to size.height }
            val part = if (wide <= 0 || tall <= 0) 1.0 else minOf(w / wide, h / tall)
            val (cw, ch) = if (wide <= 0 || tall <= 0) w to h else wide * part to tall * part
            return drawn(whole, (w - cw) / 2, (h - ch) / 2, cw, ch)
        } finally {
            CVPixelBufferRelease(now)
        }
    }

    /** One photo, as good as the camera takes it, the right way up; null when it couldn't be taken. */
    fun photo(done: (Bitmap?) -> Unit) =
        dispatch_async(line) {
            if (!session.running || photo.connectionWithMediaType(AVMediaTypeVideo) == null) done(null)
            else {
                val t = Taken { bytes ->
                    dispatch_async(line) { taking = null }
                    done(bytes?.let { b -> CIImage.imageWithData(b, mapOf<Any?, Any?>(kCIImageApplyOrientationProperty to true)) }?.let { i ->
                        i.extent.useContents { drawn(i, origin.x, origin.y, size.width, size.height) }
                    })
                }
                taking = t
                photo.capturePhotoWithSettings(AVCapturePhotoSettings.photoSettings(), t)
            }
        }

    private class Taken(private val done: (NSData?) -> Unit) : NSObject(), AVCapturePhotoCaptureDelegateProtocol {
        override fun captureOutput(output: AVCapturePhotoOutput, didFinishProcessingPhoto: AVCapturePhoto, error: NSError?) =
            done(if (error == null) didFinishProcessingPhoto.fileDataRepresentation() else null)
    }

    private class Frames(private val of: Eye, private val onFrame: ((ImageProxy) -> Unit)?) :
        NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
        override fun captureOutput(
            output: AVCaptureOutput,
            didOutputSampleBuffer: CMSampleBufferRef?,
            fromConnection: AVCaptureConnection,
        ) {
            val b = didOutputSampleBuffer?.let { CMSampleBufferGetImageBuffer(it) } ?: return
            if (onFrame == null) of.keep(b)
            else onFrame.invoke(frame(b, (CMTimeGetSeconds(CMSampleBufferGetPresentationTimeStamp(didOutputSampleBuffer)) * 1e9).toLong()))
        }
    }

    companion object {
        /** How many times nearer than the eye the nearest is. Past that there is nothing more to see. */
        private const val MOST = 10.0
        private val painter by lazy { CIContext.context() }

        private fun drawn(of: CIImage, x: Double, y: Double, w: Double, h: Double): Bitmap? {
            val image = painter.createCGImage(of, CGRectMake(x, y, w, h)) ?: return null
            return BitmapFactory.drawn(image).also { CGImageRelease(image) }
        }

        /** One frame as Android hands it over: how light it is, then how blue, then how red, each on its own. */
        private fun frame(b: CVPixelBufferRef, at: Long): ImageProxy {
            CVPixelBufferLockBaseAddress(b, kCVPixelBufferLock_ReadOnly)
            val w = CVPixelBufferGetWidth(b).toInt()
            val h = CVPixelBufferGetHeight(b).toInt()
            val light = ByteArray(w * h)
            CVPixelBufferGetBaseAddressOfPlane(b, 0u)?.reinterpret<UByteVar>()?.let { from ->
                val row = CVPixelBufferGetBytesPerRowOfPlane(b, 0u).toInt()
                light.usePinned { for (y in 0 until h) memcpy(it.addressOf(y * w), from + y * row, w.convert()) }
            }
            val blue = ByteArray(w / 2 * (h / 2))
            val red = ByteArray(blue.size)
            CVPixelBufferGetBaseAddressOfPlane(b, 1u)?.reinterpret<UByteVar>()?.let { from: CPointer<UByteVar> ->
                val row = CVPixelBufferGetBytesPerRowOfPlane(b, 1u).toInt()
                for (y in 0 until h / 2) for (x in 0 until w / 2) {
                    blue[y * (w / 2) + x] = from[y * row + x * 2].toByte()
                    red[y * (w / 2) + x] = from[y * row + x * 2 + 1].toByte()
                }
            }
            CVPixelBufferUnlockBaseAddress(b, kCVPixelBufferLock_ReadOnly)
            CVPixelBufferRetain(b)
            return ImageProxy(
                w,
                h,
                // The camera lies on its side in a phone held upright.
                ImageInfo(at, 90),
                arrayOf(
                    ImageProxy.PlaneProxy(ByteBuffer.wrap(light), w, 1),
                    ImageProxy.PlaneProxy(ByteBuffer.wrap(blue), w / 2, 1),
                    ImageProxy.PlaneProxy(ByteBuffer.wrap(red), w / 2, 1),
                ),
                { drawn(CIImage.imageWithCVPixelBuffer(b), 0.0, 0.0, w.toDouble(), h.toDouble())!! },
                { CVPixelBufferRelease(b) },
            )
        }
    }
}
