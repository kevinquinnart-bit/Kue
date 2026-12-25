// v2026.12.25
package javax.mail

import com.sun.mail.imap.IMAPStore
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.util.Date
import java.util.Properties

open class MessagingException(message: String? = null) : Exception(message)

class AuthenticationFailedException(message: String? = null) : MessagingException(message)

abstract class Address

class FetchProfile {
    fun add(what: Any) {}

    object Item {
        val SIZE = Any()
        val ENVELOPE = Any()
    }
}

interface UIDFolder {
    object FetchProfileItem {
        val UID = Any()
    }
}

class Flags(internal val flag: Flag) {
    class Flag private constructor(internal val word: String) {
        companion object {
            val DELETED = Flag("\\Deleted")
            val SEEN = Flag("\\Seen")
        }
    }
}

abstract class Folder {
    companion object {
        const val READ_ONLY = 1
        const val READ_WRITE = 2
    }
}

/** An email, or a piece of one. */
interface Part {
    val contentType: String
    val disposition: String?
    val fileName: String?
    val inputStream: InputStream
    val size: Int

    /** The words, the pieces inside, or the bytes, by what kind it is. */
    val content: Any

    fun isMimeType(kind: String): Boolean

    fun getHeader(name: String): Array<String>?

    companion object {
        const val ATTACHMENT = "attachment"
        const val INLINE = "inline"
    }
}

abstract class Message : Part {
    abstract val receivedDate: Date?
    abstract val sentDate: Date?

    abstract fun writeTo(out: OutputStream)

    class RecipientType private constructor(internal val head: String) {
        companion object {
            val TO = RecipientType("To")
            val CC = RecipientType("Cc")
            val BCC = RecipientType("Bcc")
        }
    }
}

class Multipart internal constructor(private val parts: List<Part>) {
    val count: Int
        get() = parts.size

    fun getBodyPart(i: Int): Part = parts[i]
}

abstract class Store : Closeable

class Session private constructor(internal val how: Properties) {
    fun getStore(protocol: String): Store = IMAPStore(how, protocol)

    companion object {
        fun getInstance(how: Properties): Session = Session(how)
    }
}
