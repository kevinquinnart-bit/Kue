// v2026.12.29
package art.kquinn.kuesounds

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * Does [act] over and over, [ms] apart, while the page is on the screen. Behind another app, or with the screen off, it
 * would only use the battery: it stops there, and begins again when the page is back or one of [keys] changes, with
 * [act] at once or, not [atOnce], after the first wait.
 */
@Composable
fun Every(ms: Long, vararg keys: Any?, atOnce: Boolean = true, act: suspend () -> Unit) {
    val now by rememberUpdatedState(act)
    val page = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(page, *keys) {
        page.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!atOnce) delay(ms)
            while (true) {
                now()
                delay(ms)
            }
        }
    }
}
