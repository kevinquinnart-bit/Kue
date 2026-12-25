// v2026.12.25
package coil3.network

import coil3.request.ImageRequest

class NetworkHeaders private constructor(internal val all: Map<String, String>) {
    class Builder {
        private val all = HashMap<String, String>()

        operator fun set(name: String, to: String): Builder = apply { all[name] = to }

        fun add(name: String, to: String): Builder = apply { all[name] = to }

        fun build(): NetworkHeaders = NetworkHeaders(all)
    }
}

fun ImageRequest.Builder.httpHeaders(to: NetworkHeaders): ImageRequest.Builder = apply { heads = to.all }
