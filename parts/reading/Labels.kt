// v2027.01.01
package com.google.mlkit.vision.label

import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.io.Closeable
import kue.base.Watched
import platform.Vision.VNClassificationObservation
import platform.Vision.VNClassifyImageRequest
import platform.Vision.hasMinimumRecall

/** One thing in a picture, and how sure the iPhone is of it from 0 to 1. */
class ImageLabel internal constructor(val text: String, val confidence: Float, val index: Int)

/** What is in a picture, told by the iPhone itself. */
class ImageLabeler internal constructor() : Closeable {
    fun process(image: InputImage): Task<List<ImageLabel>> = Task {
        val ask = VNClassifyImageRequest()
        image.look(ask)
        ask.results
            .orEmpty()
            .filterIsInstance<VNClassificationObservation>()
            // Only what it is right about nine times in ten: how sure it says it is means another thing for each kind.
            .filter { it.hasMinimumRecall(0.01f, forPrecision = 0.9f) }
            .mapIndexed { i, o -> ImageLabel(o.identifier.replace('_', ' '), 0.7f + 0.3f * o.confidence, i) }
            .also { all -> Watched.say("KueSeen", all.joinToString { it.text }) }
    }

    override fun close() {}
}

object ImageLabeling {
    fun getClient(how: ImageLabelerOptions): ImageLabeler = ImageLabeler()
}
