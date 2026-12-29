// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The subtitles the cloud recorder makes: each at its moment, and none where it hasn't got to. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecorderWordsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    @After
    fun noRecorder() {
        context.getSharedPreferences("cloud", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun part(to: Long, whole: Boolean, vararg lines: Triple<Long, Long, String>) =
        RecorderWords.read(
            """{"to": $to, "whole": $whole, "never": false, "lines": [""" +
                lines.joinToString { (a, b, t) -> """[$a, $b, "$t"]""" } +
                "]}"
        )

    private fun RecorderWords.said(ms: Long): String {
        at(ms)
        return now
    }

    @Test
    fun eachLineIsUpWhileItIsSaid() {
        val words = RecorderWords()
        words.add(part(60_000, true, Triple(1_000, 3_000, "Good evening."), Triple(5_000, 8_000, "And welcome.")))
        assertEquals("", words.said(999))
        assertEquals("Good evening.", words.said(1_000))
        assertEquals("Good evening.", words.said(2_999))
        assertEquals("", words.said(3_000))
        assertEquals("And welcome.", words.said(7_000))
        assertEquals("", words.said(9_000))
        assertTrue("all of it is known, though nothing is said", words.showing)
        // Wound back.
        assertEquals("Good evening.", words.said(1_500))
    }

    /** So that nothing is looked at again before it can have changed. */
    @Test
    fun howLongALineStands() {
        val words = RecorderWords()
        words.add(part(60_000, true, Triple(1_000, 3_000, "One."), Triple(5_000, 8_000, "Two.")))
        assertEquals(1_000, words.at(0))
        assertEquals(500, words.at(2_500))
        assertEquals(1_500, words.at(3_500))
        assertTrue("nothing after the last", words.at(9_000) > 1_000_000)
    }

    @Test
    fun aLineInTwoRowsStaysInTwo() {
        val words = RecorderWords()
        words.add(
            RecorderWords.read(
                """{"to": 9000, "whole": true, "lines": [[0, 2000, "I think it has to be\nthe light."]]}"""
            )
        )
        assertEquals("I think it has to be\nthe light.", words.said(0))
    }

    /** While the recorder is still at it, the rest comes in parts, and what isn't known yet is left to this device. */
    @Test
    fun theRestComesAsItIsMade() {
        val words = RecorderWords()
        assertFalse(words.answered)
        words.add(part(0, false))
        assertTrue(words.answered)
        assertFalse(words.done)
        assertTrue(words.coming)
        assertFalse("nothing made yet", words.showing)
        words.add(part(20_000, false, Triple(1_000, 3_000, "One.")))
        words.at(10_000)
        assertTrue(words.showing)
        words.at(20_000)
        assertFalse("not as far as this", words.showing)
        // The last one is sent again when it is asked for from where it began.
        words.add(part(40_000, false, Triple(1_000, 3_000, "One."), Triple(20_000, 22_000, "Two.")))
        assertEquals("Two.", words.said(21_000))
        words.add(part(41_000, true, Triple(40_500, 41_000, "Three.")))
        assertTrue(words.done)
        assertFalse(words.coming)
        assertEquals("Three.", words.said(40_600))
        assertEquals("One.", words.said(2_000))
        words.at(3_600_000)
        assertTrue(words.showing)
    }

    /** Nothing is made here, and nothing said about it, while words that are here only wait for their moment. */
    @Test
    fun itIsKnownWithTheAnswerWhetherThisPlaceHasWords() {
        val first = RecorderWords()
        first.add(part(60_000, true, Triple(4_000, 6_000, "Good evening.")))
        assertTrue("before anything is said", first.showing)
        assertFalse(first.coming)
        val later = RecorderWords()
        later.at(30_000)
        later.add(part(20_000, false, Triple(4_000, 6_000, "Good evening.")))
        assertFalse(later.showing)
        later.add(part(40_000, false, Triple(29_000, 31_000, "And welcome.")))
        assertTrue(later.showing)
        assertEquals("And welcome.", later.now)
    }

    @Test
    fun noneToCome() {
        val another = RecorderWords()
        another.add(RecorderWords.read("""{"to": 60000, "whole": true, "never": true, "lines": []}"""))
        assertTrue(another.never)
        another.at(0)
        assertFalse(another.showing)
        // Not answering: asked again a few times, and what is here is kept.
        val silent = RecorderWords()
        silent.missed(again = true)
        assertTrue(silent.answered)
        assertFalse(silent.done)
        assertFalse("not known to be at it", silent.coming)
        silent.missed(again = false)
        assertTrue(silent.done)
        val part = RecorderWords()
        part.add(part(20_000, false, Triple(1_000, 3_000, "One.")))
        part.missed(again = false)
        assertFalse(part.never)
        assertEquals("One.", part.said(1_000))
    }

    @Test
    fun onlyTheRecordersOwnRecordingsAreAskedAbout() {
        val key = "k".repeat(24)
        assertNull(CloudRecorder.idOf(context, "http://192.0.2.1:8090/v/12-1700000000.ts?key=$key"))
        CloudRecorder.set(context, "http://192.0.2.1:8090", key)
        assertEquals("12-1700000000", CloudRecorder.idOf(context, CloudRecorder.videoUrl(context, "12-1700000000")))
        assertNull(CloudRecorder.idOf(context, "http://example.com/v/12.ts"))
        assertNull(CloudRecorder.idOf(context, "file:///recordings/a.ts"))
        assertNull(CloudRecorder.idOf(context, ""))
    }

    @Test
    fun whatTheRecorderSaysOfItself() {
        val status =
            CloudRecorder.readStatus(
                """{"version": 7, "free_gb": 40.5, "plans": 2, "recording": [], "failed": [], "words": {"on": true,
                "now": "A Quiz", "now_to": 61, "left": 3, "why": "", "large": true, "memory": 11900, "free": 9000,
                "swap": 0, "cores": 2, "kind": "x86_64"}}"""
            )
        assertEquals("A Quiz", status.words?.now)
        assertEquals("11900 MB, 9000 free, 2 × x86_64, large model", status.words?.server)
        assertNull("from one before", CloudRecorder.readStatus("""{"free_gb": 1, "plans": 0}""").words)
        val recordings =
            CloudRecorder.readRecordings(
                """[{"id": "1", "title": "A", "start": 0, "stop": 1, "words": "made"},
                {"id": "2", "title": "B", "start": 0, "stop": 1, "words": "none"},
                {"id": "3", "title": "C", "start": 0, "stop": 1}]"""
            )
        assertEquals(listOf(true, false, false), recordings.map { it.subtitles })
    }
}
