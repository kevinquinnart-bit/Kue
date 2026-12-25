// v2026.12.25
package kue.base

import android.net.Uri
import platform.AVFoundation.AVPlayerItem

/** How a video that isn't a plain file is played: whoever keeps it puts a way here, which says no to any other. */
object Films {
    var way: ((Uri, (AVPlayerItem?) -> Unit) -> Boolean)? = null
}
