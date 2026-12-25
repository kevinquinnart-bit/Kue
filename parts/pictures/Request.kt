// v2026.12.25
package coil3.request

import android.content.Context

/** A picture asked for: what it is of, and how big it will be shown. */
class ImageRequest private constructor(val data: Any?, val side: Int, val heads: Map<String, String>) {
    class Builder(context: Context) {
        private var data: Any? = null
        private var side = 0
        var heads: Map<String, String> = emptyMap()

        fun data(of: Any?): Builder = apply { data = of }

        fun size(to: Int): Builder = apply { side = to }

        fun size(width: Int, height: Int): Builder = apply { side = maxOf(width, height) }

        fun memoryCacheKey(key: String?): Builder = this

        fun diskCacheKey(key: String?): Builder = this

        fun build(): ImageRequest = ImageRequest(data, side, heads)
    }

    override fun equals(other: Any?): Boolean =
        other is ImageRequest && other.data == data && other.side == side && other.heads == heads

    override fun hashCode(): Int = data.hashCode() * 31 + side
}

fun ImageRequest.Builder.crossfade(on: Boolean): ImageRequest.Builder = this

fun ImageRequest.Builder.crossfade(ms: Int): ImageRequest.Builder = this
