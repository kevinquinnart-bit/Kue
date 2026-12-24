// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

// Signing in

/**
 * The first screen: the K, the name, then Listen, Discover and Experience, each with its mark, then Start listening,
 * which goes to Home with no sign-in, and Add your music.
 */
@Composable
internal fun Ui.Welcome() {
    var adding by remember { mutableStateOf(false) }
    if (adding) AddMusicBox { adding = false }
    // Glowing blue and yellow curves in two corners, a row of sound bars under the name, three rings evenly spaced
    // across the middle, a glowing yellow button, and Add your music between lines.
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { welcomeCurves() }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Sizes measured: the K a quarter of the width less a bit, the name under half the width, both closer
            // together, and lower sound bars close under the name.
            Mark(85.dp)
            Spacer(Modifier.height(12.dp))
            // 25 in Unbounded is the width 30 was in Poppins (measured from the two fonts): just under half the
            // screen, as in the design.
            Brand(25)
            Spacer(Modifier.height(6.dp))
            Canvas(Modifier.fillMaxWidth().height(44.dp)) { soundBars() }
            Spacer(Modifier.height(16.dp))
            // Three columns of one width, the middle one under the K. The width fits the space between the margins:
            // set to 104 each (312) on a phone with 304 between the margins, the row could not centre and ran 4 dp
            // to the right. Experience, the long word, in the middle, so the two short words either side balance.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val column = minOf(104.dp, maxWidth / 3)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for ((word, icon, colour) in
                        listOf(
                            Triple("Listen", MoreIcons.HEADPHONES, K.Accent),
                            Triple("Experience", MoreIcons.SPARKLE, K.Ink),
                            Triple("Discover", MoreIcons.COMPASS, K.KueBlue),
                        )) {
                        Column(Modifier.width(column), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(72.dp).border(2.5.dp, colour, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                KueSettings.Icon(icon, 28.dp, colour, 2f)
                            }
                            Spacer(Modifier.height(12.dp))
                            Words(word, 15, K.Ink, bold = true, centre = true)
                        }
                    }
                }
            }
            Spacer(Modifier.height(48.dp))
            Box(
                Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(16.dp)).clickable(
                    onClickLabel = "Start listening"
                ) {
                    PlayPrefs.welcomed = true
                    showWelcome = false
                },
                contentAlignment = Alignment.Center,
            ) {
                Words("Start listening", 20, K.Accent, bold = true)
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(1.dp).background(K.Soft.copy(alpha = 0.4f)))
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Add your sounds") { adding = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Words("Add your sounds", 17, K.Soft)
                }
                Box(Modifier.weight(1f).height(1.dp).background(K.Soft.copy(alpha = 0.4f)))
            }
        }
    }
}

/**
 * The welcome screen's corners: a lit blue curve top left and bottom right, a yellow one inside each, with a soft glow.
 */
private fun DrawScope.welcomeCurves() {
    val w = size.width
    val h = size.height
    val blue = Color(0xFF1E7BFF)
    val yellow = K.Accent
    fun glow(path: Path, brush: Brush, width: Float) {
        drawPath(path, brush, alpha = 0.10f, style = Stroke(width * 7f, cap = StrokeCap.Round))
        drawPath(path, brush, alpha = 0.22f, style = Stroke(width * 3f, cap = StrokeCap.Round))
        drawPath(path, brush, style = Stroke(width, cap = StrokeCap.Round))
    }
    val line = 2.5.dp.toPx()
    // Top left: from the left edge a fifth of the way down, up to the top edge two thirds across.
    val tl =
        Path().apply {
            moveTo(0f, h * 0.21f)
            cubicTo(w * 0.18f, h * 0.10f, w * 0.38f, h * 0.02f, w * 0.72f, 0f)
        }
    val tlFill =
        Path().apply {
            addPath(tl)
            lineTo(0f, 0f)
            close()
        }
    drawPath(
        tlFill,
        Brush.linearGradient(
            listOf(blue.copy(alpha = 0.22f), Color.Transparent),
            Offset(0f, 0f),
            Offset(w * 0.4f, h * 0.14f),
        ),
    )
    glow(tl, SolidColor(blue), line)
    // The yellow line just inside it, bright at the edge of the screen and fading out along the curve (no muddy mix
    // of yellow into blue).
    val tl2 =
        Path().apply {
            moveTo(0f, h * 0.245f)
            cubicTo(w * 0.16f, h * 0.14f, w * 0.32f, h * 0.07f, w * 0.62f, h * 0.035f)
        }
    glow(
        tl2,
        Brush.linearGradient(
            listOf(yellow, yellow.copy(alpha = 0f)),
            Offset(0f, h * 0.245f),
            Offset(w * 0.55f, h * 0.04f),
        ),
        line * 0.8f,
    )
    // Bottom right: the same turned round.
    val br =
        Path().apply {
            moveTo(w, h * 0.80f)
            cubicTo(w * 0.82f, h * 0.90f, w * 0.62f, h * 0.98f, w * 0.18f, h)
        }
    val brFill =
        Path().apply {
            addPath(br)
            lineTo(w, h)
            close()
        }
    drawPath(
        brFill,
        Brush.linearGradient(
            listOf(Color.Transparent, blue.copy(alpha = 0.22f)),
            Offset(w * 0.6f, h * 0.86f),
            Offset(w, h),
        ),
    )
    glow(br, SolidColor(blue), line)
    val br2 =
        Path().apply {
            moveTo(w, h * 0.755f)
            cubicTo(w * 0.84f, h * 0.86f, w * 0.68f, h * 0.93f, w * 0.38f, h * 0.965f)
        }
    glow(
        br2,
        Brush.linearGradient(
            listOf(yellow, yellow.copy(alpha = 0f)),
            Offset(w, h * 0.755f),
            Offset(w * 0.45f, h * 0.96f),
        ),
        line * 0.8f,
    )
}

/**
 * Where the music is, picked by the person, not set to Google. Google Drive is the one place KueSounds can read music
 * from today.
 */
@Composable
private fun Ui.AddMusicBox(onClose: () -> Unit) {
    Sheet(onClose) { _ ->
        Grouped.Header(null, "Where is your music?", "")
        Words(
            "Radio, podcasts, Relax and Meditation work without it.",
            13,
            K.Soft,
            centre = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        if (signingInNow) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Words("Opening Google…", 15, K.Soft)
            }
        } else {
            Front.LinkRow(MoreIcons.CLOUD, "Google Drive", "Pick the Google account your music is in") {
                startSignIn()
            }
        }
        if (signInTrouble.isNotBlank()) Words(signInTrouble, 15, K.Accent)
    }
}

/** On Home and in Music while not signed in: a box that opens the choice of where the music is. */
@Composable
fun Ui.AddMusic() {
    var adding by remember { mutableStateOf(false) }
    // Signed in while it is open: it closes itself.
    if (adding && !signedIn) AddMusicBox { adding = false }
    val again = Scanner.data.tracks.isNotEmpty()
    Front.LinkRow(
        MoreIcons.CLOUD,
        if (again) "Sign in to your music again" else "Add your sounds",
        if (again) "Google took the sign-in back" else "Choose where your music is",
    ) {
        adding = true
    }
}
