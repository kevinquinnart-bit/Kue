package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** Voice search's words and the subtitle sync's steps (Kevin, 16 December 2026). */
class VoiceAndSubtitlesTest {
    @Test fun saidWordsBecomeASearch() {
        assertEquals("Match of the Day", VoiceSearch.cleaned("search for Match of the Day"))
        assertEquals("Gladiator", VoiceSearch.cleaned("find Gladiator please"))
        assertEquals("BBC One", VoiceSearch.cleaned("play BBC One"))
        assertEquals("a place in the sun", VoiceSearch.cleaned("a program called a place in the sun"))
        assertEquals("Gladiator", VoiceSearch.cleaned("find a film called Gladiator"))
        assertEquals("The Traitors", VoiceSearch.cleaned("The Traitors"))
    }

    @Test fun subtitleStepsGrowAwayFromOnTime() {
        assertEquals(500, SubtitleSync.step(0))
        assertEquals(1_000, SubtitleSync.step(5_000))
        assertEquals(5_000, SubtitleSync.step(-30_000))
        assertEquals("On time", SubtitleSync.words(0))
        assertEquals("Subtitles 1.5 s sooner", SubtitleSync.words(1_500))
        assertEquals("Subtitles 60 s later", SubtitleSync.words(-60_000))
    }
}
