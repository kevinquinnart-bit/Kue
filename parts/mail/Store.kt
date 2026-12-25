// v2026.12.25
package com.sun.mail.imap

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Date
import java.util.Properties
import javax.mail.AuthenticationFailedException
import javax.mail.FetchProfile
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Message
import javax.mail.MessagingException
import javax.mail.Store
import javax.mail.internet.MimeMessage
import javax.mail.search.SearchTerm
import kue.base.inputStream
import kue.parts.imap.Imap
import kue.parts.imap.ImapNo
import kue.parts.imap.Said

/** A mail account on its server. */
class IMAPStore internal constructor(private val how: Properties, private val protocol: String) : Store() {
    private var talk: Imap? = null

    internal val line: Imap
        get() = talk ?: throw MessagingException("not connected")

    private fun number(name: String, other: Long) = how.getProperty("mail.$protocol.$name")?.toLongOrNull() ?: other

    fun connect(host: String, port: Int, user: String, password: String) {
        val t = Imap(host, port, protocol == "imaps", number("connectiontimeout", 20_000), number("timeout", 120_000))
        try {
            t.signIn(user, password)
        } catch (e: ImapNo) {
            t.close()
            throw AuthenticationFailedException(e.message)
        }
        talk = t
    }

    val defaultFolder: IMAPFolder
        get() = IMAPFolder(this, "", emptyArray())

    fun getFolder(name: String): IMAPFolder = IMAPFolder(this, name, emptyArray())

    override fun close() {
        talk?.close()
        talk = null
    }
}

/** One of an account's folders, and the emails in it by their places there. */
class IMAPFolder
internal constructor(private val store: IMAPStore, val fullName: String, val attributes: Array<String>) : Folder() {
    object FetchProfileItem {
        val INTERNALDATE = Any()
    }

    private val word
        get() = Imap.quoted(Imap.packed(fullName))

    var messageCount = 0
        private set

    private val held = HashMap<Int, IMAPMessage>()

    fun list(which: String): Array<IMAPFolder> =
        store.line
            .ask("LIST \"\" " + Imap.quoted(which))
            .filter { it.firstOrNull()?.words().equals("LIST", true) && it.size >= 4 }
            .map { row ->
                val marks = (row[1] as? Said.Row)?.all.orEmpty().map { it.words() }
                IMAPFolder(store, Imap.plain(row[3].words()), marks.toTypedArray())
            }
            .toTypedArray()

    fun exists(): Boolean =
        try {
            store.line.ask("STATUS $word (MESSAGES)")
            true
        } catch (e: ImapNo) {
            false
        }

    fun open(how: Int) {
        val said = store.line.ask((if (how == READ_WRITE) "SELECT " else "EXAMINE ") + word)
        messageCount =
            said.firstOrNull { it.getOrNull(1)?.words().equals("EXISTS", true) }?.first()?.words()?.toIntOrNull() ?: 0
    }

    fun getMessages(from: Int, to: Int): Array<Message> = Array(to - from + 1) { message(from + it) }

    private fun message(n: Int): IMAPMessage = held.getOrPut(n) { IMAPMessage(this, n) }

    internal fun line() = store.line

    /** Numbers in a row as few words: 1:4,7,9:12. */
    private fun rows(all: List<Long>): String {
        val out = StringBuilder()
        val s = all.sorted()
        var i = 0
        while (i < s.size) {
            var j = i
            while (j + 1 < s.size && s[j + 1] == s[j] + 1) j++
            if (out.isNotEmpty()) out.append(',')
            out.append(s[i])
            if (j > i) out.append(':').append(s[j])
            i = j + 1
        }
        return out.toString()
    }

    fun fetch(of: Array<Message>, what: FetchProfile) {
        val mine = of.map { it as IMAPMessage }
        for (some in mine.chunked(1000)) {
            if (some.isEmpty()) continue
            val said =
                store.line.ask("FETCH " + rows(some.map { it.place.toLong() }) + " (UID RFC822.SIZE INTERNALDATE)")
            for (row in said) take(row)
        }
    }

    private fun take(row: List<Said>): IMAPMessage? {
        if (!row.getOrNull(1)?.words().equals("FETCH", true)) return null
        val m = message(row[0].words().toIntOrNull() ?: return null)
        val list = (row.getOrNull(2) as? Said.Row)?.all ?: return m
        for (i in 0 until list.size - 1 step 2) {
            val v = list[i + 1].words()
            when (list[i].words().uppercase()) {
                "UID" -> m.uid = v.toLong()
                "RFC822.SIZE" -> m.bytes = v.toLong()
                "INTERNALDATE" -> m.got = date(v)
            }
        }
        return m
    }

    /** "17-Jul-1996 02:44:25 -0700". */
    private fun date(text: String): Date? = runCatching {
        val (day, clock, zone) = text.trim().split(' ')
        val (d, m, y) = day.split('-')
        val (h, min, s) = clock.split(':').map { it.toInt() }
        val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val off = zone.drop(1).toInt().let { it / 100 * 60 + it % 100 } * if (zone[0] == '-') -1 else 1
        val at = LocalDateTime.of(y.toInt(), months.indexOf(m.lowercase()) + 1, d.toInt(), h, min, s)
        Date((at.toEpochSecond(ZoneOffset.UTC) - off * 60L) * 1000)
    }
        .getOrNull()

    fun getUID(m: Message): Long = (m as IMAPMessage).uid

    fun search(what: SearchTerm): Array<Message> =
        store.line
            .ask("SEARCH " + what.words())
            .filter { it.firstOrNull()?.words().equals("SEARCH", true) }
            .flatMap { row -> row.drop(1).mapNotNull { it.words().toIntOrNull() } }
            .sorted()
            .map { message(it) as Message }
            .toTypedArray()

    fun getMessagesByUID(uids: LongArray): Array<Message?> {
        if (uids.isEmpty()) return emptyArray()
        val got =
            store.line.ask("UID FETCH " + rows(uids.toList()) + " (UID)").mapNotNull { take(it) }.associateBy { it.uid }
        return Array(uids.size) { got[uids[it]] }
    }

    private fun uids(of: Array<Message>) = rows(of.map { (it as IMAPMessage).uid })

    fun moveMessages(of: Array<Message>, to: IMAPFolder) {
        if ("MOVE" !in store.line.can) throw MessagingException("MOVE not supported")
        store.line.ask("UID MOVE " + uids(of) + " " + to.word)
    }

    fun copyMessages(of: Array<Message>, to: IMAPFolder) {
        store.line.ask("UID COPY " + uids(of) + " " + to.word)
    }

    fun setFlags(of: Array<Message>, which: Flags, on: Boolean) {
        store.line.ask("UID STORE " + uids(of) + (if (on) " +" else " -") + "FLAGS (" + which.flag.word + ")")
    }

    fun expunge(of: Array<Message>) {
        store.line.ask(if ("UIDPLUS" in store.line.can) "UID EXPUNGE " + uids(of) else "EXPUNGE")
    }

    fun appendMessages(all: Array<out Message>) {
        for (m in all) {
            val bytes = ByteArrayOutputStream().also { m.writeTo(it) }.toByteArray()
            store.line.ask("APPEND " + word + " {" + bytes.size + "}", bytes)
        }
    }

    fun close(expunge: Boolean) {
        runCatching { store.line.ask("CLOSE") }
        held.clear()
    }
}

/** An email still on its server: fetched whole only when it is written out or looked into. */
class IMAPMessage internal constructor(private val folder: IMAPFolder, internal val place: Int) : Message() {
    internal var uid = 0L
    internal var bytes = -1L
    internal var got: Date? = null

    override val size: Int
        get() = bytes.toInt()

    override val receivedDate: Date?
        get() = got

    override fun writeTo(out: OutputStream) {
        folder.line().ask("FETCH $place (BODY.PEEK[])", into = out)
    }

    private val whole: MimeMessage by lazy {
        MimeMessage(ByteArrayOutputStream().also { writeTo(it) }.toByteArray().inputStream())
    }

    override val sentDate: Date?
        get() = whole.sentDate

    override val contentType: String
        get() = whole.contentType

    override val disposition: String?
        get() = whole.disposition

    override val fileName: String?
        get() = whole.fileName

    override val inputStream: InputStream
        get() = whole.inputStream

    override val content: Any
        get() = whole.content

    override fun isMimeType(kind: String): Boolean = whole.isMimeType(kind)

    override fun getHeader(name: String): Array<String>? = whole.getHeader(name)
}
