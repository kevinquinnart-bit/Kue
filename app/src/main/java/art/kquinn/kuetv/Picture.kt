package art.kquinn.kuetv

import android.content.Context
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.exoplayer.ExoPlayer

/**
 * The picture to suit what's on (Kevin, 16 December 2026: "preset sound and picture profiles for the genre of film or
 * TV being viewed"). The same five kinds as the sound ([SoundStyle]), picked the same way, so Sport looks and sounds
 * like Sport. KueTV can't reach the TV's own picture settings, so this works on KueTV's own picture: contrast,
 * colour and warmth, small steps, done by the phone or TV's graphics as each frame is shown.
 */
@OptIn(UnstableApi::class)
object PictureProfile {
    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    /**
     * Whether the player shapes the picture to suit what's on. Off unless turned on (17 December 2026: with it on,
     * every film from the catalogues and add-ons closed KueTV on Kevin's phone, which no error of KueTV's explained).
     */
    fun auto(context: Context): Boolean = prefs(context).getBoolean("pictureToSuit2", false)
    fun auto(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("pictureToSuit2", on).apply()
        Choices.touch()
    }

    /** "Sport: livelier colour, a touch more contrast" — what each kind does, for Options and Settings. */
    fun words(style: SoundStyle): String = when (style) {
        SoundStyle.NORMAL -> "as it comes"
        SoundStyle.SPORT -> "livelier colour, more contrast"
        SoundStyle.FILM -> "warmer, deeper, a touch darker"
        SoundStyle.DOCUMENTARY -> "richer colour, a touch more contrast"
        SoundStyle.MUSIC -> "bright, bold colour"
    }

    /** Each kind's changes. Normal is a change of nothing, so the picture's path stays set up for the next kind. */
    fun effects(style: SoundStyle): List<Effect> = when (style) {
        SoundStyle.NORMAL -> listOf(Contrast(0f))
        SoundStyle.SPORT -> listOf(Contrast(0.08f), HslAdjustment.Builder().adjustSaturation(12f).build())
        SoundStyle.FILM -> listOf(
            Contrast(0.06f), Brightness(-0.02f), HslAdjustment.Builder().adjustSaturation(-4f).build(),
            RgbAdjustment.Builder().setRedScale(1.03f).setGreenScale(1f).setBlueScale(0.96f).build(),
        )
        SoundStyle.DOCUMENTARY -> listOf(Contrast(0.05f), HslAdjustment.Builder().adjustSaturation(8f).build())
        SoundStyle.MUSIC -> listOf(Contrast(0.06f), HslAdjustment.Builder().adjustSaturation(15f).build())
    }

    /** Set on the player before it first starts, when on: the picture's path can only be set up then. */
    @Volatile var active = false
        private set

    fun setUp(context: Context, player: ExoPlayer) {
        active = auto(context)
        if (!active) return
        runCatching { player.setVideoEffects(effects(SoundStyle.NORMAL)) }
            .onFailure { active = false; Report.note("Picture", "couldn't set up: " + it.javaClass.simpleName) }
        // Marked while the picture goes through its changes: if KueTV is closed by Android before it is put away,
        // it was closed while doing this, and it goes off by itself (see [afterCrash]).
        if (active) prefs(context).edit().putBoolean("pictureLive", true).commit()
    }

    /** The player put away cleanly. */
    fun done(context: Context) {
        if (prefs(context).getBoolean("pictureLive", false)) prefs(context).edit().putBoolean("pictureLive", false).apply()
    }

    /**
     * KueTV was closed by a crash: when it was shaping the picture at the time, Picture to suit goes off, said in the
     * Report, so the next film plays as before. Called as KueTV starts.
     */
    fun afterCrash(context: Context) {
        if (!prefs(context).getBoolean("pictureLive", false)) return
        prefs(context).edit().putBoolean("pictureLive", false).putBoolean("pictureToSuit2", false).apply()
        Report.note("Picture", "turned off: KueTV was closed while it was shaping the picture")
    }

    /** Changes the picture while it plays; nothing when the path wasn't set up. */
    fun use(player: ExoPlayer, style: SoundStyle) {
        if (!active) return
        runCatching { player.setVideoEffects(effects(style)) }
            .onFailure { Report.note("Picture", "couldn't change to " + style.label + ": " + it.javaClass.simpleName) }
    }

    /** Whether a playing error came from the picture's changes rather than the stream. */
    fun isItsError(error: Throwable): Boolean {
        var e: Throwable? = error
        var depth = 0
        while (e != null && depth < 12) {
            val n = e.javaClass.name
            if ("VideoFrameProcessingException" in n || "VideoSink" in n || "androidx.media3.effect" in n) return true
            e = e.cause
            depth++
        }
        return false
    }

    /** After such an error: off from now on, said once. Takes effect when something is next opened. */
    fun giveUp(context: Context, error: Throwable) {
        if (!active || !isItsError(error)) return
        active = false
        auto(context, false)
        Report.note("Picture", "turned off: this device couldn't do it (" + error.javaClass.simpleName + ")")
        kueToast(context, "Picture to suit is off: this device couldn't do it. Open the channel again.")
    }
}
