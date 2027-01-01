// v2027.1.1.1
package art.kquinn.kuephone

import android.content.Context
import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Quick dial: how each person is called, how big they are drawn, who rang, and the ringtones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickDialTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun fit(
        people: Int,
        across: Int,
        step: Int = Dial.FILL,
        tall: Float = 374f,
        name: Int? = null,
        pressed: Boolean = true,
    ) = Dial.Fit(across, 332f, tall, step, name, pressed).let { f -> f.cap to f.photo(minOf(people, f.cap)) }

    @Test
    fun eachPersonHasTheirOwnWay() {
        Phone.init(context)
        assertEquals("nobody has chosen anything: it asks", "", Calls.byOf(7L))
        Phone.chooseDialBy(Calls.PHONE)
        Phone.chooseWay(7L, "com.whatsapp")
        assertEquals("com.whatsapp", Calls.byOf(7L))
        assertEquals(Calls.PHONE, Calls.byOf(8L))
        Phone.chooseWay(8L, "")
        Phone.init(context)
        assertEquals("kept for the next time it starts", "com.whatsapp", Calls.byOf(7L))
        assertEquals("asks for this one, whatever the others do", "", Calls.byOf(8L))
    }

    @Test
    fun photosFillTheirPlaces() {
        val (room, photo) = fit(15, 5)
        assertTrue("everyone is there", room >= 15)
        assertTrue("as wide as their place: $photo", photo in 60..66)
        assertTrue("bigger than the largest of the set sizes", photo > fit(15, 5, step = 3).second)
        assertTrue("four across has them all too", fit(15, 4).let { it.first >= 15 && it.second >= 60 })
    }

    @Test
    fun aSmallerPlaceIsOnlyForAsLongAsItLasts() {
        // Too many rows for the height: drawn smaller there, and as big as before where there is room again.
        val big = fit(15, 5).second
        assertTrue(fit(15, 3).second < big)
        assertEquals(big, fit(15, 5).second)
        val l = Layout().copy(dialPhoto = mapOf(3 to Dial.FILL), dialName = mapOf(3 to 20))
        val back = Layout.fromJson(l.toJson())!!
        assertEquals(Dial.FILL, back.photoStepFor(3))
        assertEquals(20, back.nameFor(3))
        assertNull(back.nameFor(4))
    }

    @Test
    fun aBiggerNameTakesItsRoomFromThePhotoOnlyWhereItMust() {
        assertEquals("three rows have room for both", fit(15, 5).second, fit(15, 5, name = 20).second)
        assertTrue("four rows don't", fit(15, 4, name = 24).second < fit(15, 4).second)
    }

    @Test
    fun setSizesAreAsTheyWere() {
        for ((step, size) in listOf(0 to 33, 1 to 42, 2 to 52)) assertEquals(
            size,
            fit(15, 5, step, pressed = false).second,
        )
        assertEquals("never wider than its place", 56, fit(15, 5, 3, pressed = false).second)
    }

    private fun call(number: String, type: Int, date: Long, times: Int = 1, hidden: Boolean = false) =
        Dialler.Recent(List(times) { date - it }, number, null, type, date, 0, hidden, List(times) { date - it })

    @Test
    fun whoRangIsTheNewestMissedCalls() {
        val missed = CallLog.Calls.MISSED_TYPE
        val calls =
            listOf(
                call("07700900123", missed, 900),
                call("07700900124", CallLog.Calls.INCOMING_TYPE, 800),
                call("07700900125", missed, 700, times = 3),
                call("07700900123", missed, 600),
                call("07700900126", missed, 500),
            )
        assertEquals(listOf("07700900123"), Waiting.newest(calls, 1).map { it.number })
        val three = Waiting.newest(calls, 3)
        assertEquals(listOf("07700900123" to 1, "07700900125" to 2), three.map { it.number to it.ids.size })
        val five = Waiting.newest(calls, 5)
        assertEquals(
            "one person once",
            listOf("07700900123" to 2, "07700900125" to 3),
            five.map { it.number to it.ids.size },
        )
        assertEquals("at their latest", 900, five.first().date)
    }

    @Test
    fun aNoticeSaysWho() {
        assertEquals("Maeve", Waiting.nameIn("Missed call", "Maeve"))
        assertEquals("Maeve", Waiting.nameIn("Maeve", "Missed call"))
        assertEquals("Maeve", Waiting.nameIn("Missed call", "Maeve\n4:02 pm"))
        assertEquals("2 missed calls", Waiting.nameIn("2 missed calls", ""))
    }

    private fun note(missed: Boolean, count: Int = 1) = Dots.Note("k", "", "", 0, null, true, missed, count)

    @Test
    fun theCardSaysWhatItHolds() {
        assertEquals("Missed call", Waiting.title("fn_phone", listOf(note(true))))
        assertEquals("3 missed calls", Waiting.title("fn_phone", listOf(note(true, 2), note(true))))
        assertEquals("Phone", Waiting.title("fn_phone", listOf(note(true), note(false))))
        assertEquals("Messages", Waiting.title("fn_messages", listOf(note(false), note(false))))
        assertEquals("New message", Waiting.title("fn_messages", emptyList(), 1))
        assertEquals("3 new messages", Waiting.title("fn_messages", emptyList(), 3))
        assertEquals("Phone", Waiting.title("fn_phone", listOf(note(true)), 1))
    }

    @Test
    fun everyRingtoneIsThere() {
        assertEquals(Ringtones.ALL.size, Ringtones.ALL.map { it.sound }.distinct().size)
        assertEquals(Ringtones.ALL.size, Ringtones.ALL.map { it.file }.distinct().size)
        for (t in Ringtones.ALL) {
            val sound = context.resources.openRawResource(t.sound).use { it.readBytes() }
            assertEquals(t.name, "OggS", String(sound, 0, 4, Charsets.US_ASCII))
            // The name in the sound itself is the one the phone lists, and the one it is known by here.
            val words = String(sound, 0, 4_096, Charsets.UTF_8)
            assertTrue(t.name, words.contains("title=" + t.title, ignoreCase = true))
            assertEquals(t.name, Ringtones.short(t.title))
        }
        assertEquals("another app's keeps its name", "Argon", Ringtones.short("Argon"))
    }
}
