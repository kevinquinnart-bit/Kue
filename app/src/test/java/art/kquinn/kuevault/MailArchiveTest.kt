// v2026.12.24
package art.kquinn.kuevault

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.Properties
import java.util.TimeZone
import javax.mail.Flags
import javax.mail.Message
import javax.mail.Part
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Mail's archive run against a real IMAP mail server (GreenMail, started inside the test), not a stand-in: what goes
 * in, what comes out, the check, the year file, the bin and putting back. Gmail itself is not reached by these tests.
 */
class MailArchiveTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: GreenMail
    private val user = "martin@example.com"
    private val pw = "abcdabcdabcdabcd"
    private val london = TimeZone.getTimeZone("Europe/London")

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        Calendar.getInstance(london)
            .apply {
                clear()
                set(y, m - 1, d, h, 0)
            }
            .time

    private fun email(
        subject: String,
        body: String,
        from: String = "Sam <sam@example.com>",
        attach: String? = null,
    ): MimeMessage {
        val m = MimeMessage(Session.getInstance(Properties()))
        m.setFrom(InternetAddress(from))
        m.setRecipients(Message.RecipientType.TO, user)
        m.subject = subject
        if (attach == null) m.setText(body)
        else {
            val mp = MimeMultipart()
            mp.addBodyPart(MimeBodyPart().apply { setText(body) })
            mp.addBodyPart(
                MimeBodyPart().apply {
                    setText("receipt words")
                    fileName = attach
                    disposition = Part.ATTACHMENT
                }
            )
            m.setContent(mp)
        }
        m.saveChanges()
        return m
    }

    @Before
    fun start() {
        server = GreenMail(ServerSetup(0, null, ServerSetup.PROTOCOL_IMAP))
        server.start()
        server.setUser(user, user, pw)
        val inbox = server.managers.imapHostManager.getInbox(server.managers.userManager.getUserByEmail(user))
        inbox.appendMessage(
            email("Boiler service 2014", "Your boiler is booked.\nFrom here on it's yearly."),
            Flags(),
            at(2014, 3, 2),
        )
        inbox.appendMessage(
            email("Holiday photos", "Lovely week in Kerry", attach = "receipt.pdf"),
            Flags(),
            at(2014, 8, 10),
        )
        inbox.appendMessage(email("New year", "Happy new year"), Flags(), at(2014, 12, 31, 23))
        inbox.appendMessage(email("Tax return", "Done for 2015"), Flags(), at(2015, 1, 20))
        inbox.appendMessage(
            email("Paint order", "Canvas and oils", from = "Art Shop <shop@example.com>"),
            Flags(),
            at(2016, 6, 1),
        )
        server.managers.imapHostManager.createMailbox(server.managers.userManager.getUserByEmail(user), "[Gmail]/Trash")
    }

    @After fun stop() = server.stop()

    // GreenMail gives an email's size without its header lines (Gmail gives the whole size), so here the size is
    // the whole email as the server sends it.
    private val fullSize: (Message) -> Long = { m ->
        ByteArrayOutputStream().also { m.writeTo(it) }.size().toLong()
    }

    private fun archive() =
        MailArchive(user, pw, host = "127.0.0.1", port = server.imap.port, ssl = false, sizeOf = fullSize)

    @Test
    fun wrongPasswordIsSaidPlainly() {
        val bad =
            MailArchive(
                user,
                "wrongwrongwrongw",
                host = "127.0.0.1",
                port = server.imap.port,
                ssl = false,
                sizeOf = fullSize,
            )
        assertTrue(runCatching { bad.check() }.exceptionOrNull() is MailArchive.WrongPassword)
        assertTrue(archive().check())
    }

    @Test
    fun yearsAreCounted() {
        val years = MailArchive.years(archive().everything(), london)
        assertEquals(listOf(2014, 2015, 2016), years.map { it.year })
        assertEquals(listOf(3, 1, 1), years.map { it.count })
        assertTrue(years.all { it.bytes > 0 })
    }

    @Test
    fun aYearComesOutWholeAndChecked() {
        val dir = tmp.newFolder("2014")
        val saved = ArrayList<File>()
        val remotes = archive().bringYear(2014, dir, london, { _, _, _ -> }, { f, _ -> saved += f })
        assertEquals(3, remotes.size)
        assertEquals(3, saved.size)
        val (ok, missing) = MailArchive.check(dir, remotes)
        assertEquals(3, ok.size)
        assertTrue(missing.isEmpty())
        // Each file is exactly the size the server gives for the email.
        for (r in remotes) assertEquals(r.size, File(dir, "${r.uid}.eml").length())
        // The 31 December 23:00 email belongs to 2014 by London time, not to 2015.
        assertTrue(saved.any { MailRead.info(it).subject == "New year" })
    }

    @Test
    fun aSecondRunFetchesNothingAgain() {
        val dir = tmp.newFolder("2014")
        archive().bringYear(2014, dir, london, { _, _, _ -> }, { _, _ -> })
        var again = 0
        archive().bringYear(2014, dir, london, { _, _, _ -> }, { _, _ -> again++ })
        assertEquals(0, again)
    }

    @Test
    fun aMissingOrCutShortEmailMeansNotSafe() {
        val dir = tmp.newFolder("2014")
        val remotes = archive().bringYear(2014, dir, london, { _, _, _ -> }, { _, _ -> })
        File(dir, "${remotes[0].uid}.eml").writeText("cut short")
        File(dir, "${remotes[1].uid}.eml").delete()
        val (ok, missing) = MailArchive.check(dir, remotes)
        assertEquals(1, ok.size)
        assertEquals(2, missing.size)
    }

    @Test
    fun theYearFileHoldsEveryEmailAndQuotesFromLines() {
        val dir = tmp.newFolder("2014")
        archive().bringYear(2014, dir, london, { _, _, _ -> }, { _, _ -> })
        val mbox = File(tmp.root, "2014.mbox")
        assertEquals(3, MailArchive.toMbox(dir, mbox))
        assertEquals(3, MailArchive.countMbox(mbox))
        // "From here on" inside the boiler email is marked, so it can't start a fourth email.
        assertTrue(mbox.readText().contains(">From here on"))
    }

    @Test
    fun movingToTheBinTakesThemOutOfAllMail() {
        val dir = tmp.newFolder("2014")
        val a = archive()
        val remotes = a.bringYear(2014, dir, london, { _, _, _ -> }, { _, _ -> })
        val (ok, _) = MailArchive.check(dir, remotes)
        assertEquals(3, a.toBin(ok))
        val left = MailArchive.years(a.everything(), london)
        assertFalse(left.any { it.year == 2014 })
        assertEquals(2, left.sumOf { it.count })
    }

    @Test
    fun anEmailCanBePutBack() {
        val dir = tmp.newFolder("2016")
        val a = archive()
        val remotes = a.bringYear(2016, dir, london, { _, _, _ -> }, { _, _ -> })
        a.toBin(remotes.map { it.uid })
        assertEquals(4, a.everything().size)
        a.putBack(File(dir, "${remotes[0].uid}.eml"))
        assertEquals(5, a.everything().size)
    }

    @Test
    fun readingAnEmailForTheSearch() {
        val dir = tmp.newFolder("2014")
        archive().bringYear(2014, dir, london, { _, _, _ -> }, { _, _ -> })
        val infos = dir.listFiles()!!.map { MailRead.info(it) }
        val holiday = infos.first { it.subject == "Holiday photos" }
        assertTrue(holiday.from.contains("sam@example.com"))
        assertTrue(holiday.text.contains("Kerry"))
        assertEquals(listOf("receipt.pdf"), holiday.attachments)
    }

    @Test
    fun searchWords() {
        val p = MailSearch.parse("boiler from:sam 2014 attachment")
        assertEquals(listOf("boiler"), p.words)
        assertEquals(listOf("sam"), p.from)
        assertEquals(2014, p.year)
        assertTrue(p.attachments)
        assertEquals("boiler* sender:sam*", MailSearch.match(p))
        // Anything typed that could break the search is taken out.
        assertEquals("tax* return*", MailSearch.match(MailSearch.parse("tax\"return")))
        assertEquals("", MailSearch.match(MailSearch.parse("  ")))
    }
}
