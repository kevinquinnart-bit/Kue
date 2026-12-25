// v2026.12.25
package com.google.mlkit.vision.text

import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable
import kotlinx.cinterop.useContents
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate

class Text internal constructor(val text: String)

/** The words in a picture, read by the iPhone itself. */
class TextRecognizer internal constructor() : Closeable {
    fun process(image: InputImage): Task<Text> = Task {
        val ask = VNRecognizeTextRequest()
        ask.recognitionLevel = VNRequestTextRecognitionLevelAccurate
        ask.usesLanguageCorrection = true
        ask.recognitionLanguages = listOf("en-GB", "en-US")
        image.look(ask)
        Text(lines(ask.results.orEmpty().mapNotNull { piece(it) }).joinToString("\n"))
    }

    /** Some words and where they are: from the left, and from the bottom as Vision counts. */
    private class Piece(val text: String, val left: Double, val low: Double, val high: Double) {
        val middle
            get() = (low + high) / 2
    }

    private fun piece(seen: Any?): Piece? {
        val o = seen as? VNRecognizedTextObservation ?: return null
        val words = (o.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return null
        return o.boundingBox.useContents { Piece(words, origin.x, origin.y, origin.y + size.height) }
    }

    /** From the top down, with what stands side by side, as a price beside its name does, on one line. */
    private fun lines(all: List<Piece>): List<String> {
        val rows = ArrayList<ArrayList<Piece>>()
        for (p in all.sortedByDescending { it.middle }) {
            val row = rows.lastOrNull()
            if (row != null && row.first().let { p.middle in it.low..it.high && it.middle in p.low..p.high }) row += p
            else rows += arrayListOf(p)
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    override fun close() {}
}

object TextRecognition {
    fun getClient(how: TextRecognizerOptions): TextRecognizer = TextRecognizer()
}
