// v2026.12.24.2
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Why Android last closed KueTV: every reason has words or a number, and a crash record's part names are read out. */
class LastExitTest {
    @Test
    fun everyReasonIsSaid() {
        assertEquals("a crash in the device's own parts (native)", LastExit.why(5))
        assertEquals("another reason Android didn't name", LastExit.why(13))
        assertEquals("reason number 99", LastExit.why(99))
    }

    @Test
    fun partNamesComeOutOfTheRecord() {
        val record =
            byteArrayOf(8, 1) +
                "/data/app/x/lib/arm64/libtorrent4j.so".toByteArray() +
                byteArrayOf(0, 18) +
                "libtorrent::mmap_storage::read".toByteArray() +
                byteArrayOf(2) +
                "ab".toByteArray() +
                byteArrayOf(0) +
                "/apex/com.android.runtime/lib64/bionic/libc.so".toByteArray()
        assertEquals(listOf("libtorrent4j.so", "libtorrent::mmap_storage::read", "libc.so"), LastExit.names(record))
    }

    @Test
    fun runningOutOfMemoryIsToldApart() {
        val full = "JNI called with pending exception java.lang.OutOfMemoryError: Failed to allocate".toByteArray()
        assertTrue("named in Android's record", LastExit.outOfMemory(byteArrayOf(8, 1) + full + 0, emptyList()))
        val player = "24 Dec 16:22:38  Player: the cause: java.lang.OutOfMemoryError \"Failed to allocate\""
        assertTrue("named by the player just before", LastExit.outOfMemory(null, listOf(player)))
        assertFalse(LastExit.outOfMemory("libGLESv2.so".toByteArray(), listOf("24 Dec 16:22:38  Picture: Normal")))
    }
}
