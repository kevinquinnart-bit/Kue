// v2026.12.25
package androidx.media3.datasource.cache

import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.WebSource
import java.io.File

class LeastRecentlyUsedCacheEvictor(val most: Long)

interface Cache {
    val folder: File
    val most: Long

    fun release()
}

/** A folder of what was played lately, the oldest let go of first. */
class SimpleCache(override val folder: File, by: LeastRecentlyUsedCacheEvictor, base: StandaloneDatabaseProvider) :
    Cache {
    override val most: Long = by.most

    override fun release() {}
}

class CacheDataSource private constructor() {
    class Factory : DataSource.Factory {
        private var cache: Cache? = null
        private var base: DataSource.Factory? = null

        fun setCache(to: Cache): Factory = apply { cache = to }

        fun setUpstreamDataSourceFactory(to: DataSource.Factory?): Factory = apply { base = to }

        fun setFlags(to: Int): Factory = this

        override fun createDataSource(): DataSource = WebSource(way)

        override val way: DataSource.Way
            get() {
                val w = base?.way ?: DataSource.Way()
                return DataSource.Way(w.turn, w.headers, w.http, cache?.let { DataSource.Kept(it.folder, it.most) })
            }
    }

    companion object {
        const val FLAG_BLOCK_ON_CACHE = 1
        const val FLAG_IGNORE_CACHE_ON_ERROR = 2
        const val FLAG_IGNORE_CACHE_FOR_UNSET_LENGTH_REQUESTS = 4
    }
}
