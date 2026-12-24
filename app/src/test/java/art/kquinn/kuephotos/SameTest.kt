// v2026.12.24
package art.kquinn.kuephotos

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SameTest {
    private val london = ZoneId.of("Europe/London")

    @Test
    fun aPhotosOwnDateIsRead() {
        assertEquals(
            ZonedDateTime.of(2014, 7, 19, 15, 2, 11, 0, london).toInstant().toEpochMilli(),
            Same.exifTime("2014:07:19 15:02:11", london),
        )
        assertNull(Same.exifTime("0000:00:00 00:00:00", london))
        assertNull(Same.exifTime("", london))
        assertNull(Same.exifTime(null, london))
        assertEquals(
            ZonedDateTime.of(2014, 7, 19, 14, 2, 11, 0, ZoneId.of("UTC")).toInstant().toEpochMilli(),
            Same.videoTime("20140719T140211.000Z"),
        )
        assertNull(Same.videoTime("19040101T000000.000Z"))
    }

    @Test
    fun theSamePictureGivesTheSameFingerprint() {
        val shades = IntArray(72) { (it * 37) % 255 }
        val brighter = IntArray(72) { shades[it] + 10 }
        assertEquals(Same.fingerprint(shades), Same.fingerprint(brighter))
        val other = IntArray(72) { 255 - shades[it] }
        assertEquals(true, Same.distance(Same.fingerprint(shades), Same.fingerprint(other)) > 20)
    }

    @Test
    fun copiesAreGroupedAndOthersLeftOut() {
        val a = 0x0F0F0F0F0F0F0F0FL
        val nearA = a xor 0b101L
        val b = 0x7123456789ABCDEFL
        val farFromAll = -0x1L
        assertEquals(listOf(listOf(0, 2)), Same.groups(listOf(a, b, nearA, farFromAll)))
        assertEquals(listOf(listOf(0, 1, 2)), Same.groups(listOf(a, a, nearA)))
        assertEquals(emptyList<List<Int>>(), Same.groups(listOf(a, b)))
    }
}
