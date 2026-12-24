// v2026.12.24
package art.kquinn.kuehealth

// Files picked on a stand-in phone, all the way to being kept: Samsung's own kind of zip, a broken one, and one
// called something else.

import android.net.Uri
import android.os.Looper
import java.io.File
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PastTest {
    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!ok()) {
            assertTrue("waited for $what: " + Past.doing + Past.said + Past.left, System.currentTimeMillis() < end)
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun pickedToKept() {
        val app = RuntimeEnvironment.getApplication()
        Past.init(app)
        val dir = File(app.filesDir, "picked").apply { mkdirs() }
        val tree = File(dir, "Weight").apply { mkdirs() }
        File(tree, "Weight.csv").writeText("start_time,weight\n2021-07-02 07:00:00.000,84.2\n")
        val z = File(dir, "samsungcloud_gk000000000000_20210101_access.zip")
        ZipFile(z, "right one".toCharArray())
            .createSplitZipFileFromFolder(
                tree,
                ZipParameters().apply {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                },
                true,
                10_000_000L,
            )
        Past.files(listOf(Uri.fromFile(z)))
        until("its password") { Past.locked != null }
        assertEquals(Past.Lock(z.name, 1, false, false), Past.locked)
        Past.answer("right one")
        until("what was found") { Past.found != null }
        Past.keep()
        until("it kept") { Past.all.isNotEmpty() }
        assertEquals(84.2, Past.whole.spots.getValue("WEIGHT").single().a, 0.0)

        // Cut short: said plainly, with nothing lost.
        val half = File(dir, "half.zip").apply { writeBytes(z.readBytes().let { it.copyOf(it.size / 2) }) }
        Past.files(listOf(Uri.fromFile(half)))
        until("the end") { Past.doing.isEmpty() && Past.left.isNotEmpty() }
        assertEquals("Damaged, or not a zip. Try downloading it again", Past.left.single().why)
        assertEquals(1, Past.all.size)
    }
}
