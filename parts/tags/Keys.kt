// v2026.12.25
package org.jaudiotagger.tag

import org.jaudiotagger.tag.images.Artwork

/** A detail by name, and what each kind of file calls it: ID3's frame, MP4's atom, FLAC's word. */
enum class FieldKey(internal val id3: String, internal val mp4: String, internal val flac: String) {
    TITLE("TIT2", "\u00A9nam", "TITLE"),
    ARTIST("TPE1", "\u00A9ART", "ARTIST"),
    ALBUM("TALB", "\u00A9alb", "ALBUM"),
    ALBUM_ARTIST("TPE2", "aART", "ALBUMARTIST"),
    YEAR("TYER", "\u00A9day", "DATE"),
    TRACK("TRCK", "trkn", "TRACKNUMBER"),
    TRACK_TOTAL("TRCK", "trkn", "TRACKTOTAL"),
    DISC_NO("TPOS", "disk", "DISCNUMBER"),
    DISC_TOTAL("TPOS", "disk", "DISCTOTAL"),
    GENRE("TCON", "\u00A9gen", "GENRE"),
    COMPOSER("TCOM", "\u00A9wrt", "COMPOSER"),
    LYRICIST("TEXT", "----:com.apple.iTunes:LYRICIST", "LYRICIST"),
    CONDUCTOR("TPE3", "----:com.apple.iTunes:CONDUCTOR", "CONDUCTOR"),
    RECORD_LABEL("TPUB", "----:com.apple.iTunes:LABEL", "LABEL"),
    CATALOG_NO("TXXX:CATALOGNUMBER", "----:com.apple.iTunes:CATALOGNUMBER", "CATALOGNUMBER"),
    ORIGINAL_YEAR("TORY", "----:com.apple.iTunes:ORIGINAL YEAR", "ORIGINAL YEAR"),
    COMMENT("COMM", "\u00A9cmt", "COMMENT"),
    LYRICS("USLT", "\u00A9lyr", "LYRICS"),
    BPM("TBPM", "tmpo", "BPM"),
    ISRC("TSRC", "----:com.apple.iTunes:ISRC", "ISRC"),
    GROUPING("TIT1", "\u00A9grp", "GROUPING"),
    LANGUAGE("TLAN", "----:com.apple.iTunes:LANGUAGE", "LANGUAGE"),
    MOOD("TMOO", "----:com.apple.iTunes:MOOD", "MOOD"),
}

interface TagField {
    val id: String
    val isBinary: Boolean
}

interface TagTextField : TagField {
    val content: String
}

/** One detail as the file holds it: words, or bytes this library doesn't look into. */
internal class Held(override val id: String, val words: String?, val raw: ByteArray? = null) : TagTextField {
    override val isBinary: Boolean
        get() = words == null

    override val content: String
        get() = words.orEmpty()

    override fun toString(): String = content
}

/** A file's details, in the order it holds them, with its pictures. */
class Tag internal constructor(private val kind: Kind) {
    internal enum class Kind {
        ID3,
        MP4,
        FLAC,
    }

    internal val all = ArrayList<Held>()
    internal val pictures = ArrayList<Artwork>()

    private fun idOf(k: FieldKey) =
        when (kind) {
            Kind.ID3 -> k.id3
            Kind.MP4 -> k.mp4
            Kind.FLAC -> k.flac
        }

    val fields: Iterator<TagField>
        get() = all.toList().iterator()

    val artworkList: List<Artwork>
        get() = pictures.toList()

    val firstArtwork: Artwork?
        get() = pictures.firstOrNull()

    private fun held(id: String) = all.firstOrNull { it.id.equals(id, true) }

    fun getFields(k: FieldKey): List<TagField> = all.filter { it.id.equals(idOf(k), true) }

    fun getFirst(k: FieldKey): String {
        val words = held(idOf(k))?.words.orEmpty()
        return when (k) {
            FieldKey.TRACK,
            FieldKey.DISC_NO -> if (kind == Kind.FLAC) words else words.substringBefore('/')
            FieldKey.TRACK_TOTAL,
            FieldKey.DISC_TOTAL -> if (kind == Kind.FLAC) words else words.substringAfter('/', "")
            else -> words
        }
    }

    internal fun put(id: String, words: String) {
        val i = all.indexOfFirst { it.id.equals(id, true) }
        all.removeAll { it.id.equals(id, true) }
        all.add(if (i < 0) all.size else i.coerceAtMost(all.size), Held(id, words))
    }

    fun setField(k: FieldKey, vararg to: String) {
        val words = to.firstOrNull().orEmpty()
        val id = idOf(k)
        if (kind == Kind.FLAC) return put(id, words)
        // "3/12": the number and how many there are share the one place.
        val was = held(id)?.words.orEmpty()
        when (k) {
            FieldKey.TRACK,
            FieldKey.DISC_NO -> put(id, words + was.substringAfter('/', "").let { if (it.isEmpty()) "" else "/$it" })
            FieldKey.TRACK_TOTAL,
            FieldKey.DISC_TOTAL -> put(id, was.substringBefore('/').ifEmpty { "0" } + "/" + words)
            else -> put(id, words)
        }
    }

    fun setField(picture: Artwork) {
        pictures.clear()
        pictures += picture
    }

    fun deleteField(k: FieldKey) {
        val id = idOf(k)
        val shared = kind != Kind.FLAC
        when {
            shared && (k == FieldKey.TRACK_TOTAL || k == FieldKey.DISC_TOTAL) ->
                held(id)?.words?.let { if ('/' in it) put(id, it.substringBefore('/')) }
            else -> deleteField(id)
        }
    }

    fun deleteField(id: String) {
        all.removeAll { it.id.equals(id, true) }
    }

    fun deleteArtworkField() = pictures.clear()

    val isEmpty: Boolean
        get() = all.isEmpty() && pictures.isEmpty()
}

class TagOptionSingleton private constructor() {
    var isAndroid = false
    var isId3v2PaddingWillShorten = false

    companion object {
        private val one = TagOptionSingleton()

        fun getInstance(): TagOptionSingleton = one
    }
}
