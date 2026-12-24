// v2026.12.24
package art.kquinn.kuevault

// Mail, the archive out of Gmail. Plain Java mail code, no Android, so the tests run it against a real mail server.

import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.TimeZone
import javax.mail.Address
import javax.mail.AuthenticationFailedException
import javax.mail.FetchProfile
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility
import javax.mail.search.AndTerm
import javax.mail.search.ComparisonTerm
import javax.mail.search.ReceivedDateTerm

/**
 * Gmail's mail, brought out a year at a time over IMAP, the standard way mail programs read mail, signed in with a
 * Gmail app password (no Google review needed, nothing passes through any server of ours).
 *
 * Each email is kept as its own file, exactly as Gmail sends it (".eml": any mail program opens it), named by its
 * number in Gmail's "All Mail". A year counts as safe only once every email Gmail has for that year is here and each
 * file is the exact size Gmail says it is.
 */
class MailArchive(
    val user: String,
    private val password: String,
    private val host: String = "imap.gmail.com",
    private val port: Int = 993,
    private val ssl: Boolean = true,
    /**
     * Each email's full size as the server gives it. Gmail's own figure (RFC822.SIZE) is exact. Only the tests pass
     * another way, because their small test server counts the size without the email's header lines.
     */
    private val sizeOf: (Message) -> Long = { it.size.toLong().coerceAtLeast(0) },
) {
    /** One year in Gmail: how many emails and how much space. */
    data class Year(val year: Int, val count: Int, val bytes: Long)

    /** An email in Gmail: its number in All Mail, its size, and when Gmail got it. */
    data class Remote(val uid: Long, val size: Long, val received: Long)

    class WrongPassword(message: String) : Exception(message)

    private val protocol = if (ssl) "imaps" else "imap"

    fun session(): Session {
        val p = Properties()
        p["mail.store.protocol"] = protocol
        p["mail.$protocol.host"] = host
        p["mail.$protocol.port"] = port.toString()
        // Read without marking anything as read in Gmail.
        p["mail.$protocol.peek"] = "true"
        p["mail.$protocol.connectiontimeout"] = "20000"
        p["mail.$protocol.timeout"] = "120000"
        p["mail.$protocol.partialfetch"] = "false"
        p["mail.$protocol.fetchsize"] = (1 shl 20).toString()
        if (ssl) p["mail.$protocol.ssl.checkserveridentity"] = "true"
        return Session.getInstance(p)
    }

    fun <T> open(work: (IMAPStore) -> T): T {
        val store = session().getStore(protocol) as IMAPStore
        try {
            store.connect(host, port, user, password)
        } catch (e: AuthenticationFailedException) {
            throw WrongPassword("Gmail turned the address or app password down.")
        }
        try {
            return work(store)
        } finally {
            runCatching { store.close() }
        }
    }

    /** Checks the address and app password: true when Gmail lets KueVault in. */
    fun check(): Boolean = open { true }

    /** Gmail's "All Mail": every email whatever its labels. Its name differs by country ("[Google Mail]" in the UK). */
    fun allMail(store: IMAPStore): IMAPFolder =
        specialUse(store, "\\All")
            ?: listOf("[Gmail]/All Mail", "[Google Mail]/All Mail")
                .map { store.getFolder(it) as IMAPFolder }
                .firstOrNull { it.exists() }
            ?: store.getFolder("INBOX") as IMAPFolder

    /** Gmail's bin: emails there are kept 30 days, then Gmail deletes them for good. */
    fun trash(store: IMAPStore): IMAPFolder? =
        specialUse(store, "\\Trash")
            ?: listOf("[Gmail]/Trash", "[Google Mail]/Bin", "[Gmail]/Bin", "[Google Mail]/Trash")
                .map { store.getFolder(it) as IMAPFolder }
                .firstOrNull { it.exists() }

    private fun specialUse(store: IMAPStore, attribute: String): IMAPFolder? = runCatching {
        store.defaultFolder
            .list("*")
            .map { it as IMAPFolder }
            .firstOrNull { f -> f.attributes.any { it.equals(attribute, ignoreCase = true) } }
    }
        .getOrNull()

    /** Every email in All Mail with its size and date, read [batch] at a time so [progress] can move. */
    fun everything(progress: (done: Int, total: Int) -> Unit = { _, _ -> }, batch: Int = 2000): List<Remote> =
        open { store ->
            val folder = allMail(store)
            folder.open(Folder.READ_ONLY)
            try {
                val total = folder.messageCount
                val out = ArrayList<Remote>(total)
                val fp =
                    FetchProfile().apply {
                        add(UIDFolder.FetchProfileItem.UID)
                        add(FetchProfile.Item.SIZE)
                        add(IMAPFolder.FetchProfileItem.INTERNALDATE)
                    }
                var start = 1
                while (start <= total) {
                    val end = minOf(total, start + batch - 1)
                    val msgs = folder.getMessages(start, end)
                    folder.fetch(msgs, fp)
                    for (m in msgs) out +=
                        Remote(folder.getUID(m), sizeOf(m), (m.receivedDate ?: m.sentDate ?: Date(0)).time)
                    progress(end, total)
                    start = end + 1
                }
                out
            } finally {
                runCatching { folder.close(false) }
            }
        }

    /**
     * Brings [year] into [dir], one file per email, skipping any already here at the right size. [onSaved] is told of
     * each new file (to add it to the search). Gives back every email Gmail has for the year, to check against.
     */
    fun bringYear(
        year: Int,
        dir: File,
        zone: TimeZone,
        progress: (done: Int, total: Int, bytes: Long) -> Unit,
        onSaved: (File, Remote) -> Unit,
        stop: () -> Boolean = { false },
    ): List<Remote> = open { store ->
        dir.mkdirs()
        val folder = allMail(store)
        folder.open(Folder.READ_ONLY)
        try {
            val (from, to) = yearSpan(year, zone)
            val found =
                folder.search(
                    AndTerm(ReceivedDateTerm(ComparisonTerm.GE, from), ReceivedDateTerm(ComparisonTerm.LT, to))
                )
            val fp =
                FetchProfile().apply {
                    add(UIDFolder.FetchProfileItem.UID)
                    add(FetchProfile.Item.SIZE)
                    add(IMAPFolder.FetchProfileItem.INTERNALDATE)
                }
            folder.fetch(found, fp)
            // The server searches by its own day; the year's edges are settled here by the exact time.
            val remotes =
                found
                    .map { m -> m to Remote(folder.getUID(m), sizeOf(m), (m.receivedDate ?: Date(0)).time) }
                    .filter { (_, r) -> yearOf(r.received, zone) == year }
            var bytes = 0L
            remotes.forEachIndexed { i, (m, r) ->
                if (stop()) return@open remotes.map { it.second }
                val file = File(dir, r.uid.toString() + ".eml")
                if (!(file.exists() && file.length() == r.size)) {
                    val part = File(dir, r.uid.toString() + ".part")
                    FileOutputStream(part).use { out -> rawTo(m, out) }
                    if (!part.renameTo(file)) {
                        file.delete()
                        part.renameTo(file)
                    }
                    file.setLastModified(r.received)
                    onSaved(file, r)
                }
                bytes += r.size
                progress(i + 1, remotes.size, bytes)
            }
            remotes.map { it.second }
        } finally {
            runCatching { folder.close(false) }
        }
    }

    /** The email exactly as Gmail holds it: unchanged, Java mail sends Gmail's own bytes straight through. */
    private fun rawTo(m: Message, out: OutputStream) = m.writeTo(out)

    /**
     * Moves [uids] (in All Mail) to Gmail's bin. Gmail keeps them there 30 days, then deletes them for good, freeing
     * the space. Gives back how many were moved.
     */
    fun toBin(uids: Collection<Long>, chunk: Int = 500): Int = open { store ->
        val folder = allMail(store)
        val bin = trash(store) ?: throw IllegalStateException("Gmail's bin couldn't be found.")
        folder.open(Folder.READ_WRITE)
        try {
            var moved = 0
            for (part in uids.toList().chunked(chunk)) {
                val msgs = folder.getMessagesByUID(part.toLongArray()).filterNotNull().toTypedArray()
                if (msgs.isEmpty()) continue
                runCatching { folder.moveMessages(msgs, bin) }
                    .getOrElse {
                        // A server without MOVE: copy to the bin, then mark gone here.
                        folder.copyMessages(msgs, bin)
                        folder.setFlags(msgs, Flags(Flags.Flag.DELETED), true)
                        folder.expunge(msgs)
                    }
                moved += msgs.size
            }
            moved
        } finally {
            runCatching { folder.close(false) }
        }
    }

    /** Puts one archived email back into Gmail's inbox, as it was. */
    fun putBack(file: File, folderName: String = "INBOX") = open { store ->
        val folder = store.getFolder(folderName)
        folder.open(Folder.READ_WRITE)
        try {
            val msg = FileInputStream(file).use { MimeMessage(session(), it) }
            folder.appendMessages(arrayOf(msg))
        } finally {
            runCatching { folder.close(false) }
        }
    }

    companion object {
        fun yearSpan(year: Int, zone: TimeZone): Pair<Date, Date> {
            val c =
                Calendar.getInstance(zone).apply {
                    clear()
                    set(year, Calendar.JANUARY, 1)
                }
            val from = c.time
            c.add(Calendar.YEAR, 1)
            return from to c.time
        }

        fun yearOf(ms: Long, zone: TimeZone): Int =
            Calendar.getInstance(zone).apply { timeInMillis = ms }.get(Calendar.YEAR)

        /** Emails per year, oldest first. */
        fun years(all: List<Remote>, zone: TimeZone): List<Year> =
            all.groupBy { yearOf(it.received, zone) }
                .map { (y, l) -> Year(y, l.size, l.sumOf { it.size }) }
                .sortedBy { it.year }

        /**
         * Checks a year on the phone against Gmail: the uids that are here at exactly the right size, and what's
         * missing.
         */
        fun check(dir: File, remotes: List<Remote>): Pair<List<Long>, List<Long>> {
            val ok = ArrayList<Long>()
            val missing = ArrayList<Long>()
            for (r in remotes) {
                val f = File(dir, r.uid.toString() + ".eml")
                if (f.exists() && f.length() == r.size) ok += r.uid else missing += r.uid
            }
            return ok to missing
        }

        /**
         * Joins a year's emails into one ".mbox" file, the standard many-emails-in-one-file that Thunderbird and other
         * mail programs open (the "mboxrd" kind: a "From " line before each email, and any line in an email starting
         * with "From " given a ">" first so it can't be mistaken for the next email). Gives back how many went in.
         */
        fun toMbox(dir: File, target: File): Int {
            val files =
                dir.listFiles { f -> f.name.endsWith(".eml") }
                    .orEmpty()
                    .sortedBy { it.name.removeSuffix(".eml").toLongOrNull() ?: 0 }
            val asc =
                SimpleDateFormat("EEE MMM dd HH:mm:ss yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            var n = 0
            target.outputStream().buffered(256 * 1024).use { out ->
                for (f in files) {
                    out.write(("From MAILER-DAEMON " + asc.format(Date(f.lastModified())) + "\n").toByteArray())
                    var lastWasNewline = true
                    f.inputStream().buffered().use { input ->
                        val line = ByteArrayOutputStream()
                        fun flush() {
                            val b = line.toByteArray()
                            if (isFromLine(b)) out.write('>'.code)
                            out.write(b)
                            line.reset()
                        }
                        while (true) {
                            val c = input.read()
                            if (c < 0) break
                            line.write(c)
                            if (c == '\n'.code) {
                                flush()
                                lastWasNewline = true
                            } else lastWasNewline = false
                        }
                        if (line.size() > 0) flush()
                    }
                    if (!lastWasNewline) out.write('\n'.code)
                    out.write('\n'.code)
                    n++
                }
            }
            return n
        }

        /** A line that, after any ">" marks, starts "From ". */
        private fun isFromLine(b: ByteArray): Boolean {
            var i = 0
            while (i < b.size && b[i] == '>'.code.toByte()) i++
            val from = "From ".toByteArray()
            if (b.size - i < from.size) return false
            for (k in from.indices) if (b[i + k] != from[k]) return false
            return true
        }

        /** Counts the emails in an mbox file, for checking a copy. */
        fun countMbox(file: File): Int =
            file.bufferedReader(Charsets.ISO_8859_1).useLines { lines -> lines.count { it.startsWith("From ") } }
    }
}

/** What the search and the list need from one email, read from its file. */
data class MailInfo(
    val from: String,
    val to: String,
    val subject: String,
    val date: Long,
    val text: String,
    val attachments: List<String>,
)

object MailRead {
    fun session(): Session = Session.getInstance(Properties())

    fun open(file: File): MimeMessage =
        FileInputStream(file).use { MimeMessage(session(), it).also { m -> m.allHeaders } }

    /** The people, subject, date, the words (up to [maxText] letters) and attachment names of an email. */
    fun info(file: File, maxText: Int = 4000): MailInfo {
        val m = FileInputStream(file).use { MimeMessage(session(), it).also { msg -> msg.content } }
        val text = StringBuilder()
        val names = ArrayList<String>()
        runCatching { walk(m, text, names, maxText) }
        return MailInfo(
            from = runCatching { m.from?.joinToString { who(it) } }.getOrNull().orEmpty(),
            to =
                runCatching { m.getRecipients(Message.RecipientType.TO)?.joinToString { who(it) } }
                    .getOrNull()
                    .orEmpty(),
            subject = runCatching { m.subject }.getOrNull().orEmpty(),
            date = runCatching { (m.sentDate ?: m.receivedDate)?.time }.getOrNull() ?: file.lastModified(),
            text = text.toString().replace(Regex("\\s+"), " ").trim().take(maxText),
            attachments = names,
        )
    }

    fun who(a: Address): String =
        (a as? InternetAddress)?.let { ia ->
            ia.personal?.takeIf { it.isNotBlank() }?.let { it + " <" + ia.address + ">" } ?: ia.address
        } ?: a.toString()

    private fun walk(p: Part, text: StringBuilder, names: MutableList<String>, max: Int) {
        val name = runCatching { p.fileName?.let { MimeUtility.decodeText(it) } }.getOrNull()
        if (name != null && (Part.ATTACHMENT.equals(p.disposition, true) || !p.isMimeType("text/*"))) {
            names += name
            return
        }
        when {
            p.isMimeType("multipart/alternative") -> {
                val mp = p.content as Multipart
                // The plain words if there are any, else the HTML's words.
                val plain = (0 until mp.count).map { mp.getBodyPart(it) }.firstOrNull { it.isMimeType("text/plain") }
                if (plain != null) walk(plain, text, names, max)
                else for (i in 0 until mp.count) walk(mp.getBodyPart(i), text, names, max)
            }
            p.isMimeType("multipart/*") -> {
                val mp = p.content as Multipart
                for (i in 0 until mp.count) walk(mp.getBodyPart(i), text, names, max)
            }
            p.isMimeType("message/rfc822") -> runCatching { walk(p.content as Part, text, names, max) }
            p.isMimeType("text/plain") -> if (text.length < max) text.append(p.content.toString()).append(' ')
            p.isMimeType("text/html") -> if (text.length < max) text.append(stripHtml(p.content.toString())).append(' ')
        }
    }

    fun stripHtml(html: String): String =
        html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")

    /** The part to show: the email's HTML if it has some, else its plain words. Second: true when it is HTML. */
    fun body(m: MimeMessage): Pair<String, Boolean> {
        var html: String? = null
        var plain: String? = null
        fun go(p: Part) {
            when {
                p.fileName != null && Part.ATTACHMENT.equals(p.disposition, true) -> {}
                p.isMimeType("text/html") -> if (html == null) html = p.content.toString()
                p.isMimeType("text/plain") -> if (plain == null) plain = p.content.toString()
                p.isMimeType("multipart/*") -> {
                    val mp = p.content as Multipart
                    for (i in 0 until mp.count) go(mp.getBodyPart(i))
                }
                p.isMimeType("message/rfc822") -> runCatching { go(p.content as Part) }
            }
        }
        runCatching { go(m) }
        return html?.let { it to true } ?: ((plain ?: "") to false)
    }

    /** Each attachment: its name, and how to read it. */
    fun attachments(m: MimeMessage): List<Part> {
        val out = ArrayList<Part>()
        fun go(p: Part) {
            when {
                p.isMimeType("multipart/*") -> {
                    val mp = p.content as Multipart
                    for (i in 0 until mp.count) go(mp.getBodyPart(i))
                }
                p.fileName != null -> out += p
            }
        }
        runCatching { go(m) }
        return out
    }
}
