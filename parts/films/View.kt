// v2026.12.30
package androidx.media3.ui

import android.content.Context
import android.view.View
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import kotlinx.cinterop.useContents
import kue.parts.media.LinedPlayer
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UILabel
import platform.UIKit.UIScreen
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

    val subtitleView: SubtitleView? = SubtitleView(room)

    /** One more, for words that aren't the stream's own. */
    fun moreSubtitles(): SubtitleView = SubtitleView(room)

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

/** The subtitles. VLC and the iPhone's player draw a film's own on the picture themselves; words made here go here. */
class SubtitleView internal constructor(private val on: UIView) {
    private var words: UILabel? = null
    private var style = CaptionStyleCompat(-1, 0x99000000.toInt(), 0, CaptionStyleCompat.EDGE_TYPE_NONE, 0, null)
    private var letters = DEFAULT_TEXT_SIZE_FRACTION
    private var foot = DEFAULT_BOTTOM_PADDING_FRACTION
    private var covered: Float? = null

    fun setCues(to: List<Cue>?) {
        val text = to.orEmpty().mapNotNull { it.text?.toString() }.joinToString("\n").trim()
        val label = words ?: if (text.isEmpty()) return else UILabel().also(::ready)
        label.text = text
        label.hidden = text.isEmpty()
        lay()
    }

    private fun ready(label: UILabel) {
        label.numberOfLines = 0
        label.textAlignment = NSTextAlignmentCenter
        on.addSubview(label)
        words = label
        dress()
    }

    private fun dress() {
        val label = words ?: return
        label.textColor = colour(style.foregroundColor)
        label.backgroundColor = colour(style.backgroundColor)
        val edged = style.edgeType != CaptionStyleCompat.EDGE_TYPE_NONE
        label.shadowColor = if (edged) colour(style.edgeColor) else null
        label.shadowOffset = CGSizeMake(1.0, 1.0)
        lay()
    }

    private fun colour(c: Int) =
        UIColor(
            red = ((c shr 16) and 255) / 255.0,
            green = ((c shr 8) and 255) / 255.0,
            blue = (c and 255) / 255.0,
            alpha = (c ushr 24) / 255.0,
        )

    /** At the foot of the picture, or above what stands over that. */
    private fun lay() {
        val label = words?.takeIf { !it.hidden } ?: return
        val (wide, high) = on.bounds.useContents { size.width to size.height }
        label.font = UIFont.boldSystemFontOfSize((high * letters).coerceAtLeast(SMALLEST))
        val (w, h) = label.sizeThatFits(CGSizeMake(wide * 0.9, high)).useContents { width + 16 to height + 6 }
        val top = on.convertRect(on.bounds, toView = null).useContents { origin.y }
        val clear = covered?.let { it / UIScreen.mainScreen.scale - top } ?: high
        val y = minOf(high * (1 - foot), clear) - h
        label.setFrame(CGRectMake((wide - w) / 2, y.coerceAtLeast(0.0), w, h))
        on.bringSubviewToFront(label)
    }

    /** Something stands over the picture from [top] of the window down, in dots; null when nothing does. */
    fun keepAbove(top: Float?) {
        covered = top
        lay()
    }

    fun setStyle(to: CaptionStyleCompat) {
        style = to
        dress()
    }

    fun setFractionalTextSize(to: Float) {
        letters = to
        lay()
    }

    fun setBottomPaddingFraction(to: Float) {
        foot = to
        lay()
    }

    fun setApplyEmbeddedStyles(to: Boolean) {}

    fun setApplyEmbeddedFontSizes(to: Boolean) {}

    companion object {
        const val DEFAULT_TEXT_SIZE_FRACTION = 0.0533f
        const val DEFAULT_BOTTOM_PADDING_FRACTION = 0.08f
        /** Letters smaller than this can't be read on a phone. */
        private const val SMALLEST = 14.0
    }
}
