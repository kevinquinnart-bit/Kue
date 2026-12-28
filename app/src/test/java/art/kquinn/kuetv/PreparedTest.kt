// v2026.12.28
package art.kquinn.kuetv

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Putting KueTV on with its code made ready, while the TV is off: what is read first, and when it is left alone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreparedTest {
    private fun code(vararg words: String) =
        ByteArray(5_000) { (it * 7).toByte() } +
            words.joinToString("\u0000", postfix = "\u0000").toByteArray() +
            ByteArray(300)

    @Test
    fun howAndroidHoldsTheCodeIsReadFromIt() {
        val made = code("bootclasspath", "/a/b.jar", "compiler-filter", "speed-profile", "concurrent-copying", "true")
        assertEquals("speed-profile", Prepared.stateIn(made))
        assertEquals("verify", Prepared.stateIn(code("compiler-filter", "verify", "debuggable", "false")))
        assertNull(Prepared.stateIn(ByteArray(0)))
        assertNull(Prepared.stateIn(code("compilation-reason", "install")))
    }

    @Test
    fun onlyCodeMadeBeforehandIsReady() {
        assertTrue(Prepared.isReady("speed-profile"))
        assertTrue(Prepared.isReady("speed"))
        assertFalse(Prepared.isReady("verify"))
        assertFalse(Prepared.isReady("extract"))
        assertFalse(Prepared.isReady(null))
    }

    @Test
    fun aListSaysWhichBuildItIsFor() {
        fun list(vararg files: Pair<String, String>) =
            ByteArrayOutputStream()
                .also { out ->
                    ZipOutputStream(out).use { zip ->
                        for ((name, text) in files) {
                            zip.putNextEntry(ZipEntry(name))
                            zip.write(text.toByteArray())
                        }
                    }
                }
                .toByteArray()
        val about = "manifest.json" to """{"packageName":"art.kquinn.kuetv","versionCode":431}"""
        assertEquals(431, Prepared.buildInside(list("primary.prof" to "x", about)))
        assertNull(Prepared.buildInside(list("primary.prof" to "x")))
        assertNull(Prepared.buildInside("Not Found".toByteArray()))
    }

    @Test
    fun leftAloneWithARecordingOnOrAboutToStart() {
        val app = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        val minute = 60_000L
        fun set(from: Long, to: Long) =
            Timed.make("BBC One", "News", "http://example.com/1.ts", now + from * minute, now + to * minute)
                .copy(where = RecordOn.BOTH)
        assertNull(Prepared.busy(app))
        TimedStore.add(app, set(120, 150))
        assertNull("one two hours off is no reason to wait", Prepared.busy(app))
        TimedStore.add(app, set(5, 35))
        assertNotNull("one in five minutes", Prepared.busy(app))
    }
}
