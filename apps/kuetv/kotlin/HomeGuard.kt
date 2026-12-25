// v2026.12.25
package art.kquinn.kuetv

import android.content.Context

/** Keeping KueTV on a TV's screen is for TVs only: on an iPhone there is nothing to watch over. */
object HomeGuard {
    const val AMAZON_HOME = ""
    const val APPSTORE = ""
    val running: Any? = null
    var inFront = false
    val pausedUntil = 0L

    fun opensWithTv(context: Context): Boolean = false

    fun sleepTv(): Boolean = false

    fun pause() {}

    fun pauseFor(ms: Long) {}

    fun wakeIfAsleep(context: Context) {}

    fun shown() {}

    fun listenForScreen(context: Context) {}

    fun start(context: Context) {}

    fun openKueTv(context: Context) {}
}

object TvChannels {
    fun writeProbe(context: Context) {}
}
