// v2026.12.25
package art.kquinn.kuetv

import android.content.Context

/** Subtitles made from the sound aren't made on an iPhone yet, so they are never offered. */
object AutoSubs {
    const val REST_MS = 40_000L
    val progress = -1
    val problem = ""
    val words = ""
    val tooSlow = false
    val givenUp = false
    var listening = false

    fun on(context: Context): Boolean = false

    fun ready(context: Context): Boolean = false

    fun set(context: Context, on: Boolean) {}

    fun carryOn(context: Context) {}

    fun export(context: Context): String = "-"

    fun import(context: Context, body: String) {}

    fun download(context: Context) {}

    fun again() {}

    fun fresh() {}

    fun listen(context: Context, wanted: Boolean) {}

    fun giveWay() {}
}
