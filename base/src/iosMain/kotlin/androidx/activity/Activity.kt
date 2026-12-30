// v2026.12.30
package androidx.activity

import android.app.Activity
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/** The app's page, drawn by Compose. */
open class ComponentActivity : Activity(), LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    internal var content: (@Composable () -> Unit)? by mutableStateOf(null)

    override val lifecycle: Lifecycle
        get() = registry

    val onBackPressedDispatcher = OnBackPressedDispatcher()

    internal fun move(to: Lifecycle.Event) {
        when (to) {
            Lifecycle.Event.ON_CREATE -> make()
            Lifecycle.Event.ON_START -> start()
            Lifecycle.Event.ON_RESUME -> resume()
            Lifecycle.Event.ON_PAUSE -> pause()
            Lifecycle.Event.ON_STOP -> stop()
            else -> {}
        }
        registry.handleLifecycleEvent(to)
    }

    fun <I, O> registerForActivityResult(
        contract: ActivityResultContract<I, O>,
        then: (O) -> Unit,
    ): ActivityResultLauncher<I> = ActivityResultLauncher(contract) { then }

    fun addOnNewIntentListener(told: (Intent) -> Unit) {}

    fun reportFullyDrawn() {}
}

class OnBackPressedDispatcher {
    fun onBackPressed() {
        kue.base.BackStack.go()
    }
}

/** How the strips along the top and foot look: an iPhone app always draws under them, and says so elsewhere. */
class SystemBarStyle private constructor() {
    companion object {
        fun dark(scrim: Int): SystemBarStyle = SystemBarStyle()

        fun light(scrim: Int, darkScrim: Int): SystemBarStyle = SystemBarStyle()
    }
}

fun ComponentActivity.enableEdgeToEdge(
    statusBarStyle: SystemBarStyle = SystemBarStyle.dark(0),
    navigationBarStyle: SystemBarStyle = SystemBarStyle.dark(0),
) {}
