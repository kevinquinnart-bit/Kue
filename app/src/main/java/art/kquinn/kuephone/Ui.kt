package art.kquinn.kuephone

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.draggable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** KuePhone' colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
object K {
    val Page = Color(0xFF0E1626)
    val Panel = Color(0xFF16213A)
    val Raised = Color(0xFF263A63)
    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color get() = Soft.copy(alpha = 0.45f)
    val Accent = Color(0xFFFFD23F)
    val Ink = Color.White
    /** Soft grey text; nearly white with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color get() = if (KueSettings.contrast) Color(0xFFE8EDF5) else Color(0xFFB9C2D3)
    /** The light blue of the Kue K: the second word of every Kue app's name, and "where you are". */
    val KueBlue = Color(0xFF5CCEFF)
    val Dark = Color(0xFF111111)
    /** The name, KuePhone, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
    val Unbounded = FontFamily(Font(R.font.unbounded_semibold, FontWeight.SemiBold))
    val Poppins = FontFamily(
        Font(R.font.poppins_regular, FontWeight.Normal),
        Font(R.font.poppins_bold, FontWeight.Bold),
        Font(R.font.poppins_bold, FontWeight.SemiBold),
    )

    val look = KueSettings.Look(
        page = Page, panel = Panel, raised = Raised, accent = Accent, onAccent = Dark, ink = Ink,
        soft = { Soft }, font = Poppins,
    )
}

/** KuePhone's own drawn icons, in the Kue style (24 by 24, drawn as lines). */
object PhoneIcons {
    const val WIDGET = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h16v7H4z"
    const val WALLPAPER = "M4 4h16v16H4zM4 15l4.5-4.5 4 4 2.5-2.5L20 17M15.5 9a1.5 1.5 0 1 0 0-.01"
    const val FOLDER = "M3.5 6.5h6l2 2h9v10h-17z"
    const val HIDE = "M3 12s3.3-6 9-6 9 6 9 6-3.3 6-9 6-9-6-9-6zM12 14.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM4 20L20 4"
    const val SHOW = "M3 12s3.3-6 9-6 9 6 9 6-3.3 6-9 6-9-6-9-6zM12 14.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"
    const val TALLER = "M12 4v16M8 8l4-4 4 4M8 16l4 4 4-4"
    const val SHORTER = "M12 4v6M12 14v6M8 6l4 4 4-4M8 18l4-4 4 4"
    const val UP = "M12 19V5M6 11l6-6 6 6"
    const val DOWN = "M12 5v14M6 13l6 6 6-6"
    const val HOME_ADD = "M4 11l8-7 8 7M6 9.5V20h5M18 9.5V13M17 16v6M14 19h6"
    const val APART = "M4 4h6v6H4zM14 14h6v6h-6zM14 4h6v6h-6zM4 14h6v6H4z"
    const val APPS = "M5 5h2v2H5zM11 5h2v2h-2zM17 5h2v2h-2zM5 11h2v2H5zM11 11h2v2h-2zM17 11h2v2h-2zM5 17h2v2H5zM11 17h2v2h-2zM17 17h2v2h-2z"
}

/** Words, never cut short with "…" (every Kue app). */
@Composable
internal fun Words(text: String, size: Int = 15, colour: Color = K.Ink, bold: Boolean = false, modifier: Modifier = Modifier, center: Boolean = false) {
    Text(
        text, color = colour, fontSize = size.sp, fontFamily = K.Poppins, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        lineHeight = (size * 1.3f).sp, modifier = modifier,
        textAlign = if (center) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
    )
}

@Composable
internal fun Button(text: String, main: Boolean = false, modifier: Modifier = Modifier, icon: String? = null, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (main) K.Accent else K.Raised)
            .then(if (main) Modifier else Modifier.border(1.dp, K.Edge, RoundedCornerShape(14.dp))).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { KueSettings.Icon(icon, 18.dp, if (main) K.Dark else K.Ink); Spacer(Modifier.width(8.dp)) }
        Words(text, 15, if (main) K.Dark else K.Ink, bold = main, modifier = Modifier.weight(1f, fill = false))
    }
}

/** A square icon button, 44 by 44, with its name read out and shown when held. */
@Composable
internal fun IconButton(icon: String, label: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(KueSettings.TITLE_ROW).clip(RoundedCornerShape(12.dp)).background(if (on) K.Accent else K.Raised).border(1.dp, K.Edge, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { KueSettings.Icon(icon, 22.dp, if (on) K.Dark else K.Ink) }
}

/** A page's title row: the back square on the left, the name, and anything else on the right. */
@Composable
internal fun Title(text: String, onBack: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null) {
    // THE Kue page header, as in KueSounds (Kevin, 6 December 2026: "a consistent approach ... one big pullable area"):
    // the handle strip, the name in the middle, buttons on the right; no Back button. The whole of it is the pull area:
    // pull it down past the line and the page goes back, else it springs back; a tap on the handle goes back too.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pull = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val closeAt = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
    val drag = if (onBack == null) Modifier else Modifier.draggable(
        orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
        state = androidx.compose.foundation.gestures.rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } },
        onDragStopped = { v ->
            if (pull.value > closeAt || v > 1_500f) { pull.snapTo(0f); onBack() }
            else pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
        },
    )
    // In one box, the same on every Kue page (Kevin, 7 December 2026: "match box style").
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp).graphicsLayer { translationY = pull.value * 0.5f }
            .clip(RoundedCornerShape(16.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(16.dp)).then(drag).padding(horizontal = 8.dp, vertical = 0.dp),
    ) {
        val stretch = (pull.value / closeAt).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(KueSettings.HANDLE_STRIP)
                .then(if (onBack != null) Modifier.clickable(onClickLabel = "Back", onClick = onBack) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (onBack != null) Box(Modifier.size(width = (44 + 20 * stretch).dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(if (stretch >= 1f) K.Accent else K.Soft.copy(alpha = 0.6f)))
        }
        Box(Modifier.fillMaxWidth().height(KueSettings.TITLE_ROW).padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Text(
                text, modifier = Modifier.padding(horizontal = 56.dp), color = K.Ink, fontSize = KueSettings.TITLE_SP.sp, fontFamily = K.Poppins,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (end != null) Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { end() }
        }
    }
}

/** A spinner and what is being done, for anything that takes time. */
@Composable
internal fun Working(text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Words(text, 14, K.Soft)
    }
}
