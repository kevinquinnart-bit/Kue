// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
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
}
