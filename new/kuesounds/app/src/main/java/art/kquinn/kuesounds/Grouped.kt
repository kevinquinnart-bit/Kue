// v2026.12.29
package art.kquinn.kuesounds

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuesounds.KueSettings.surface
import java.io.File

/**
 * A list in groups: each group a rounded box with a yellow heading and its sign, each line a sign, its words and an
 * arrow. Yellow is what is on; red is what can't be undone in the app.
 */
object Grouped {
    /** Red for a line that deletes. */
    val Danger: Color
        get() = KueSettings.Bad

    /**
     * The top of a sheet: the name over the line below it, in the middle of the sheet. A [cover] sits at the left and
     * [corner] (a song's heart) at the right, with as much room kept either side, so the words stay in the middle.
     */
    @Composable
    fun Header(
        cover: File?,
        title: String,
        below: String,
        round: Boolean = false,
        corner: (@Composable () -> Unit)? = null,
    ) {
        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
            if (cover != null) {
                Ui.Cover(
                    cover,
                    Modifier.align(Alignment.CenterStart).size(HEAD),
                    corner = 8.dp,
                    glyphSize = 20.dp,
                    round = round,
                )
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = HEAD + 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // A long name takes two lines, never cut off, and so does the line below it.
                    Fit(title, 16, K.Ink, true, 2)
                    if (below.isNotEmpty()) Fit(below, if (below.length > 34) 12 else 13, K.Soft, false, 2)
                }
            } else
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = if (corner != null) 48.dp else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Ui.Words(title, 15, bold = true, centre = true, modifier = Modifier.fillMaxWidth())
                    if (below.isNotEmpty())
                        Ui.Words(below, 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth())
                }
            if (corner != null) Box(Modifier.align(Alignment.CenterEnd)) { corner() }
        }
    }

    private val HEAD = 42.dp

    @Composable
    private fun Fit(words: String, size: Int, colour: Color, bold: Boolean, lines: Int = 1) =
        BasicText(
            Ui.noEmoji(words),
            maxLines = lines,
            softWrap = lines > 1,
            overflow = TextOverflow.Ellipsis,
            style =
                TextStyle(
                    color = colour,
                    lineHeight = 1.15.em,
                    fontFamily = K.Poppins,
                    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                ),
            autoSize =
                TextAutoSize.StepBased(
                    minFontSize = 10.sp,
                    maxFontSize = size.sp,
                    stepSize = 0.5.sp,
                ),
        )

    /** How tall a [Line] is at least: 40 dp, or what makes a long menu fit one screen (see [lineToFit]). */
    val LocalLine = compositionLocalOf { 40.dp }

    /**
     * The height that lets [lines] lines in [groups] groups under a one-row header fit a sheet with no scrolling, on
     * this screen: never under 32 dp, nor over 46.
     */
    @Composable
    fun lineToFit(lines: Int, groups: Int): Dp {
        val tall = LocalConfiguration.current.screenHeightDp * 0.9f
        val rest = tall - 30 - 50 - 26 - 12 - groups * 40
        return (rest / lines).coerceIn(32f, 46f).dp
    }

    /** One group: its heading in yellow with its sign, then its lines. Groups are spaced apart. */
    @Composable
    fun Group(title: String, icon: String, content: @Composable ColumnScope.() -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            // Tight enough that the player's More fits on one screen.
            Modifier.fillMaxWidth()
                .padding(bottom = 6.dp)
                .surface(Ui.look, shape, K.Raised)
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(icon, 16.dp, K.Accent, SongIcons.lineFor(icon, 2f))
                Spacer(Modifier.width(8.dp))
                Ui.Words(title, 13, K.Accent, bold = true)
            }
            content()
        }
    }

    /** One line: its sign, its words (and a line under them), and an arrow. [lit] is yellow, [danger] red. */
    @Composable
    fun Line(
        label: String,
        icon: String? = null,
        glyph: Glyph? = null,
        lit: Boolean = false,
        danger: Boolean = false,
        below: String? = null,
        onClick: () -> Unit,
    ) {
        val c =
            when {
                danger -> Danger
                lit -> K.Accent
                else -> K.Ink
            }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = LocalLine.current)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = label, onClick = onClick)
                .padding(vertical = if (below.isNullOrEmpty()) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (icon != null) KueSettings.Icon(icon, 20.dp, c, SongIcons.lineFor(icon, 2f))
                else if (glyph != null) Sign(glyph, 20.dp, c)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Ui.Words(label, 15, c, bold = lit)
                if (!below.isNullOrEmpty()) Ui.Words(below, 12, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
        }
    }

    /** Room at the foot of a sheet. */
    @Composable fun End() = Spacer(Modifier.height(4.dp))
}
