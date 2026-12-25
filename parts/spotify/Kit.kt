// v2026.12.25
package com.spotify.android.appremote.api

import android.content.Context
import android.graphics.Bitmap
import com.spotify.protocol.types.Capabilities
import com.spotify.protocol.types.Empty
import com.spotify.protocol.types.Image
import com.spotify.protocol.types.ImageUri
import com.spotify.protocol.types.ListItem
import com.spotify.protocol.types.ListItems
import com.spotify.protocol.types.PlayerState
import kue.base.Phone

/** An answer from the Spotify app, which on an iPhone never comes. */
class CallResult<T> internal constructor() {
    fun setResultCallback(then: (T) -> Unit): CallResult<T> = this

    fun setErrorCallback(then: (Throwable) -> Unit): CallResult<T> = this

    fun setEventCallback(then: (T) -> Unit): CallResult<T> = this
}

class ConnectionParams private constructor(val clientId: String) {
    class Builder(private val id: String) {
        fun setRedirectUri(to: String): Builder = this

        fun showAuthView(to: Boolean): Builder = this

        fun build(): ConnectionParams = ConnectionParams(id)
    }
}

object Connector {
    interface ConnectionListener {
        fun onConnected(remote: SpotifyAppRemote)

        fun onFailure(error: Throwable)
    }
}

class ImagesApi internal constructor() {
    fun getImage(of: ImageUri, size: Image.Dimension): CallResult<Bitmap> = CallResult()
}

class UserApi internal constructor() {
    val capabilities: CallResult<Capabilities>
        get() = CallResult()
}

class ConnectApi internal constructor() {
    fun connectSwitchToLocalDevice(): CallResult<Empty> = CallResult()
}

class PlayerApi internal constructor() {
    fun subscribeToPlayerState(): CallResult<PlayerState> = CallResult()

    fun play(uri: String): CallResult<Empty> = CallResult()

    fun pause(): CallResult<Empty> = CallResult()

    fun resume(): CallResult<Empty> = CallResult()

    fun skipNext(): CallResult<Empty> = CallResult()

    fun skipPrevious(): CallResult<Empty> = CallResult()
}

class ContentApi internal constructor() {
    object ContentType {
        const val DEFAULT = "default"
    }

    fun getRecommendedContentItems(kind: String): CallResult<ListItems> = CallResult()

    fun getChildrenOfItem(item: ListItem, most: Int, from: Int): CallResult<ListItems> = CallResult()

    fun playContentItem(item: ListItem): CallResult<Empty> = CallResult()
}

class SpotifyAppRemote internal constructor() {
    val imagesApi = ImagesApi()
    val userApi = UserApi()
    val connectApi = ConnectApi()
    val playerApi = PlayerApi()
    val contentApi = ContentApi()

    companion object {
        fun isSpotifyInstalled(context: Context): Boolean = Phone.canOpen("spotify:")

        fun connect(context: Context, how: ConnectionParams, told: Connector.ConnectionListener) =
            told.onFailure(Exception("an iPhone lets KueSounds open songs in Spotify, not steer it from here."))

        fun disconnect(remote: SpotifyAppRemote) {}
    }
}
