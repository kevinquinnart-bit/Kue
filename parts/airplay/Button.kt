// v2026.12.25
package androidx.media3.cast

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.readValue
import platform.AVKit.AVRoutePickerView
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIColor

/** Opens the iPhone's list of speakers and TVs near by. */
@Composable
fun MediaRouteButton(modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    UIKitView(
        factory = {
            AVRoutePickerView(CGRectZero.readValue()).apply {
                backgroundColor = UIColor.clearColor
                prioritizesVideoDevices = false
            }
        },
        modifier = modifier,
        update = {
            it.tintColor =
                UIColor(
                    red = ink.red.toDouble(),
                    green = ink.green.toDouble(),
                    blue = ink.blue.toDouble(),
                    alpha = ink.alpha.toDouble(),
                )
        },
        properties = UIKitInteropProperties(placedAsOverlay = true),
    )
}
