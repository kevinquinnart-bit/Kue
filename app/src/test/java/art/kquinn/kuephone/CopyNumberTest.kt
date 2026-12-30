// v2026.12.30
package art.kquinn.kuephone

import android.content.ClipboardManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Copy, under a call in Recents: the number goes on the clipboard as the phone has it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CopyNumberTest {
    @Test
    fun theNumberIsReadyToPaste() {
        val context = RuntimeEnvironment.getApplication()
        Dialler.copy(context, "+447700900123")
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("+447700900123", clip.getItemAt(0).text.toString())
    }
}
