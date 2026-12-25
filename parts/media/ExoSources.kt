// v2026.12.25
package androidx.media3.exoplayer.source

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource

interface MediaSource {
    interface Factory {
        val way: DataSource.Way
    }
}

class DefaultMediaSourceFactory(private val from: DataSource.Factory, by: Any? = null) : MediaSource.Factory {
    constructor(context: Context) : this(DefaultDataSource.Factory(context))

    override val way: DataSource.Way
        get() = from.way
}
