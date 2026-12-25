// v2026.12.25
package kue.parts

import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import kue.parts.media.Engines
import kue.parts.sounds.SoundEngine

/** Music and speech: read, shaped and played with no gap. */
fun sounds() {
    Engines.maker = { way, parts ->
        SoundEngine(way, parts.filterIsInstance<MediaCodecAudioRenderer>().firstOrNull()?.sink?.shapes.orEmpty())
    }
}
