// v2026.12.25
package kue.parts.media

import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.Renderer
import platform.UIKit.UIView

/** An engine with a picture to show. */
interface Pictured {
    val view: UIView
    /** How many pictures have been shown so far; 0 when it can't be known. */
    val pictures: Int

    /** 0 whole, 1 stretched to the space, 2 filling it with the edges cut off. */
    fun shape(to: Int)

    /** Sound or words later than the picture by so many millionths of a second. */
    fun later(sound: Long, words: Long)
}

/** The engine a new player gets: the one for sound or the one for films, as the app's parts say. */
object Engines {
    var maker: ((DataSource.Way, List<Renderer>) -> Engine)? = null

    fun make(way: DataSource.Way, parts: List<Renderer>): Engine =
        maker?.invoke(way, parts) ?: throw IllegalStateException("no engine to play with")
}
