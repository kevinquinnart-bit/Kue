// v2027.1.1
package art.kquinn.kuephone

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import art.kquinn.kuephone.AppCall.Hand
import art.kquinn.kuephone.AppCall.Thing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A WhatsApp call kept in KuePhone: which of WhatsApp's buttons is which, and what tells of a call. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppCallTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun words(w: String, id: String = "") = Thing(id, w, false)

    private fun button(w: String, id: String = "", lit: Boolean = false) = Thing(id, w, true, lit)

    private val no = button("Cancel", "android:id/button2")
    private val yes = button("Voice call", "android:id/button1")

    /** "Start voice call?" is answered with its yes, however the question puts it. */
    @Test
    fun theQuestionIsAnswered() {
        val asked = listOf(words("Call +44 7700 900123?"), words("Start voice call?"), no, yes)
        assertEquals(3, AppCall.yes(asked, "Maeve"))
        assertEquals(2, AppCall.yes(listOf(words("Maeve?"), no, button("Oui", "android:id/button1")), "Maeve"))
        // The telephone at the top of a chat, where the contact's entry opens that.
        assertEquals(1, AppCall.yes(listOf(words("Maeve"), button("Voice call", "x:id/voice_call")), "Maeve"))
    }

    /** What isn't that question is left for the person. */
    @Test
    fun nothingElseIsPressed() {
        val trouble = words("Couldn't place call. Make sure your phone has an Internet connection and try again.")
        assertEquals(-1, AppCall.yes(listOf(trouble, button("OK", "android:id/button1")), "Maeve"))
        val other = listOf(words("Delete this chat?"), no, button("Delete", "android:id/button1"))
        assertEquals(-1, AppCall.yes(other, "Maeve"))
        assertEquals(-1, AppCall.yes(listOf(words("Voice call"), button("Call settings")), "Maeve"))
        assertEquals(-1, AppCall.yes(emptyList(), ""))
    }

    /** During a call its buttons are found by their ids, and by their words when those have changed. */
    @Test
    fun itsButtonsAreFound() {
        val ids =
            listOf(
                words("Maeve", "com.whatsapp:id/title"),
                button("", "com.whatsapp:id/audio_route_button"),
                button("Turn off video", "com.whatsapp:id/camera_button"),
                button("Mute", "com.whatsapp:id/mute_button"),
                button("Leave call", "com.whatsapp:id/end_call_button"),
            )
        assertEquals(listOf(4, 3, 1), Hand.entries.map { AppCall.find(ids, it) })
        val named = listOf(words("Speaker"), button("Speaker"), button("Unmute"), button("End call"), button("End"))
        assertEquals(listOf(3, 2, 1), Hand.entries.map { AppCall.find(named, it) })
        assertEquals(-1, AppCall.find(listOf(button("Send"), button("Calendar")), Hand.END))
    }

    @Test
    fun whetherTheMicrophoneIsOff() {
        assertEquals(true, AppCall.muted(listOf(button("Unmute", "x:id/mute_button"))))
        assertEquals(true, AppCall.muted(listOf(button("", "x:id/mute_button", lit = true))))
        assertEquals(false, AppCall.muted(listOf(button("Mute", "x:id/mute_button"))))
        // It says nothing either way.
        assertNull(AppCall.muted(listOf(button("", "x:id/mute_button"))))
        assertNull(AppCall.muted(emptyList()))
    }

    /** A call that is on; not one coming in, one that was missed, nor a message. */
    @Test
    fun whatTellsOfACall() {
        val hang = PendingIntent.getBroadcast(context, 1, Intent("hang"), PendingIntent.FLAG_IMMUTABLE)
        fun note(type: Int, ongoing: Boolean = true, category: String? = Notification.CATEGORY_CALL, act: String = "") =
            Notification.Builder(context, "x")
                .setOngoing(ongoing)
                .setCategory(category)
                .apply {
                    if (act.isNotEmpty())
                        addAction(Notification.Action.Builder(null as Icon?, act, hang).build())
                }
                .build()
                .also { if (type > 0) it.extras.putInt("android.callType", type) }
        assertTrue(AppCall.isCall(note(2)))
        assertTrue(AppCall.isCall(note(0, act = "Hang up")))
        assertFalse(AppCall.isCall(note(1, act = "Hang up")))
        assertFalse(AppCall.isCall(note(0)))
        assertFalse(AppCall.isCall(note(0, act = "Call back")))
        assertFalse(AppCall.isCall(note(2, ongoing = false)))
        assertFalse(AppCall.isCall(note(0, category = Notification.CATEGORY_MESSAGE, act = "End")))
    }

    /** Until Android has said yes to what it needs, a call opens WhatsApp as it always did. */
    @Test
    fun notBeforeItIsSetUp() {
        assertFalse(AppCall.can(context, "com.whatsapp"))
        AppCall.begin(context, Calls.Way(1L, 2L, "Maeve", "", "com.whatsapp"))
        assertNull(AppCall.now)
    }
}
