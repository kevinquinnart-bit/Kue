// v2026.12.25
package kue.parts.media

import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.Renderer

/** The engine a new player gets: the one for sound or the one for films, as the app's parts say. */
object Engines {
    var maker: ((DataSource.Way, List<Renderer>) -> Engine)? = null

    fun make(way: DataSource.Way, parts: List<Renderer>): Engine =
        maker?.invoke(way, parts) ?: throw IllegalStateException("no engine to play with")
}
