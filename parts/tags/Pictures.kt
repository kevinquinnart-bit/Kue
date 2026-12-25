// v2026.12.25
package org.jaudiotagger.tag.images

import java.io.File
import java.io.FileInputStream

/** A picture inside a music file. */
interface Artwork {
    var binaryData: ByteArray
    var mimeType: String
    var description: String
    var pictureType: Int
    var width: Int
    var height: Int
}

open class AndroidArtwork : Artwork {
    override var binaryData = ByteArray(0)
    override var mimeType = "image/jpeg"
    override var description = ""
    override var pictureType = 3
    override var width = 0
    override var height = 0

    fun setFromFile(file: File) {
        binaryData = FileInputStream(file).use { it.readAllBytes() }
        mimeType = kindOf(binaryData)
        setImageFromData()
    }

    open fun setImageFromData(): Boolean = true

    internal companion object {
        fun kindOf(b: ByteArray): String =
            if (b.size > 3 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"

        fun of(data: ByteArray, kind: String, type: Int, words: String): Artwork =
            AndroidArtwork().apply {
                binaryData = data
                mimeType = if ('/' in kind) kind else kindOf(data)
                pictureType = type
                description = words
                setImageFromData()
            }
    }
}
