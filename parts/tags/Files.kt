// v2026.12.25
package org.jaudiotagger.audio

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import org.jaudiotagger.audio.mp3.MP3File
import org.jaudiotagger.tag.Tag

class CannotReadException(message: String) : Exception(message)

/** What a file's sound says of itself. */
class AudioHeader
internal constructor(
    val trackLength: Int,
    private val kbps: Int,
    val isVariableBitRate: Boolean,
    val isLossless: Boolean,
    val encodingType: String,
) {
    val bitRateAsNumber: Long
        get() = kbps.toLong()

    val bitRate: String
        get() = kbps.toString()
}

/** A music file opened for its details. The sound stays as it is, byte for byte. */
abstract class AudioFile internal constructor(val file: File, internal var bytes: ByteArray) {
    var tag: Tag? = null
        internal set

    abstract val audioHeader: AudioHeader
    internal abstract val kind: Tag.Kind

    val tagOrCreateAndSetDefault: Tag
        get() = tag ?: Tag(kind).also { tag = it }

    /** The whole file again, with the details as they now are. */
    internal abstract fun made(): ByteArray

    internal fun save() {
        val b = made()
        val part = File(file.path + ".new")
        FileOutputStream(part).use { it.write(b) }
        if (!part.renameTo(file)) {
            file.delete()
            check(part.renameTo(file)) { "the file couldn't be written" }
        }
        bytes = b
    }
}

object AudioFileIO {
    fun read(file: File): AudioFile {
        val b = FileInputStream(file).use { it.readAllBytes() }
        return when (file.name.substringAfterLast('.', "").lowercase()) {
            "mp3" -> MP3File(file, b)
            "m4a",
            "m4b",
            "mp4" -> Mp4File(file, b)
            "flac" -> FlacFile(file, b)
            else -> throw CannotReadException("No details can be read from " + file.name)
        }
    }

    fun write(audio: AudioFile) = audio.save()

    /** Everything written in the file goes. */
    fun delete(audio: AudioFile) {
        audio.tag = null
        (audio as? MP3File)?.bare()
        audio.save()
    }
}
