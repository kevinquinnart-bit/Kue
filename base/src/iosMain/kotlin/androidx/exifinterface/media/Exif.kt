// v2026.12.25
package androidx.exifinterface.media

import java.io.File
import java.io.InputStream
import kue.base.readBytes
import kue.base.toNSData
import platform.CoreFoundation.CFRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSNumber
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithData

/** What a photo says of itself: the camera, when it was taken and where. */
class ExifInterface private constructor(bytes: ByteArray) {
    constructor(from: InputStream) : this(from.readAllBytes())

    constructor(path: String) : this(File(path).readBytes())

    constructor(file: File) : this(file.readBytes())

    private val all: Map<*, *> = read(bytes)

    private fun read(bytes: ByteArray): Map<*, *> {
        if (bytes.isEmpty()) return emptyMap<Any, Any>()
        val held = CFBridgingRetain(bytes.toNSData())
        @Suppress("UNCHECKED_CAST")
        val source = CGImageSourceCreateWithData(held as platform.CoreFoundation.CFDataRef?, null)
        val got = source?.let { CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(it, 0u, null)) as? Map<*, *> }
        if (source != null) CFRelease(source)
        CFRelease(held)
        return got ?: emptyMap<Any, Any>()
    }

    private fun part(name: String): Map<*, *> = all["{$name}"] as? Map<*, *> ?: emptyMap<Any, Any>()

    fun getAttribute(name: String): String? =
        when (name) {
            TAG_MAKE -> part("TIFF")["Make"]
            TAG_MODEL -> part("TIFF")["Model"]
            TAG_DATETIME -> part("TIFF")["DateTime"]
            TAG_DATETIME_ORIGINAL -> part("Exif")["DateTimeOriginal"]
            TAG_ORIENTATION -> all["Orientation"]
            TAG_IMAGE_WIDTH -> all["PixelWidth"]
            TAG_IMAGE_LENGTH -> all["PixelHeight"]
            else -> null
        }?.toString()

    fun getAttributeInt(name: String, other: Int): Int = getAttribute(name)?.toDoubleOrNull()?.toInt() ?: other

    /** Where it was taken: how far north, and how far east. */
    val latLong: DoubleArray?
        get() {
            val gps = part("GPS")
            val lat = (gps["Latitude"] as? NSNumber)?.doubleValue ?: gps["Latitude"] as? Double ?: return null
            val lon = (gps["Longitude"] as? NSNumber)?.doubleValue ?: gps["Longitude"] as? Double ?: return null
            return doubleArrayOf(
                if (gps["LatitudeRef"]?.toString() == "S") -lat else lat,
                if (gps["LongitudeRef"]?.toString() == "W") -lon else lon,
            )
        }

    val rotationDegrees: Int
        get() =
            when (getAttributeInt(TAG_ORIENTATION, 1)) {
                3,
                4 -> 180
                5,
                6 -> 90
                7,
                8 -> 270
                else -> 0
            }

    companion object {
        const val TAG_MAKE = "Make"
        const val TAG_MODEL = "Model"
        const val TAG_DATETIME = "DateTime"
        const val TAG_DATETIME_ORIGINAL = "DateTimeOriginal"
        const val TAG_ORIENTATION = "Orientation"
        const val TAG_IMAGE_WIDTH = "ImageWidth"
        const val TAG_IMAGE_LENGTH = "ImageLength"
        const val ORIENTATION_NORMAL = 1
        const val ORIENTATION_UNDEFINED = 0
        const val ORIENTATION_ROTATE_90 = 6
        const val ORIENTATION_ROTATE_180 = 3
        const val ORIENTATION_ROTATE_270 = 8
    }
}
