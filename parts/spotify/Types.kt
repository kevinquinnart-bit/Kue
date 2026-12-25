// v2026.12.25
package com.spotify.protocol.types

class ImageUri(val raw: String?)

class Image private constructor() {
    enum class Dimension {
        LARGE,
        MEDIUM,
        SMALL,
    }
}

class ListItem(
    val id: String,
    val uri: String,
    val imageUri: ImageUri?,
    val title: String,
    val subtitle: String?,
    val playable: Boolean,
    val hasChildren: Boolean,
)

class ListItems(val items: Array<ListItem>)

class Capabilities(val canPlayOnDemand: Boolean)

class Artist(val name: String?)

class Track(val name: String?, val artist: Artist?, val imageUri: ImageUri?)

class PlayerState(val track: Track?, val isPaused: Boolean)

class Empty
