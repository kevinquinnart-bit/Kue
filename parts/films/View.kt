// v2026.12.25
package androidx.media3.ui

import android.content.Context
import android.view.View
import androidx.media3.common.Player
import kue.parts.media.LinedPlayer
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth

object AspectRatioFrameLayout {
    const val RESIZE_MODE_FIT = 0
    const val RESIZE_MODE_FIXED_WIDTH = 1
    const val RESIZE_MODE_FIXED_HEIGHT = 2
    const val RESIZE_MODE_FILL = 3
    const val RESIZE_MODE_ZOOM = 4
}

/** Where a player's picture goes on the page. The one that took it last has it. */
class PlayerView(context: Context) : View(context) {
    private val room =
        UIView().apply {
            backgroundColor = UIColor.blackColor
            clipsToBounds = true
            userInteractionEnabled = false
        }

    override val native: UIView
        get() = room

    val subtitleView: SubtitleView? = SubtitleView()

    var player: Player? = null
        set(to) {
            val was = picture()
            field = to
            val now = picture()
            if (was != null && was !== now && was.superview == room) was.removeFromSuperview()
            if (now != null && now.superview != room) {
                now.setFrame(room.bounds)
                now.setAutoresizingMask(UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight)
                room.addSubview(now)
            }
        }

    private fun picture(): UIView? = (player as? LinedPlayer)?.picture?.view

    var resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT
        set(to) {
            field = to
            (player as? LinedPlayer)
                ?.picture
                ?.shape(
                    when (to) {
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> 1
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> 2
                        else -> 0
                    }
                )
        }

    var useController = false
    var descendantFocusability = 0

    fun setShowSubtitleButton(to: Boolean) {}

    fun setShowBuffering(to: Int) {}

    companion object {
        const val SHOW_BUFFERING_NEVER = 0
        const val SHOW_BUFFERING_WHEN_PLAYING = 1
        const val SHOW_BUFFERING_ALWAYS = 2
    }
}

/** How subtitles look: letters, what is behind them and their edges. */
class CaptionStyleCompat(
    val foregroundColor: Int,
    val backgroundColor: Int,
    val windowColor: Int,
    val edgeType: Int,
    val edgeColor: Int,
    val typeface: Any?,
) {
    companion object {
        const val EDGE_TYPE_NONE = 0
        const val EDGE_TYPE_OUTLINE = 1
        const val EDGE_TYPE_DROP_SHADOW = 2
    }
}

/** The subtitles' own settings. VLC and the iPhone's player draw them on the picture themselves. */
class SubtitleView {
    fun setStyle(to: CaptionStyleCompat) {}

    fun setFractionalTextSize(to: Float) {}

    fun setBottomPaddingFraction(to: Float) {}

    fun setApplyEmbeddedStyles(to: Boolean) {}

    fun setApplyEmbeddedFontSizes(to: Boolean) {}

    companion object {
        const val DEFAULT_TEXT_SIZE_FRACTION = 0.0533f
        const val DEFAULT_BOTTOM_PADDING_FRACTION = 0.08f
    }
}
