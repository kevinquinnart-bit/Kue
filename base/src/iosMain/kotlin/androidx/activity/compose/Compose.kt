// v2026.12.25
package androidx.activity.compose

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kue.base.BackStack

fun ComponentActivity.setContent(parent: CompositionContext? = null, content: @Composable () -> Unit) {
    this.content = content
}

val LocalActivity = compositionLocalOf<Activity?> { kue.base.Phone.activity }

@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val ear = remember { BackStack.Ear(enabled, onBack) }
    SideEffect {
        ear.on = enabled
        ear.hear = onBack
    }
    DisposableEffect(ear) {
        BackStack.add(ear)
        onDispose { BackStack.drop(ear) }
    }
}

typealias ManagedActivityResultLauncher<I, O> = ActivityResultLauncher<I>

@Composable
fun <I, O> rememberLauncherForActivityResult(
    contract: ActivityResultContract<I, O>,
    onResult: (O) -> Unit,
): ActivityResultLauncher<I> {
    val then = rememberUpdatedState(onResult)
    val how = rememberUpdatedState(contract)
    return remember { ActivityResultLauncher({ how.value }) { then.value } }
}
