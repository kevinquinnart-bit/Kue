// v2026.12.24
package art.kquinn.kuesounds

import java.io.File
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks on writing the right cover and details into real music files: short tone files made for the test (MP3, M4A,
 * FLAC with a wrong red cover inside; Ogg with none). No real song is used. The fixed copies are left in
 * build/tagger-out so they can be played back to check the sound.
 */
class TaggerTest {
    private fun copyOf(name: String): File {
        val out = File("build/tagger-out").apply { mkdirs() }
        val f = File(out, name)
        javaClass.getResourceAsStream("/tagger/$name")!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return f
    }

    private val right: File by lazy { copyOf("right.jpg") }

    private fun fixes(name: String, hadPicture: Boolean) {
        val f = copyOf(name)
        val before = Tagger.read(f)
        assertEquals("Wrong Album", before.album)
        assertEquals(hadPicture, before.pictures > 0)
        val length = before.lengthSeconds
        // An old comment inside the file: fixing must take it out with everything else.
        AudioFileIO.read(f).let { a ->
            a.tagOrCreateAndSetDefault.setField(FieldKey.COMMENT, "Ripped by somebody")
            AudioFileIO.write(a)
        }

        Tagger.fix(f, Tagger.Details("Right Song", "Right Singer", "Right Album", "Right Artist", 1995, 3, 1, right))

        val after = Tagger.read(f)
        val tag = AudioFileIO.read(f).tag
        assertEquals("Right Song", after.title)
        assertEquals("Right Singer", tag.getFirst(FieldKey.ARTIST))
        assertEquals("", tag.getFirst(FieldKey.COMMENT))
        assertTrue(tag.getFirst(FieldKey.TRACK).startsWith("3"))
        assertEquals("Right Album", after.album)
        assertEquals("Right Artist", after.albumArtist)
        assertTrue(after.year.startsWith("1995"))
        assertEquals(1, after.pictures)
        assertArrayEquals(right.readBytes(), after.firstPicture)
        assertEquals(length, after.lengthSeconds)
    }

    @Test fun mp3() = fixes("song.mp3", hadPicture = true)

    @Test fun m4a() = fixes("song.m4a", hadPicture = true)

    @Test fun flac() = fixes("song.flac", hadPicture = true)

    @Test fun ogg() = fixes("song.ogg", hadPicture = false)

    @Test
    fun onlyKnownKindsAreTouched() {
        assertTrue(Tagger.canFix("a.MP3"))
        assertTrue(!Tagger.canFix("a.3ga"))
        assertTrue(!Tagger.canFix("a.aac"))
    }

    // An M4A whose insides are out of order can't be written ("incorrect offsets", "identifier is invalid"). It is
    // rebuilt from an untouched copy and written again; here the rebuild is a plain good M4A.
    @Test
    fun anM4aThatCantBeWrittenIsRebuiltFromAnUntouchedCopyAndWritten() {
        val broken =
            File("build/tagger-out", "broken.m4a").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4096) { 7 })
            }
        var askedWith: ByteArray? = null
        Tagger.fix(
            broken,
            Tagger.Details("Right Song", "Right Singer", "Right Album", "Right Artist", 1995, 3, 1, right),
        ) { from, to ->
            askedWith = from.readBytes()
            copyOf("song.m4a").copyTo(to, overwrite = true)
            true
        }
        assertTrue("the rebuild was given the file as it came, untouched", askedWith?.all { it == 7.toByte() } == true)
        assertEquals("Right Album", Tagger.read(broken).album)
        assertEquals(1, Tagger.read(broken).pictures)
    }

    @Test
    fun aLengthMisreadBeforeIsCheckedAgainstThePhonesOwnMeasure() {
        // The file's length as the phone measured it when the music was read stands in when the tag library's own
        // first reading was thrown off: a right length after fixing then passes.
        val f = copyOf("song.mp3")
        val real = Tagger.read(f).lengthSeconds
        Tagger.fix(
            f,
            Tagger.Details("Right Song", "Right Singer", "Right Album", "Right Artist", 1995, 3, 1, right),
            knownSeconds = real,
        )
        assertEquals("Right Album", Tagger.read(f).album)
    }

    // Fix it by hand: only what is changed changes; everything else in the file stays.
    private fun editsByHand(name: String) {
        val f = File("build/tagger-out", "hand-" + name).also { copyOf(name).copyTo(it, overwrite = true) }
        AudioFileIO.read(f).let { a ->
            a.tagOrCreateAndSetDefault.setField(FieldKey.COMMENT, "Keep this")
            AudioFileIO.write(a)
        }
        val before = Tagger.readAll(f)
        assertEquals("Keep this", before.known[FieldKey.COMMENT])
        val cannot =
            Tagger.edit(
                f,
                mapOf(
                    FieldKey.TITLE to "By Hand",
                    FieldKey.GENRE to "Folk",
                    FieldKey.ALBUM to "Hand Album",
                ),
                emptySet(),
                right,
            )
        assertTrue(cannot.isEmpty())
        val after = Tagger.readAll(f)
        assertEquals("By Hand", after.known[FieldKey.TITLE])
        assertEquals("Folk", after.known[FieldKey.GENRE])
        assertEquals("Hand Album", after.known[FieldKey.ALBUM])
        assertEquals("Keep this", after.known[FieldKey.COMMENT])
        assertArrayEquals(right.readBytes(), after.picture)
        assertEquals(before.lengthSeconds, after.lengthSeconds)
    }

    @Test fun mp3ByHand() = editsByHand("song.mp3")

    @Test fun m4aByHand() = editsByHand("song.m4a")

    @Test fun flacByHand() = editsByHand("song.flac")

    @Test
    fun theFilesOwnQualityIsRead() {
        // A 128 kbps fixed-rate MP3 with a 500 by 500 cover inside: its header says 128, while its size, cover and all,
        // works out higher, which is the gap the list's note speaks of.
        val cbr = copyOf("quality_cbr128.mp3")
        val a = Tagger.readAll(cbr)
        assertEquals(128, a.kbps)
        assertFalse(a.variable)
        assertFalse(a.lossless)
        assertEquals("128 kbps, fixed rate · MP3", Tagger.qualitySaid(a))
        assertTrue((cbr.length() * 8 / (a.lengthSeconds.coerceAtLeast(1).toDouble()) / 1000) > 128)
        // A variable-rate MP3.
        val vbr = Tagger.readAll(copyOf("quality_vbr.mp3"))
        assertTrue(vbr.variable)
        assertTrue(vbr.kbps > 0)
        assertTrue(Tagger.qualitySaid(vbr).startsWith("About "))
        // A FLAC: lossless.
        val flac = Tagger.readAll(copyOf("song.flac"))
        assertTrue(flac.lossless)
        assertTrue(Tagger.qualitySaid(flac).startsWith("Lossless"))
    }
}
