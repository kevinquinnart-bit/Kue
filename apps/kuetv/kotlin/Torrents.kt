// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException

/** Torrents aren't played on an iPhone: Apple doesn't let an app in its store do it. */
object Torrents {
    fun folder(context: Context): File = File(context.cacheDir, "torrents")
}

object TorrentLink {
    fun stop() {}

    fun close(context: Context) {}
}

class TorrentSource(context: Context) : DataSource {
    override fun open(dataSpec: DataSpec): Long = throw IOException("Torrents can't be played on an iPhone.")

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = null

    override fun close() {}
}
