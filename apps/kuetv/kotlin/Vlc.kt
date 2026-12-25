// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.Composable
import kue.parts.films.FilmLook

/**
 * Which player plays things: the iPhone's own for what it can read and VLC for the rest, or VLC for everything. Both
 * play on the same page here.
 */
object PlayerEngine {
    val names = listOf("Standard", "VLC")

    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    fun get(context: Context): Int = prefs(context).getInt("engine", 0).coerceIn(0, names.size - 1)

    fun set(context: Context, choice: Int) {
        prefs(context).edit().putInt("engine", choice).apply()
        Choices.touch()
    }

    /** VLC has no page of its own here. */
    fun vlc(context: Context): Boolean = false

    /** Hands the player the choices made in Settings, taken up by the next thing played. */
    fun ready(context: Context) {
        val app = context.applicationContext
        FilmLook.alwaysVlc = { get(app) == 1 }
        FilmLook.louder = { VolumeBoost.gain }
        FilmLook.later = { SoundSync.offsetUs to -SubtitleSync.offsetUs }
        FilmLook.options = {
            val out = ArrayList(Smoothing.vlcOptions(app))
            if (Sound.night(app)) out += "--audio-filter=compressor"
            out += SubtitleLook.vlcOptions(app)
            out
        }
    }
}

@Composable fun VlcScreen(items: List<Playable>, startIndex: Int, live: Boolean, onClose: () -> Unit) = onClose()
