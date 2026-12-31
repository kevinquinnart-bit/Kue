// v2026.12.31
package com.google.mlkit.vision.face

import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import java.io.Closeable
import kotlinx.cinterop.useContents
import platform.Vision.VNDetectFaceRectanglesRequest
import platform.Vision.VNFaceObservation

/** A face in a picture, and where: nothing of whose it is. */
class Face internal constructor(val boundingBox: Rect)

class FaceDetectorOptions private constructor(internal val least: Float) {
    class Builder {
        private var least = 0.1f

        /** The smallest worth finding, against the picture's width. */
        fun setMinFaceSize(to: Float): Builder = apply { least = to }

        fun setPerformanceMode(to: Int): Builder = this

        fun build(): FaceDetectorOptions = FaceDetectorOptions(least)
    }
}

class FaceDetector internal constructor(private val how: FaceDetectorOptions) : Closeable {
    fun process(image: InputImage): Task<List<Face>> = Task {
        val ask = VNDetectFaceRectanglesRequest()
        image.look(ask)
        ask.results.orEmpty().filterIsInstance<VNFaceObservation>().mapNotNull { f ->
            f.boundingBox.useContents {
                if (size.width < how.least) null
                else {
                    // Told from the bottom left, as parts of the whole.
                    val top = 1 - origin.y - size.height
                    Face(
                        Rect(
                            (origin.x * image.width).toInt(),
                            (top * image.height).toInt(),
                            ((origin.x + size.width) * image.width).toInt(),
                            ((top + size.height) * image.height).toInt(),
                        )
                    )
                }
            }
        }
    }

    override fun close() {}
}

object FaceDetection {
    fun getClient(how: FaceDetectorOptions): FaceDetector = FaceDetector(how)
}
