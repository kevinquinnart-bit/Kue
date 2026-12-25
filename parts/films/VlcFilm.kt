// v2026.12.25
package kue.parts.films

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionParameters
import java.lang.Runnable
import kue.base.Swift
import kue.base.nowMillis
import platform.UIKit.UIView

/** A film or channel played by VLC, which only Swift can speak to: asked four times a second how it is getting on. */
internal class VlcFilm(address: String, options: List<String>, start: List<String>, private val says: Shown.Says) :
    Shown {
    private val name = "film-" + ++count
    private val main = Handler(Looper.getMainLooper())
    private var gone = false
    private var wants = false
    private var ready = false
    private var begun = false
    private var moment = 0L
    private var length = 0L
    private var shown = 0
    private var heard = 0
    private var size = 0 to 0
    private var movedAt = nowMillis()
    private var delays = 0L to 0L
    private var waysWere = ""
    private var known: Set<String> = emptySet()
    private var picked: TrackSelectionParameters? = null

    override val view: UIView? = Swift.ask("film.make", name, start.joinToString("\n")) as? UIView

    init {
        Swift.hear("film.$name") { said ->
            when (said.firstOrNull()) {
                "ended" -> over()
                "error" -> wrong()
            }
        }
        Swift.ask("film.load", name, address, options.joinToString("\n"))
        main.post(look())
    }

    private fun act(what: String, with: Any = "") {
        if (!gone) Swift.ask("film.do", name, what, with.toString())
    }

    override val position: Long
        get() = moment

    override val duration: Long
        get() = length

    override val buffered: Long
        get() = moment

    override val pictures: Int
        get() = shown

    override var volume = 1f
        set(to) {
            field = to
            // VLC's own scale: 100 is full, and it can go to twice that.
            act("volume", (to * 100).toInt().coerceIn(0, 200))
        }

    override var speed = 1f
        set(to) {
            field = to
            act("speed", to)
        }

    override fun play() {
        wants = true
        movedAt = nowMillis()
        act("play")
    }

    override fun pause() {
        wants = false
        act("pause")
    }

    override fun seek(at: Long) {
        ready = false
        moment = at
        movedAt = nowMillis()
        act("seek", at)
    }

    private fun over() {
        if (gone) return
        moment = length
        says.ended()
    }

    private fun wrong() {
        if (gone) return
        says.failed(if (begun) "it stopped coming" else "it can't be opened")
    }

    private fun look(): Runnable =
        object : Runnable {
            override fun run() {
                if (gone) return
                hear((Swift.ask("film.now", name) as? String).orEmpty().split('|'))
                main.postDelayed(this, 250)
            }
        }

    private fun hear(said: List<String>) {
        if (said.size < 7) return
        val state = said[0]
        val time = said[1].toLongOrNull() ?: 0L
        val all = said[2].toLongOrNull() ?: 0L
        val now = nowMillis()
        val pictures = said[5].toIntOrNull() ?: 0
        val sounds = said[6].toIntOrNull() ?: 0
        val on = time != moment || pictures > shown || sounds > heard
        if (time > 0 || begun) moment = time
        if (pictures > 0 && shown == 0) says.firstPicture()
        shown = pictures
        heard = sounds
        if (all > 0 && all != length) {
            length = all
            says.known()
        }
        val wide = (said[3].toIntOrNull() ?: 0) to (said[4].toIntOrNull() ?: 0)
        if (wide != size && wide.first > 0) {
            size = wide
            says.size(wide.first, wide.second)
        }
        if (state == "playing" && on) {
            movedAt = now
            if (!begun) {
                begun = true
                // Set again now there is something for them to be set on.
                volume = volume
                if (speed != 1f) speed = speed
            }
            if (!ready) {
                ready = true
                says.ready()
            }
        } else if (state == "paused" && begun && !ready) {
            ready = true
            says.ready()
        } else if (wants && ready && now - movedAt > STILL_MS) {
            ready = false
            says.waiting()
        }
        if (begun) {
            ways()
            val wanted = FilmLook.later()
            if (wanted != delays) {
                delays = wanted
                later(wanted.first, wanted.second)
            }
        }
    }

    /** What it has by way of pictures, sounds and words, told whenever that changes. */
    private fun ways() {
        val said = (Swift.ask("film.tracks", name) as? String).orEmpty()
        if (said == waysWere) return
        waysWere = said
        val all =
            said
                .lines()
                .map { it.split('\t') }
                .filter { it.size >= 10 }
                .map { w ->
                    Format.Builder()
                        .setId(w[1])
                        .setLabel(w[3].ifBlank { null })
                        .setLanguage(tongue(w[4]) ?: tongue(Regex("\\[(.+)]").find(w[3])?.groupValues?.get(1)))
                        .setSampleMimeType(kind(w[0], w[5].trim()))
                        .setCodecs(w[5].trim().ifEmpty { null })
                        .setWidth(w[6].toIntOrNull() ?: 0)
                        .setHeight(w[7].toIntOrNull() ?: 0)
                        .setFrameRate(w[8].toFloatOrNull() ?: 0f)
                        .setChannelCount(w[9].toIntOrNull() ?: 0)
                        .build() to (w[2] == "1")
                }
        says.ways(all)
        val now = all.map { (f, _) -> f.sampleMimeType.orEmpty().substringBefore('/') + f.id }.toSet()
        val more = now - known
        known = now
        if (more.isNotEmpty()) picked?.let { choose(it) }
    }

    override fun choose(what: TrackSelectionParameters) {
        picked = what
        if (!begun) return
        val all = waysWere.lines().map { it.split('\t') }.filter { it.size >= 10 }
        val sounds = all.filter { it[0] == "sound" }
        val words = all.filter { it[0] == "words" }
        fun over(kind: Int) =
            what.overrides.values
                .firstOrNull { it.type == kind }
                ?.let {
                    it.mediaTrackGroup.getFormat(it.trackIndices.firstOrNull() ?: 0).id
                }
        fun by(list: List<List<String>>, wanted: List<String>) =
            wanted
                .firstNotNullOfOrNull { l ->
                    list.firstOrNull { w ->
                        (tongue(w[4]) ?: tongue(Regex("\\[(.+)]").find(w[3])?.groupValues?.get(1))) == tongue(l)
                    }
                }
                ?.get(1)
        val sound = over(C.TRACK_TYPE_AUDIO) ?: by(sounds, what.preferredAudioLanguages)
        if (sound != null && sounds.none { it[1] == sound && it[2] == "1" }) act("sound", sound)
        val text =
            if (C.TRACK_TYPE_TEXT in what.disabledTrackTypes) null
            else
                over(C.TRACK_TYPE_TEXT)
                    ?: by(words, what.preferredTextLanguages)
                    ?: words.firstOrNull { tongue(it[4]) == null && '[' !in it[3] }?.get(1)
        val on = words.firstOrNull { it[2] == "1" }?.get(1)
        if (text != on) act("words", text ?: "-1")
    }

    override fun shape(to: Int) = act("shape", listOf("fit", "stretch", "zoom")[to.coerceIn(0, 2)])

    override fun later(sound: Long, words: Long) {
        act("soundDelay", sound)
        act("wordsDelay", words)
    }

    override fun words(address: String) = act("file", address)

    override fun close() {
        if (gone) return
        gone = true
        main.removeCallbacksAndMessages(null)
        Swift.hear("film.$name") {}
        Swift.ask("film.drop", name)
    }

    companion object {
        private var count = 0

        /** No new picture or sound for this long, while it should be playing, is a stop. */
        private const val STILL_MS = 1_200L

        fun can(): Boolean = Swift.has("film.make")

        /** VLC's four letters for a kind of code, in the words the app knows. */
        private fun kind(what: String, code: String): String {
            val c = code.lowercase()
            return when (what) {
                "picture" ->
                    when {
                        c.startsWith("h264") || c.startsWith("avc") -> "video/avc"
                        c.startsWith("hevc") || c.startsWith("hev") || c.startsWith("hvc") -> "video/hevc"
                        c.startsWith("mpgv") || c.startsWith("mp2v") -> "video/mpeg2"
                        c.startsWith("av01") -> "video/av01"
                        c.startsWith("vp9") || c.startsWith("vp09") -> "video/x-vnd.on2.vp9"
                        else -> "video/$c"
                    }
                "sound" ->
                    when {
                        c.startsWith("mp4a") -> "audio/mp4a-latm"
                        c.startsWith("mpga") -> "audio/mpeg-L2"
                        c.startsWith("mp3") -> "audio/mpeg"
                        c.startsWith("a52") -> "audio/ac3"
                        c.startsWith("eac3") -> "audio/eac3"
                        c.startsWith("dts") -> "audio/vnd.dts"
                        c.startsWith("trhd") || c.startsWith("mlp") -> "audio/true-hd"
                        c.startsWith("opus") -> "audio/opus"
                        c.startsWith("flac") -> "audio/flac"
                        else -> "audio/$c"
                    }
                else -> "text/" + c.ifEmpty { "plain" }
            }
        }
    }
}
