// v2026.12.24
package art.kquinn.kuetv

import android.net.Uri
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A channel that goes quiet and comes back carries on where it was, not from where it was opened. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShiftSourceTest {
    private fun bytes(from: Int, count: Int) = ByteArray(count) { ((from + it) % 251).toByte() }

    @Test
    fun openedAgainItCarriesOn() {
        val folder = Files.createTempDirectory("shift").toFile()
        val copy =
            ShiftBuffer(
                open = { throw IOException("not used") },
                folder = folder,
                capBytes = 100_000,
                pieceBytes = 10_000,
            )
        ShiftBuffer.sessions[copy.id] = copy
        try {
            var resumedAt = 0L
            copy.onResumed = { resumedAt = it }
            copy.take(bytes(0, 1_000), 1_000)
            val source = ShiftSource()
            val address = Uri.parse(ShiftBuffer.address(copy, 200))
            val got = ByteArray(500)
            source.open(DataSpec(address))
            assertEquals(500, source.read(got, 0, 500))
            assertEquals(bytes(200, 500).toList(), got.toList())
            assertEquals(0L, resumedAt)
            source.close()
            // The player opens the same address "from the start" after a quiet spell.
            source.open(DataSpec(address))
            val more = ByteArray(300)
            assertEquals(300, source.read(more, 0, 300))
            assertEquals(bytes(700, 300).toList(), more.toList())
            assertTrue(resumedAt > 0)
            source.close()
            // Wound back by hand: another address, and that place is where it plays from.
            source.open(DataSpec(Uri.parse(ShiftBuffer.address(copy, 100))))
            assertEquals(300, source.read(more, 0, 300))
            assertEquals(bytes(100, 300).toList(), more.toList())
        } finally {
            ShiftBuffer.sessions.remove(copy.id)
            folder.deleteRecursively()
        }
    }
}
