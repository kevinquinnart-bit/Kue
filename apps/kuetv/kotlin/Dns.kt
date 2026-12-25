// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource

/** An iPhone looks names up its own way for every app, so there is no other to choose here. */
object KueDns {
    val names = listOf("Your internet's own")
    const val chosen = 0

    fun load(context: Context) {}

    fun set(context: Context, choice: Int) {}

    fun playerHttp(): HttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent(Provider.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
}
