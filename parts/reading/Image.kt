// v2026.12.31
package com.google.mlkit.vision.common

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kue.base.readBytes
import kue.base.toNSData
import platform.Foundation.NSData
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRequest

/** A picture to be looked at. How large it is is known of one that was in memory already. */
class InputImage private constructor(private val data: NSData, val width: Int = 0, val height: Int = 0) {
    /** Has the iPhone look for what [what] asks, on this phone and nowhere else. */
    internal fun look(what: VNRequest) {
        val by = VNImageRequestHandler(data, emptyMap<Any?, Any>())
        if (!by.performRequests(listOf(what), null)) throw IOException("the picture couldn't be read")
    }

    companion object {
        fun fromFilePath(context: Context, uri: Uri): InputImage {
            val from = context.contentResolver.openInputStream(uri) ?: throw IOException("no file at $uri")
            return InputImage(from.use { it.readBytes() }.toNSData())
        }

        fun fromBitmap(bitmap: Bitmap, turned: Int): InputImage {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            return InputImage(out.toByteArray().toNSData(), bitmap.width, bitmap.height)
        }
    }
}
