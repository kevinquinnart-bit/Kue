// v2026.12.31
package android.webkit

import platform.UniformTypeIdentifiers.UTType

/** File endings and the kinds of file they stand for. */
class MimeTypeMap private constructor() {
    fun getMimeTypeFromExtension(ending: String?): String? = ending?.let {
        known[it.lowercase()] ?: UTType.typeWithFilenameExtension(it)?.preferredMIMEType
    }

    fun getExtensionFromMimeType(kind: String?): String? = kind?.let { k ->
        known.entries.firstOrNull { it.value == k }?.key ?: UTType.typeWithMIMEType(k)?.preferredFilenameExtension
    }

    fun hasExtension(ending: String): Boolean = getMimeTypeFromExtension(ending) != null

    companion object {
        private val one = MimeTypeMap()
        private val known =
            mapOf(
                "jpg" to "image/jpeg",
                "jpeg" to "image/jpeg",
                "png" to "image/png",
                "heic" to "image/heic",
                "epub" to "application/epub+zip",
                "pdf" to "application/pdf",
                "txt" to "text/plain",
                "mp3" to "audio/mpeg",
                "m4a" to "audio/mp4",
                "flac" to "audio/flac",
                "mp4" to "video/mp4",
                "mov" to "video/quicktime",
                "mkv" to "video/x-matroska",
                "apk" to "application/vnd.android.package-archive",
                "zip" to "application/zip",
                "json" to "application/json",
                "ics" to "text/calendar",
                "csv" to "text/csv",
            )

        fun getSingleton(): MimeTypeMap = one

        fun getFileExtensionFromUrl(url: String): String =
            url.substringBefore('#').substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
    }
}
