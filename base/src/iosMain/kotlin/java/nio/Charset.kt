// v2026.12.25
package java.nio.charset

import java.io.IOException
import kotlinx.cinterop.convert
import kue.base.toBytes
import kue.base.toNSData
import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.CFStringConvertIANACharSetNameToEncoding
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding

open class CharacterCodingException : IOException("not in this lettering")

open class UnsupportedCharsetException(name: String) : IllegalArgumentException(name)

/** How letters are kept as bytes. */
class Charset internal constructor(private val label: String, internal val kind: ULong) {
    fun name(): String = label

    fun displayName(): String = label

    fun encode(text: String): ByteArray =
        when (kind) {
            UTF8 -> text.encodeToByteArray()
            LATIN1 ->
                ByteArray(text.length) {
                    val c = text[it].code
                    (if (c < 256) c else '?'.code).toByte()
                }
            else -> NSString.create(string = text).dataUsingEncoding(kind, true)?.toBytes() ?: text.encodeToByteArray()
        }

    fun decode(bytes: ByteArray): String =
        when (kind) {
            UTF8 -> bytes.decodeToString()
            LATIN1 -> CharArray(bytes.size) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()
            else -> NSString.create(bytes.toNSData(), kind)?.toString() ?: bytes.decodeToString()
        }

    override fun equals(other: Any?): Boolean = other is Charset && other.kind == kind

    override fun hashCode(): Int = kind.hashCode()

    override fun toString(): String = label

    companion object {
        internal const val UTF8 = 4UL
        internal const val LATIN1 = 5UL
        private val known = HashMap<String, Charset>()

        fun forName(name: String): Charset {
            val low = name.trim().trim('"').lowercase()
            known[low]?.let {
                return it
            }
            val found =
                when (low) {
                    "utf-8",
                    "utf8" -> Charset("UTF-8", UTF8)
                    "iso-8859-1",
                    "latin1",
                    "iso8859_1" -> Charset("ISO-8859-1", LATIN1)
                    "us-ascii",
                    "ascii" -> Charset("US-ASCII", 1UL)
                    "utf-16" -> Charset("UTF-16", 10UL)
                    "utf-16be" -> Charset("UTF-16BE", 0x90000100UL)
                    "utf-16le" -> Charset("UTF-16LE", 0x94000100UL)
                    "windows-1252",
                    "cp1252" -> Charset("windows-1252", 12UL)
                    else -> other(name.trim().trim('"'))
                }
            known[low] = found
            return found
        }

        private fun other(name: String): Charset {
            val text = CFBridgingRetain(NSString.create(string = name))
            @Suppress("UNCHECKED_CAST")
            val cf = CFStringConvertIANACharSetNameToEncoding(text as platform.CoreFoundation.CFStringRef?)
            platform.CoreFoundation.CFRelease(text)
            if (cf == 0xFFFFFFFFu) throw UnsupportedCharsetException(name)
            return Charset(name, CFStringConvertEncodingToNSStringEncoding(cf).convert())
        }

        fun isSupported(name: String): Boolean = runCatching { forName(name) }.isSuccess

        fun defaultCharset(): Charset = forName("UTF-8")
    }
}

object StandardCharsets {
    val UTF_8 = Charset.forName("UTF-8")
    val ISO_8859_1 = Charset.forName("ISO-8859-1")
    val US_ASCII = Charset.forName("US-ASCII")
    val UTF_16 = Charset.forName("UTF-16")
    val UTF_16BE = Charset.forName("UTF-16BE")
    val UTF_16LE = Charset.forName("UTF-16LE")
}
