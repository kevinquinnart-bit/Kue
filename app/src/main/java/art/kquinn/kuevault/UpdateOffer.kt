package art.kquinn.kuevault

// v1 (13 December 2026): the update offer drawn as KueSounds draws it, the same in every Kue phone app (Kevin, 13
// December 2026: "change the update message here and in all the Kue apps to match the one in KueSounds").

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * A newer KueVault is ready: one rounded card under the page's title, the words on the left, Update in yellow with a ring
 * growing out of it until tapped, and a drawn cross for Not now. What happens after Update is said in the card itself.
 */
@Composable
internal fun UpdateOffer(modifier: Modifier = Modifier) {
    val offer = Updates.offer ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updating by remember { mutableStateOf("") }
    var reopenNote by remember { mutableStateOf("") }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val quietNow = Updates.quiet(context)
        Words(
            if (updating.isNotEmpty()) updating
            else if (reopenNote.isNotEmpty()) reopenNote
            else "KueVault " + offer.name + " is ready." + if (quietNow) " Update now, or it goes on when you leave KueVault." else "",
            15, lines = 3, modifier = Modifier.weight(1f),
        )
        if (updating.isEmpty()) {
            Button("Update", main = true, modifier = Modifier.pingRing().height(44.dp)) {
                if (!Updates.mayInstall(context)) {
                    Updates.openInstallPermission(context)
                } else if (!Updates.mayReopen(context) && !Updates.askedReopen(context)) {
                    // Once: Android's switch that lets KueVault open itself again after the update. Turned down, the
                    // update still goes on next tap, with a notice to open it.
                    Updates.markAskedReopen(context)
                    reopenNote = "Turn on \"Allow display over other apps\" so KueVault opens again by itself after updating, then come back and tap Update."
                    Updates.openReopenPermission(context)
                } else {
                    updating = "Putting version " + offer.name + " on…"
                    scope.launch {
                        val word = Updates.updateByHand(context) { updating = it }
                        if (Updates.offer == null) Updates.offer = offer.takeIf { !word.startsWith("Putting") }
                        updating = if (word.startsWith("Putting")) "" else word
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Not now") { Updates.putOff = offer.code; Updates.offer = null },
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, K.Soft, 2.2f) }
        }
    }
}

/** KueSounds' live pulse: a ring keeps growing out of the button and fading, until it is tapped. Still when the phone's animations are off. */
private fun Modifier.pingRing(): Modifier = composed {
    val context = LocalContext.current
    val still = remember {
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    if (still) return@composed Modifier
    val ease = Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }
    val t by rememberInfiniteTransition(label = "ping").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = ease)), label = "pingT")
    drawBehind {
        val grow = 9.dp.toPx() * t
        drawRoundRect(
            K.Accent.copy(alpha = (1f - t) * 0.7f), topLeft = Offset(-grow, -grow), size = Size(size.width + grow * 2f, size.height + grow * 2f),
            cornerRadius = CornerRadius(22.dp.toPx() + grow), style = Stroke(2.dp.toPx()),
        )
    }
}
