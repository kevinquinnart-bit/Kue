// v2026.12.24
package art.kquinn.kuetv

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sound to suit what's on: what is picked for each kind of channel, and what the sound does. */
class SoundStyleTest {
    private fun pick(name: String, group: String = "", title: String = "", about: String = "", film: Boolean = false) =
        SoundProfile.pick(name, group, title, about, film)

    @Test
    fun theChannelsListDecides() {
        assertEquals(SoundStyle.SPORT, pick("Sky Sports Main Event", "UK | Sports"))
        assertEquals(SoundStyle.SPORT, pick("TNT Sports 1", "UK | Entertainment"))
        assertEquals(SoundStyle.SPORT, pick("RTÉ 2", "IE | DEPORTES"))
        assertEquals(SoundStyle.FILM, pick("Sky Cinema Premiere", "UK | Movies"))
        assertEquals(SoundStyle.FILM, pick("Film4", "UK | Entertainment"))
        assertEquals(SoundStyle.DOCUMENTARY, pick("Discovery", "UK | Documentaries"))
        assertEquals(SoundStyle.DOCUMENTARY, pick("Nat Geo Wild", ""))
        assertEquals(SoundStyle.MUSIC, pick("MTV Hits", "UK | Music"))
        assertEquals(SoundStyle.MUSIC, pick("The Box", ""))
        assertEquals(SoundStyle.NORMAL, pick("BBC One", "UK | Entertainment"))
        assertEquals(SoundStyle.NORMAL, pick("Sky News", "UK | News"))
    }

    @Test
    fun onAGeneralChannelTheProgrammeDecides() {
        assertEquals(SoundStyle.SPORT, pick("BBC One", "UK | Entertainment", "Match of the Day"))
        assertEquals(SoundStyle.SPORT, pick("RTÉ One", "IE", "Leinster v Munster"))
        assertEquals(SoundStyle.SPORT, pick("ITV1", "UK", "Live: England vs. France"))
        assertEquals(
            SoundStyle.DOCUMENTARY,
            pick("BBC Two", "UK", "Planet Earth", "Documentary series about wildlife."),
        )
        assertEquals(SoundStyle.MUSIC, pick("BBC Two", "UK", "Glastonbury 2026"))
        assertEquals(
            SoundStyle.NORMAL,
            pick("BBC One", "UK", "EastEnders", "On Boxing Day, a song from the past brings back memories."),
        )
    }

    @Test
    fun aChannelsOwnKindIsNotUndoneByAProgrammeTitle() {
        assertEquals(SoundStyle.FILM, pick("Sky Cinema Action", "UK | Movies", "Batman v Superman"))
    }

    @Test
    fun filmsAreFilm() {
        assertEquals(SoundStyle.FILM, pick("Music and Lyrics", film = true))
        assertEquals(SoundStyle.NORMAL, pick("Some Show · S1 E2"))
    }

    private fun pcm(v: ShortArray): ByteBuffer {
        val b = ByteBuffer.allocateDirect(v.size * 2).order(ByteOrder.nativeOrder())
        v.forEach { b.putShort(it) }
        b.flip()
        return b
    }

    private fun run(style: SoundStyle, input: ShortArray): ShortArray {
        SoundProfile.current = style
        val p = StyleProcessor()
        p.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        p.flush()
        p.queueInput(pcm(input))
        val out = p.getOutput()
        SoundProfile.current = SoundStyle.NORMAL
        return ShortArray(input.size).also { a -> for (i in a.indices) a[i] = out.short }
    }

    private fun tone(hz: Double, level: Double, n: Int = 48_000) =
        ShortArray(n) { (sin(2 * PI * hz * it / 48_000.0) * level * 32767).toInt().toShort() }

    private fun peakOfEnd(s: ShortArray) = s.drop(s.size / 2).maxOf { abs(it.toInt()) }

    @Test
    fun normalLeavesTheSoundExactlyAsItCame() {
        val sound = tone(440.0, 0.5)
        assertArrayEquals(sound, run(SoundStyle.NORMAL, sound))
    }

    @Test
    fun sportBringsTheCommentaryForward() {
        val speech = tone(2500.0, 0.2)
        val rumble = tone(60.0, 0.2)
        assertTrue(peakOfEnd(run(SoundStyle.SPORT, speech)) > peakOfEnd(speech))
        assertTrue(peakOfEnd(run(SoundStyle.SPORT, rumble)) < peakOfEnd(rumble))
    }

    @Test
    fun filmAndMusicHaveMoreBass() {
        val bass = tone(60.0, 0.2)
        assertTrue(peakOfEnd(run(SoundStyle.FILM, bass)) > peakOfEnd(bass))
        assertTrue(peakOfEnd(run(SoundStyle.MUSIC, bass)) > peakOfEnd(bass))
    }

    @Test
    fun loudSoundIsNeverPushedPastFull() {
        val loud = tone(80.0, 0.99)
        val out = run(SoundStyle.FILM, loud)
        assertTrue(out.all { it > Short.MIN_VALUE && it < Short.MAX_VALUE })
    }

    @Test
    fun dolbyPassedOnIsLeftAlone() {
        val p = StyleProcessor()
        p.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_AC3))
        assertEquals(false, p.isActive)
    }
}
