// v2026.12.30
package androidx.compose.ui.viewinterop

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import platform.UIKit.UIView

/** How long the page has to take a touch that is shared, in thousandths of a second. */
private const val FIRST_SAY = 250

/** One of the phone's own views (a web page, a map, a film) in among the app's drawn page. */
@Composable
fun <T : View> AndroidView(
    factory: (Context) -> T,
    modifier: Modifier = Modifier,
    onReset: ((T) -> Unit)? = null,
    onRelease: (T) -> Unit = {},
    update: (T) -> Unit = {},
) {
    val context = LocalContext.current
    val view = remember { factory(context) }
    UIKitView(
        factory = { view.native ?: UIView() },
        modifier = modifier,
        update = { update(view) },
        onRelease = { onRelease(view) },
        properties =
            UIKitInteropProperties(
                interactionMode =
                    if (view.shares) UIKitInteropInteractionMode.Cooperative(FIRST_SAY)
                    else UIKitInteropInteractionMode.NonCooperative
            ),
    )
}
