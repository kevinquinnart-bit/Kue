// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer

/** Changing the picture's colours to suit what is on isn't done on an iPhone. */
object PictureProfile {
    const val active = false

    fun auto(context: Context): Boolean = false

    fun auto(context: Context, on: Boolean) {}

    fun words(style: SoundStyle): String = ""

    fun setUp(context: Context, player: ExoPlayer) {}

    fun done(context: Context) {}

    fun afterCrash(context: Context) {}

    fun use(player: ExoPlayer, style: SoundStyle) {}

    fun isItsError(error: Throwable): Boolean = false

    fun giveUp(context: Context, error: Throwable) {}
}
