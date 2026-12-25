// v2026.12.25
package com.dropbox.core

class DbxRequestConfig private constructor(val clientIdentifier: String) {
    class Builder internal constructor(private val name: String) {
        fun build(): DbxRequestConfig = DbxRequestConfig(name)
    }

    companion object {
        fun newBuilder(name: String): Builder = Builder(name)
    }
}
