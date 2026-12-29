// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.ui.R as PlayerR
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which subtitles are shown: the stream's own when they come, and words made from the sound when they don't. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitlesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    @After
    fun plainSound() {
        prefs().edit().clear().commit()
        SoundPath.asItCame = false
    }

    private fun prefs() = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    /**
     * Plays a stream with words of its own at [at] (seconds; each up for three), half a second at a time, and gives the
     * seconds at which it was found to have none coming. [inHand]: how far ahead it is read, in bursts, ten seconds of
     * it at a time.
     */
    private fun silences(at: List<Int>, length: Int, inHand: Int): Set<Int> {
        val own = OwnWords()
        val silent = sortedSetOf<Int>()
        var readTo = 0.0
        var reading = true
        for (half in 1..length * 2) {
            val now = half / 2.0
            for (s in at) if (now == s.toDouble()) own.screen(true) else if (now == s + 3.0) own.screen(false)
            // With less than a third left it is read again, up to the most.
            if (readTo - now < inHand / 3.0) reading = true
            val most = minOf(now + inHand, length.toDouble())
            val end = if (reading) minOf(readTo + 10, most) else readTo
            if (end >= most) reading = false
            own.tick(500, ((end - now) * 1000).toLong().coerceAtLeast(0), at.any { it > readTo && it <= end })
            readTo = maxOf(readTo, end)
            if (own.silent) silent += now.toInt()
        }
        return silent
    }

    @Test
    fun listedAndNeverSentIsFoundOutAtOnceInARecording() {
        assertTrue(silences(emptyList(), 120, 60).first() <= 2)
        // A channel is only a few seconds ahead of what is on the screen.
        assertTrue(silences(emptyList(), 120, 5).first() in 20..25)
    }

    @Test
    fun wordsThatKeepComingAreLeftAlone() {
        val steady = (2..600 step 7).toList()
        assertEquals(emptySet<Int>(), silences(steady, 610, 60))
        assertEquals(emptySet<Int>(), silences(steady, 610, 5))
        // A minute and a half with nothing said is part of the film.
        val quiet = (2..100 step 7) + (190..300 step 7)
        assertEquals(emptySet<Int>(), silences(quiet, 300, 60))
        assertEquals(emptySet<Int>(), silences(quiet, 300, 5))
    }

    @Test
    fun advertsFirstAndTheProgrammeAfter() {
        val late = (52..200 step 7).toList()
        val recording = silences(late, 200, 60)
        assertTrue("nearly from the start: $recording", recording.first() <= 2)
        assertEquals("until its own words are on the screen", 51, recording.last())
        val channel = silences(late, 200, 5)
        assertTrue("$channel", channel.first() in 20..25)
        assertEquals(51, channel.last())
    }

    @Test
    fun itsOwnStopPartWayThrough() {
        for (inHand in listOf(5, 60)) {
            val found = silences((2..100 step 7) + (400..500 step 7), 500, inHand)
            assertTrue("not over its own words: $found", found.first() >= 103)
            assertTrue("within two minutes: $found", found.first() <= 103 + 120)
            assertEquals("until they come again", 399, found.last())
        }
    }

    @Test
    fun aScreenClearedAgainAndAgainIsStillEmpty() {
        val own = OwnWords()
        repeat(60) {
            own.screen(false)
            own.tick(500, 0, false)
        }
        assertTrue(own.silent)
    }

    /** Winding back a little finds words that were read before, which aren't told of again. */
    @Test
    fun windingDoesNotLoseWhatWasFoundOut() {
        val speaks = OwnWords()
        speaks.tick(500, 60_000, true)
        speaks.screen(true)
        speaks.screen(false)
        speaks.moved()
        repeat(40) { speaks.tick(500, 60_000, false) }
        assertFalse("may have some in hand", speaks.silent)
        val none = OwnWords()
        none.tick(500, 60_000, false)
        assertTrue(none.silent)
        none.moved()
        none.tick(500, 0, false)
        assertTrue("none a moment ago, none now", none.silent)
    }

    private fun lists(kind: String): Tracks {
        val track = Format.Builder().setSampleMimeType(kind).setLanguage("en").build()
        return Tracks(
            listOf(Tracks.Group(TrackGroup(track), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)))
        )
    }

    /** The next time, a channel that sent none has them made from the start, until it sends its own again. */
    @Test
    fun aChannelThatSendsNoneIsKnownTheNextTime() {
        fun opened(name: String, address: String) =
            PlayerSubtitles(context, true).apply {
                opening("0:$address", name, address)
                list(lists(MimeTypes.APPLICATION_DVBSUBS))
            }
        val first = opened("Town TV", "http://example.com/live/a/b/17.ts")
        assertFalse(first.none)
        repeat(60) { first.played(500, 5_000) }
        assertTrue("half a minute with none", first.none)
        val again = opened("Town TV", "http://two.example.com/live/a/b/17.ts?token=2")
        assertTrue("known, whatever the server", again.none)
        assertFalse("another version of it", opened("Town TV", "http://example.com/live/a/b/18.ts").none)
        again.listener.onCues(CueGroup(listOf(Cue.Builder().setText("Mind the step.").build()), 0))
        assertFalse("sending its own", again.none)
        assertFalse(opened("Town TV", "http://example.com/live/a/b/17.ts").none)
    }

    @Test
    fun onlyTheLatestSilentChannelsAreKept() {
        repeat(320) {
            SilentChannels.set(context, SilentChannels.nameOf("Channel $it", "http://example.com/$it"), true)
        }
        assertFalse(SilentChannels.has(context, SilentChannels.nameOf("Channel 19", "http://example.com/19")))
        assertTrue(SilentChannels.has(context, SilentChannels.nameOf("Channel 20", "http://example.com/20")))
        assertTrue(SilentChannels.has(context, SilentChannels.nameOf("Channel 319", "http://example.com/319")))
    }

    /** The one there was until the quicker one is here, and never one that KueTV closed on twice. */
    @Test
    fun whichWordsModelIsUsed() {
        fun put(folder: String, encoder: String) =
            listOf(encoder, "decoder.onnx", "joiner.onnx", "tokens.txt").forEach {
                File(context.filesDir, folder).apply { mkdirs() }.resolve(it).writeText("x")
            }
        assertFalse(AutoSubs.ready(context))
        put("subtitle-model", "encoder.onnx")
        assertTrue(AutoSubs.ready(context))
        File(context.filesDir, "subtitle-model").deleteRecursively()
        put("subtitle-model-en-quick", "encoder.ort")
        assertTrue(AutoSubs.ready(context))
        File(context.filesDir, "subtitle-model.begun").writeText("1")
        assertTrue(AutoSubs.ready(context))
        File(context.filesDir, "subtitle-model.begun").writeText("11")
        assertFalse(AutoSubs.ready(context))
    }

    /** What plays has its picture and its subtitles, and none of the player library's buttons. */
    @Test
    fun thePictureHasNoButtonsOfItsOwn() {
        val view = pictureView(context)
        assertNotNull(view.videoSurfaceView)
        assertNotNull(view.subtitleView)
        assertFalse(view.useController)
        assertNull(view.findViewById(PlayerR.id.exo_controller))
        PlayerSubtitles(context, true).put(view)
        val frame = view.subtitleView!!.parent as ViewGroup
        val shown = (0 until frame.childCount).map(frame::getChildAt)
        assertEquals("its own, and those made here over them", 2, shown.count { it is SubtitleView })
    }

    /** The player lists captions for every .m3u8, whether there are any or not. */
    @Test
    fun listedWithoutKnowingIsNotWaitedFor() {
        val own = OwnWords(silent = true)
        own.tick(500, 0, false)
        assertTrue(own.silent)
        own.screen(true)
        assertFalse(own.silent)
    }

    @Test
    fun aPictureWithNothingOnItSaysNothing() {
        val blank = Bitmap.createBitmap(IntArray(64 * 8), 64, 8, Bitmap.Config.ARGB_8888)
        assertFalse(Cue.Builder().setBitmap(blank).build().says())
        val letters = IntArray(64 * 8).also { it[300] = Color.WHITE }
        val drawn = Bitmap.createBitmap(letters, 64, 8, Bitmap.Config.ARGB_8888)
        assertTrue(Cue.Builder().setBitmap(drawn).build().says())
        assertTrue(Cue.Builder().setText("Mind the step.").build().says())
        assertFalse(Cue.Builder().setText(" ").build().says())
    }

    @Test
    fun wordsAreToldOfAsTheyAreRead() {
        val told = ArrayList<String>()
        val format = Format.Builder().setId("0:1/258").setSampleMimeType(MimeTypes.APPLICATION_SUBRIP).build()
        val parsers = ToldParsers { told += it }
        assertTrue(parsers.supportsFormat(format))
        val file =
            "1\n00:00:01,000 --> 00:00:02,000\nMind the step.\n\n2\n00:00:03,000 --> 00:00:04,000\n \n".toByteArray()
        var passedOn = 0
        parsers.create(format).parse(file, SubtitleParser.OutputOptions.allCues()) { passedOn++ }
        assertEquals("the one with words, by its track's own name", listOf("1/258"), told)
        assertTrue("both go on to the player", passedOn >= 2)
    }

    /** A stretch ends about every 14 seconds, in the middle of a sentence or a word: what was on the screen goes on. */
    @Test
    fun madeWordsGoOnFromOneStretchToTheNext() {
        val first = " And how much are you hoping to spend all together"
        assertEquals("And how much are you hoping to spend all\ntogether", CaptionLines.last(first))
        val carried = CaptionLines.carried(first)
        assertEquals(
            "And how much are you hoping to spend all\ntogether? We have two hundred",
            CaptionLines.last("$carried? We have two hundred"),
        )
        val cut = CaptionLines.carried(" so the children could walk to sc")
        assertEquals("so the children could walk to school.", CaptionLines.last(cut + "hool."))
        assertEquals("so the children could walk to sc and", CaptionLines.last("$cut and"))
        assertEquals("", CaptionLines.carried(""))
    }

    /** Dolby goes on to an amplifier until something here needs to hear it, also when that is switched on meanwhile. */
    @Test
    fun dolbyIsKeptHereOnceItIsToBeHeard() {
        // An amplifier that takes it.
        for (key in listOf("use_external_surround_sound_flag", "external_surround_sound_enabled")) {
            Settings.Global.putInt(context.contentResolver, key, 1)
        }
        val renderers =
            SyncedRenderers(context)
                .createRenderers(
                    Handler(Looper.getMainLooper()),
                    object : VideoRendererEventListener {},
                    object : AudioRendererEventListener {},
                    {},
                    {},
                )
        val sound = renderers.first { it.trackType == C.TRACK_TYPE_AUDIO }
        fun plays(kind: String, encoding: Int = Format.NO_VALUE): Boolean {
            val format =
                Format.Builder()
                    .setSampleMimeType(kind)
                    .setPcmEncoding(encoding)
                    .setChannelCount(2)
                    .setSampleRate(48_000)
                    .build()
            return RendererCapabilities.getFormatSupport(sound.capabilities.supportsFormat(format)) == C.FORMAT_HANDLED
        }
        assertTrue("goes on as it came", plays(MimeTypes.AUDIO_AC3))
        assertTrue(plays(MimeTypes.AUDIO_RAW, C.ENCODING_PCM_16BIT))
        prefs().edit().putBoolean("autoSubs", true).commit()
        assertFalse("kept, and this device can't work it out", plays(MimeTypes.AUDIO_AC3))
        assertTrue("ordinary sound as before", plays(MimeTypes.AUDIO_RAW, C.ENCODING_PCM_16BIT))
        // Rather unheard here than not heard at all.
        SoundPath.asItCame = true
        assertTrue(plays(MimeTypes.AUDIO_AC3))
    }

    /** A recording with nothing but sound this device can't work out: sent on, once. */
    @Test
    fun aRecordingIsNotLeftSilent() {
        fun sound(playing: Boolean) =
            Tracks(
                listOf(
                    Tracks.Group(
                        TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).build()),
                        false,
                        intArrayOf(if (playing) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE),
                        booleanArrayOf(playing),
                    )
                )
            )
        assertFalse("nothing here wants to hear it", SoundPath.silenced(context, sound(false)))
        prefs().edit().putBoolean("autoSubs", true).commit()
        assertFalse(SoundPath.silenced(context, sound(true)))
        assertFalse("nothing opened yet", SoundPath.silenced(context, Tracks.EMPTY))
        assertTrue(SoundPath.silenced(context, sound(false)))
        assertFalse("not again and again", SoundPath.silenced(context, sound(false)))
    }
}
