// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The report: newest actions first, and never longer than a paste keeps. */
class ReportTextTest {
    private val head = listOf("KueSounds 0.1.999", "Songs: 2860", "")

    @Test
    fun newestComesFirst() {
        val got =
            ReportText.build(head, listOf("04 Dec 20:52:32 old", "04 Dec 22:47:00 middle", "04 Dec 23:10:00 newest"))
        assertTrue(
            got,
            got.startsWith(
                "KueSounds 0.1.999\nSongs: 2860\n\nNewest first:\n04 Dec 23:10:00 newest\n04 Dec 22:47:00 middle\n04 Dec 20:52:32 old"
            ),
        )
        assertTrue(got, !got.contains("left out"))
    }

    @Test
    fun aLongRecordStaysUnderTheLimitAndKeepsTheNewest() {
        // 200 lines like the real report's, about 160 characters each: 32,000 characters in all, as long as the cut
        // one.
        val notes =
            (1..200).map { i -> "04 Dec 21:%02d:%02d no cover: line %03d ".format(i / 60, i % 60, i) + "x".repeat(120) }
        val got = ReportText.build(head, notes)
        assertTrue("length " + got.length, got.length <= ReportText.LIMIT)
        val first = got.lines()[4]
        assertTrue(first, first.contains("line 200"))
        val kept = got.lines().count { it.contains("no cover:") }
        assertTrue(
            got,
            got.trimEnd()
                .endsWith("(" + (200 - kept) + " older lines left out, to keep the report under 19000 characters)"),
        )
        assertTrue(got, !got.contains("line 001 "))
    }

    @Test
    fun emptyRecord() {
        assertEquals("KueSounds 0.1.999\nSongs: 2860\n\nNewest first:", ReportText.build(head, emptyList()))
    }
}
