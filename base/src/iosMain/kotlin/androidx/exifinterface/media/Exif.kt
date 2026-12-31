// v2026.12.31
package androidx.exifinterface.media

import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.io.InputStream
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kue.base.readBytes
import kue.base.toBytes
import kue.base.toNSData
import kue.base.writeBytes
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDataRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSMutableData
import platform.Foundation.NSNumber
import platform.ImageIO.CGImageDestinationCopyImageSource
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageMetadataCreateMutable
import platform.ImageIO.CGImageMetadataSetValueMatchingImageProperty
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetType
import platform.ImageIO.kCGImageDestinationMergeMetadata
import platform.ImageIO.kCGImageDestinationMetadata
import platform.ImageIO.kCGImagePropertyExifDictionary
import platform.ImageIO.kCGImagePropertyGPSDictionary
import platform.ImageIO.kCGImagePropertyTIFFDictionary
import platform.posix.F_GETPATH
import platform.posix.MAXPATHLEN
import platform.posix.fcntl

/** What a photo says of itself: the camera, when it was taken and where. */
class ExifInterface private constructor(bytes: ByteArray, private val file: File?) {
    constructor(from: InputStream) : this(from.readAllBytes(), null)

    constructor(path: String) : this(File(path))

    constructor(file: File) : this(file.readBytes(), file)

    /** A file open for writing: what is changed in it goes back to it. */
    constructor(open: FileDescriptor) : this(File(path(open)))

    private val all: Map<*, *> = read(bytes)
    private val changed = LinkedHashMap<String, String>()

    private fun read(bytes: ByteArray): Map<*, *> {
        if (bytes.isEmpty()) return emptyMap<Any, Any>()
        val held = CFBridgingRetain(bytes.toNSData())
        @Suppress("UNCHECKED_CAST")
        val source = CGImageSourceCreateWithData(held as CFDataRef?, null)
        val got = source?.let { CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(it, 0u, null)) as? Map<*, *> }
        if (source != null) CFRelease(source)
        CFRelease(held)
        return got ?: emptyMap<Any, Any>()
    }

    private fun part(name: String): Map<*, *> = all["{$name}"] as? Map<*, *> ?: emptyMap<Any, Any>()

    fun getAttribute(name: String): String? =
        changed[name]
            ?: when (name) {
                TAG_ORIENTATION -> all["Orientation"]
                TAG_IMAGE_WIDTH -> all["PixelWidth"]
                TAG_IMAGE_LENGTH -> all["PixelHeight"]
                else -> PLACES[name]?.let { (inside, key) -> part(inside)[key] }
            }?.toString()

    fun getAttributeInt(name: String, other: Int): Int = getAttribute(name)?.toDoubleOrNull()?.toInt() ?: other

    /** Kept until [saveAttributes]. One this doesn't know of is passed over. */
    fun setAttribute(name: String, to: String?) {
        if (to != null && name in PLACES) changed[name] = to
    }

    /** Puts what was changed into the file. The picture in it is left as it is, not made again. */
    fun saveAttributes() {
        val to = file ?: throw IOException("there is no file to write to")
        if (changed.isEmpty()) return
        val held = CFBridgingRetain(to.readBytes().toNSData())
        @Suppress("UNCHECKED_CAST")
        val source = CGImageSourceCreateWithData(held as CFDataRef?, null) ?: throw IOException("not a picture")
        val out = NSMutableData()
        val room = CFBridgingRetain(out)
        @Suppress("UNCHECKED_CAST")
        val made = CGImageDestinationCreateWithData(room as CFMutableDataRef?, CGImageSourceGetType(source), 1u, null)
        val said = CGImageMetadataCreateMutable()
        for ((name, v) in changed) {
            val (inside, key) = PLACES.getValue(name)
            val part =
                when (inside) {
                    "TIFF" -> kCGImagePropertyTIFFDictionary
                    "GPS" -> kCGImagePropertyGPSDictionary
                    else -> kCGImagePropertyExifDictionary
                }
            val word = CFBridgingRetain(key)
            val value = CFBridgingRetain(if (inside == "GPS" && !key.endsWith("Ref")) NSNumber(double = v.toDoubleOrNull() ?: 0.0) else v)
            @Suppress("UNCHECKED_CAST") CGImageMetadataSetValueMatchingImageProperty(said, part, word as CFStringRef?, value)
            CFRelease(word)
            CFRelease(value)
        }
        val how = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(how, kCGImageDestinationMetadata, said)
        CFDictionaryAddValue(how, kCGImageDestinationMergeMetadata, kCFBooleanTrue)
        val ok = made != null && CGImageDestinationCopyImageSource(made, source, how, null)
        CFRelease(how)
        CFRelease(said)
        if (made != null) CFRelease(made)
        CFRelease(source)
        CFRelease(held)
        CFRelease(room)
        if (!ok) throw IOException("the picture's details couldn't be written")
        to.writeBytes(out.toBytes())
        changed.clear()
    }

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
        const val TAG_DATETIME_DIGITIZED = "DateTimeDigitized"
        const val TAG_OFFSET_TIME_ORIGINAL = "OffsetTimeOriginal"
        const val TAG_GPS_LATITUDE = "GPSLatitude"
        const val TAG_GPS_LATITUDE_REF = "GPSLatitudeRef"
        const val TAG_GPS_LONGITUDE = "GPSLongitude"
        const val TAG_GPS_LONGITUDE_REF = "GPSLongitudeRef"
        const val TAG_ORIENTATION = "Orientation"
        const val TAG_IMAGE_WIDTH = "ImageWidth"
        const val TAG_IMAGE_LENGTH = "ImageLength"
        const val ORIENTATION_NORMAL = 1
        const val ORIENTATION_UNDEFINED = 0
        const val ORIENTATION_ROTATE_90 = 6
        const val ORIENTATION_ROTATE_180 = 3
        const val ORIENTATION_ROTATE_270 = 8

        /** Where an iPhone keeps each: which part of a photo's details, and its name there. */
        private val PLACES =
            mapOf(
                TAG_MAKE to ("TIFF" to "Make"),
                TAG_MODEL to ("TIFF" to "Model"),
                TAG_DATETIME to ("TIFF" to "DateTime"),
                TAG_DATETIME_ORIGINAL to ("Exif" to "DateTimeOriginal"),
                TAG_DATETIME_DIGITIZED to ("Exif" to "DateTimeDigitized"),
                TAG_OFFSET_TIME_ORIGINAL to ("Exif" to "OffsetTimeOriginal"),
                TAG_GPS_LATITUDE to ("GPS" to "Latitude"),
                TAG_GPS_LATITUDE_REF to ("GPS" to "LatitudeRef"),
                TAG_GPS_LONGITUDE to ("GPS" to "Longitude"),
                TAG_GPS_LONGITUDE_REF to ("GPS" to "LongitudeRef"),
            )

        private fun path(open: FileDescriptor): String = memScoped {
            val room = allocArray<ByteVar>(MAXPATHLEN)
            if (fcntl(open.fd, F_GETPATH, room) < 0) throw IOException("no such file")
            room.toKString()
        }
    }
}
