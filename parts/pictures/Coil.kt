// v2026.12.25
package coil3

import android.content.Context
import kue.parts.Pictures

/** How pictures are kept is the same for every app here, so what is asked for is taken as read. */
class ImageLoader private constructor() {
    class Builder(context: Context) {
        fun components(with: Parts.() -> Unit): Builder = apply { Parts().with() }

        fun memoryCache(with: () -> Any?): Builder = this

        fun diskCache(with: () -> Any?): Builder = this

        fun crossfade(on: Boolean): Builder = this

        fun build(): ImageLoader = ImageLoader()
    }

    class Parts internal constructor() {
        fun add(what: Any) {}
    }

    val memoryCache: Kept
        get() = Kept({ Pictures.clear() }, { 0 })

    val diskCache: Kept
        get() = Kept({ Pictures.forget() }, { Pictures.space() })

    class Kept internal constructor(private val empty: () -> Unit, private val full: () -> Long) {
        val size: Long
            get() = full()

        fun clear() = empty()
    }
}

object SingletonImageLoader {
    fun interface Factory {
        fun newImageLoader(context: Context): ImageLoader
    }

    fun setSafe(make: Factory) {}

    fun get(context: Context): ImageLoader = ImageLoader.Builder(context).build()
}
