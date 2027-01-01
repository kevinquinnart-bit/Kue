// v2027.1.1.1
package art.kquinn.kuephone

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTelephony

/** Messages found in the notifications of WhatsApp and the phone's own texts app, however each app writes them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MessagesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val me = Person.Builder().setName("You").build()
    private val john = Person.Builder().setName("John").build()

    @Before
    fun up() {
        Report.init(app)
        Phone.init(app)
        Store.init(app)
        ShadowTelephony.ShadowSms.setDefaultSmsPackage("com.maker.texts")
    }

    @After
    fun down() {
        Messages.look(app, emptyList())
        Messages.texts = emptyList()
        Messages.wasHeard(emptyList())
    }

    private fun posted(pkg: String, id: Int, n: Notification) =
        StatusBarNotification(pkg, pkg, id, null, 1, 1, 0, n, Process.myUserHandle(), 1000L + id)

    private fun chat(build: NotificationCompat.MessagingStyle.() -> Unit): Notification =
        NotificationCompat.Builder(app, "c")
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setStyle(NotificationCompat.MessagingStyle(me).apply(build))
            .addAction(
                NotificationCompat.Action.Builder(
                        0,
                        "Reply",
                        PendingIntent.getBroadcast(app, 0, Intent("reply"), PendingIntent.FLAG_MUTABLE),
                    )
                    .addRemoteInput(RemoteInput.Builder("words").build())
                    .build()
            )
            .build()

    @Test
    fun whatsAppsAndTextsAreSeen() {
        val chat = chat {
            addMessage("Hi", 1, john)
            addMessage("Are you in?", 2, john)
        }
        val text = NotificationCompat.Builder(app, "c").setContentTitle("Mary").setContentText("Dinner at 6").build()
        Messages.look(app, listOf(posted("com.whatsapp", 1, chat), posted("com.maker.texts", 2, text)))
        assertEquals(listOf("John", "Mary"), Messages.waiting.map { it.from })
        assertEquals(listOf("John" to "Hi", "John" to "Are you in?"), Messages.waiting[0].lines)
        assertNotNull(Messages.waiting[0].answer)
        // Another app's, or one of a kind that isn't a message, isn't one.
        assertNull(Messages.of(app, posted("com.shop", 3, text)))
        assertTrue(Messages.report(app), "com.whatsapp 1, taken 1" in Messages.report(app))
    }

    @Test
    fun answeredIsNoLongerWaiting() {
        val n = chat {
            addMessage("Are you in?", 1, john)
            addMessage("Yes", 2, null as Person?)
        }
        assertNull(Messages.of(app, posted("com.whatsapp", 1, n)))
    }

    /** With nobody's name on what was said, it is from who the notification is from. */
    @Test
    fun namelessOnesAreFromTheTitle() {
        val n = chat { addMessage("Are you in?", 1, null as Person?) }
        n.extras.putCharSequence(Notification.EXTRA_TITLE, "John")
        n.extras.putCharSequence(Notification.EXTRA_TEXT, "Are you in?")
        assertEquals(listOf("John" to "Are you in?"), Messages.of(app, posted("com.whatsapp", 1, n))!!.lines)
    }

    /** Only one notification for all the chats: who each is from is on its lines. */
    @Test
    fun oneForAllTheChatsIsReadByItsLines() {
        val all =
            NotificationCompat.Builder(app, "c")
                .setGroup("g")
                .setGroupSummary(true)
                .setStyle(
                    NotificationCompat.InboxStyle().addLine("John: Hi").addLine("Mary: Dinner").addLine("John: Ring me")
                )
                .build()
        Messages.look(app, listOf(posted("com.whatsapp", 1, all)))
        assertEquals(listOf("John", "Mary"), Messages.waiting.map { it.from }.sorted())
        assertEquals(2, Messages.waiting.first { it.from == "John" }.lines.size)
        // With one for each chat as well, those are what counts.
        Messages.look(
            app,
            listOf(posted("com.whatsapp", 1, all), posted("com.whatsapp", 2, chat { addMessage("Hi", 1, john) })),
        )
        assertEquals(1, Messages.waiting.size)
    }

    /** Cleared from here: Voice doesn't offer it again, nor the text itself once its notification has gone. */
    @Test
    fun clearedIsDealtWith() {
        fun text(said: String) =
            NotificationCompat.Builder(app, "c").setContentTitle("Mary").setContentText(said).build()
        Messages.look(app, listOf(posted("com.maker.texts", 2, text("Dinner at 6"))))
        assertEquals(1, Messages.unheard().size)
        Messages.clear(app, Messages.waiting.single())
        assertTrue(Messages.unheard().isEmpty())
        val at = Phone.textsCleared
        assertTrue("texts from before now are done with", System.currentTimeMillis() - at < 60_000)
        Phone.init(app)
        assertEquals("kept for the next time it starts", at, Phone.textsCleared)
        Messages.look(app, listOf(posted("com.maker.texts", 2, text("Bring wine"))))
        assertEquals(listOf("Mary" to "Bring wine"), Messages.unheard().single().lines)
        Messages.texts =
            listOf(Messages.Waiting("sms:07700900123", Messages.TEXT, "Sam", null, listOf("Sam" to "Hi"), 1, null))
        Messages.clear(app, Messages.texts.single())
        assertTrue(Messages.texts.isEmpty())
    }

    /** A conversation has each day once, over its first message, and the time where somebody stopped. */
    @Test
    fun daysAndTimesInAConversation() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.of(2027, 1, 6)
        fun said(id: String, mine: Boolean, day: LocalDate, hour: Int, minute: Int) =
            Texts.Said(id, id, mine, day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli())
        val all =
            listOf(
                said("e", false, today, 9, 32),
                said("d", false, today, 9, 30),
                said("c", true, today.minusDays(1), 20, 0),
                said("b", false, today.minusDays(1), 19, 59),
                said("a", false, today.minusDays(20), 8, 0),
            )
        val shown =
            Texts.shown(all, today).map { s ->
                when (s) {
                    is Texts.Shown.One -> s.m.id + if (s.time) " time" else ""
                    is Texts.Shown.Day -> s.words
                }
            }
        assertEquals(
            listOf("e time", "d", "Today", "c time", "b time", "Yesterday", "a time", "17 December 2026"),
            shown,
        )
        assertTrue(Texts.shown(emptyList(), today).isEmpty())
    }

    /** In an app's only notification for them all, each has a line of its own, and they go together. */
    @Test
    fun whichNotificationItIsIn() {
        val all =
            NotificationCompat.Builder(app, "c")
                .setGroup("g")
                .setGroupSummary(true)
                .setStyle(NotificationCompat.InboxStyle().addLine("John: Hi").addLine("Mary: Dinner"))
                .build()
        val one = posted("com.whatsapp", 1, all)
        Messages.look(app, listOf(one))
        assertEquals(listOf(one.key, one.key), Messages.waiting.map { Messages.notice(it) })
        val own = posted("com.whatsapp", 2, chat { addMessage("Hi", 1, john) })
        Messages.look(app, listOf(own))
        assertEquals(own.key, Messages.notice(Messages.waiting.single()))
    }

    /** A text can be answered at its number when its notification has no answer of its own; a chat can't. */
    @Test
    fun whereATextIsAnswered() {
        fun from(who: String, pkg: String) = Messages.Waiting("k", pkg, who, null, listOf(who to "Hi"), 1, null)
        assertEquals("+44 7700 900123", Texts.numberOf(app, from("+44 7700 900123", "com.maker.texts")))
        assertEquals("07700900123", Texts.numberOf(app, from("Sam", Messages.TEXT).copy(key = "sms:07700900123")))
        assertNull("a shop's name is no number", Texts.numberOf(app, from("Shop2026", "com.maker.texts")))
        assertNull(Texts.numberOf(app, from("07700 900123", "com.whatsapp")))
    }

    /** Offered once; then only what comes after. */
    @Test
    fun onlyWhatIsNewIsOffered() {
        fun look(vararg said: String) =
            Messages.look(
                app,
                listOf(
                    posted("com.whatsapp", 1, chat { said.forEachIndexed { i, s -> addMessage(s, i.toLong(), john) } })
                ),
            )
        look("Hi")
        assertEquals(1, Messages.unheard().size)
        Messages.wasHeard(Messages.unheard())
        assertTrue(Messages.unheard().isEmpty())
        look("Hi", "Are you in?")
        assertEquals(listOf("John" to "Are you in?"), Messages.unheard().single().lines)
        // A text with no notification is there too, but not twice.
        Messages.texts =
            listOf("John", "Mum").map {
                Messages.Waiting("sms:$it", Messages.TEXT, it, null, listOf(it to "Hello"), 5, null)
            }
        assertEquals(listOf("John", "Mum"), Messages.all.map { it.from }.sorted())
    }
}
