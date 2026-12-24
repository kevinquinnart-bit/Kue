// v2026.12.24
package art.kquinn.kuephotos

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The archive's shared helpers, after the tidy-up merged three copies of each into one. */
class ArchiveTest {
    @Test
    fun namesWindowsWontTakeAreMadeSafe() {
        assertEquals("a_b_c_.jpg", safeName("a/b:c?.jpg", "photo"))
        assertEquals("photo", safeName("", "photo"))
        assertEquals("Brought in", safeName("", "Brought in"))
        assertEquals("Holiday 2019", safeName("Holiday 2019", "Brought in"))
    }

    @Test
    fun aNameAlreadyThereGetsANumber() {
        val there = setOf("KuePhotos/2019/beach.jpg", "KuePhotos/2019/beach (2).jpg")
        assertEquals("KuePhotos/2019/beach (3).jpg", freePath("KuePhotos/2019", "/", "beach.jpg") { it in there })
        assertEquals("KuePhotos/2019/sea.jpg", freePath("KuePhotos/2019", "/", "sea.jpg") { it in there })
        assertEquals("KuePhotos\\2019\\photo", freePath("KuePhotos\\2019", "\\", "") { false })
        assertEquals("d/notes (2)", freePath("d", "/", "notes") { it == "d/notes" })
    }

    @Test
    fun aDownloadLandsWholeWithProgress() {
        val dir = Files.createTempDirectory("kp").toFile()
        val target = File(dir, "photo.jpg")
        val bytes = ByteArray(600_000) { (it % 251).toByte() }
        val seen = ArrayList<Int>()
        download(target, bytes.size.toLong(), { seen += it }) { write -> write(bytes.inputStream()) }
        assertTrue(target.readBytes().contentEquals(bytes))
        assertFalse(File(dir, "photo.jpg.part").exists())
        assertEquals(100, seen.last())
        dir.deleteRecursively()
    }

    @Test
    fun aDownloadCutShortLeavesNothingBehind() {
        val dir = Files.createTempDirectory("kp").toFile()
        val target = File(dir, "photo.jpg")
        try {
            download(target, 100, {}) { _ -> throw IOException("cut off") }
            fail("should have stopped")
        } catch (e: IOException) {
            assertEquals("cut off", e.message)
        }
        assertFalse(target.exists())
        assertFalse(File(dir, "photo.jpg.part").exists())
        dir.deleteRecursively()
    }
}
