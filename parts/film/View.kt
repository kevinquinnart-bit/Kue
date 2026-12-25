// v2026.12.25
package androidx.media3.ui

import android.content.Context
import android.view.View
import androidx.media3.exoplayer.ExoPlayer
import kue.base.Phone
import platform.AVKit.AVPlayerViewController
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController

/** The iPhone's own player page, with its buttons, inside the app's page. */
class PlayerView(context: Context) : View(context) {
    private val page =
        AVPlayerViewController().apply {
            view.backgroundColor = UIColor.blackColor
            allowsPictureInPicturePlayback = true
        }

    var player: ExoPlayer? = null
        set(to) {
            field = to
            page.player = to?.self
        }

    var useController: Boolean
        get() = page.showsPlaybackControls
        set(on) {
            page.showsPlaybackControls = on
        }

    override val native: UIView
        get() {
            if (page.parentViewController == null) {
                Phone.page.addChildViewController(page)
                page.didMoveToParentViewController(Phone.page)
            }
            return page.view
        }
}
