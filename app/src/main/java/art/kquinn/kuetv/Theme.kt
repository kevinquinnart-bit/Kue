// v2026.12.24
package art.kquinn.kuetv

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import art.kquinn.kuetv.TrText as Text

// The colours come from the look chosen in Settings › Looks, so a change shows straight away.
internal val Page: Color
    get() = Looks.page

internal val Panel: Color
    get() = Looks.panel

internal val Accent: Color
    get() = Looks.accentColour

internal val Soft: Color
    get() = Looks.soft

internal val Ink: Color
    get() = Looks.ink

internal val AccentInk: Color
    get() = Looks.accentInk

/** What a colour says, as in every Kue app: done or safe, worth a look, wrong or can't be undone. Deeper on light. */
internal val Good: Color
    get() = if (Looks.light) Color(0xFF2E7D32) else Color(0xFF66BB6A)

internal val Warn: Color
    get() = if (Looks.light) Color(0xFFB26A00) else Color(0xFFFFA62B)

internal val Bad: Color
    get() = if (Looks.light) Color(0xFFC62828) else Color(0xFFE5534B)

/** Live and recording, with white words on it. */
internal val OnAir = Color(0xFFD9453B)

/** The raised shade of the Kue blue look, which the player always wears. */
internal val Raised = Color(0xFF263A63)

/** The lesser words on something yellow. */
internal val SoftOnYellow = Color(0xFF2B2B2B)

/** The app's lettering: Poppins throughout. Signs it doesn't have (★ ● ≡) come from the device's own. */
private val Poppins =
    FontFamily(Font(R.font.poppins_regular, FontWeight.Normal), Font(R.font.poppins_bold, FontWeight.Bold))

/** The name, KueTV, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
private val Unbounded = FontFamily(Font(R.font.unbounded_semibold, FontWeight.SemiBold))

internal val KueType =
    Typography().let { t ->
        Typography(
            displayLarge = t.displayLarge.copy(fontFamily = Poppins),
            displayMedium = t.displayMedium.copy(fontFamily = Poppins),
            displaySmall = t.displaySmall.copy(fontFamily = Poppins),
            headlineLarge = t.headlineLarge.copy(fontFamily = Poppins),
            headlineMedium = t.headlineMedium.copy(fontFamily = Poppins),
            headlineSmall = t.headlineSmall.copy(fontFamily = Poppins),
            titleLarge = t.titleLarge.copy(fontFamily = Poppins),
            titleMedium = t.titleMedium.copy(fontFamily = Poppins),
            titleSmall = t.titleSmall.copy(fontFamily = Poppins),
            // Every line of text on the screens starts from this one and sets its own size, so the space between lines
            // is left to follow that size. A fixed one would make large lines sit on top of each other.
            bodyLarge = t.bodyLarge.copy(fontFamily = Poppins, lineHeight = TextUnit.Unspecified),
            bodyMedium = t.bodyMedium.copy(fontFamily = Poppins),
            bodySmall = t.bodySmall.copy(fontFamily = Poppins),
            labelLarge = t.labelLarge.copy(fontFamily = Poppins),
            labelMedium = t.labelMedium.copy(fontFamily = Poppins),
            labelSmall = t.labelSmall.copy(fontFamily = Poppins),
        )
    }

// Pieces

/** How a row looks on a phone, where nothing is focused: a plain row, the main button, or another button. */
internal enum class Look {
    ROW,
    MAIN,
    OTHER,
}

// Main

internal enum class Section(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    LIVE("Live TV"),
    GUIDE("TV Guide"),
    CATCHUP("Catch-up"),
    FILMS("Movies"),
    SERIES("Series"),
    RECORDINGS("Recordings"),
    APPS("TV apps"),
    SETTINGS("Settings"),
}

/**
 * The drawn picture in front of a category: All, Favourites, Recently watched, the user's own and Live TV's topics.
 * Null for the provider's own.
 */
internal fun categoryGlyph(id: String): Glyph? =
    when {
        id == ALL -> Glyph.ALL
        id == FAVOURITES -> Glyph.STAR
        id == RECENT -> Glyph.CLOCK
        id == AERIAL -> Glyph.AERIAL
        id.startsWith(MyCategories.PREFIX) -> Glyph.FOLDER
        id.startsWith(Topics.PREFIX) -> topicGlyph(id.removePrefix(Topics.PREFIX))
        else -> null
    }

/** The KueTV mark and name. */
@Composable
internal fun KueLogo(markSize: Dp, nameSize: TextUnit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Drawn by the device itself from the same picture as the app's icon.
        val context = LocalContext.current
        val px = with(LocalDensity.current) { markSize.roundToPx() }.coerceAtLeast(1)
        val mark =
            remember(px) {
                val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                context.getDrawable(R.drawable.kuetv_mark)?.let { d ->
                    d.setBounds(0, 0, px, px)
                    d.draw(android.graphics.Canvas(bitmap))
                }
                bitmap.asImageBitmap()
            }
        Image(bitmap = mark, contentDescription = null, modifier = Modifier.size(markSize))
        // "Kue" in the page's own ink, "TV" in light blue, as on the Kue apps. A soft shadow keeps the light blue
        // clear: a dark one on the dark look, and a dark blue one close in on the light look.
        val shadow =
            if (Looks.light)
                Shadow(
                    Color(0xB30E1626),
                    Offset(1f, 1.5f),
                    2f,
                )
            else Shadow(Color(0xCC000000), Offset(0f, 2f), 6f)
        val words = buildAnnotatedString {
            append("Kue")
            pushStyle(SpanStyle(color = KUE_LIGHT_BLUE, shadow = shadow))
            append("TV")
            pop()
        }
        // The name in Unbounded, the same as every Kue app's; the rest of the words are Poppins.
        androidx.compose.material3.Text(
            words,
            color = Ink,
            fontSize = nameSize,
            fontFamily = Unbounded,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** The light blue of the second word in every Kue app's name. */
internal val KUE_LIGHT_BLUE = Color(0xFF5CCEFF)

private val cogPath by lazy {
    PathParser().parsePathString(KueSettings.Icons.GEAR).toPath()
}

/** A plain drawn picture for each section, so the tiles read at a glance from the sofa. */
@Composable
internal fun SectionIcon(section: Section, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = w * 0.08f
        val stroke = Stroke(width = line, cap = StrokeCap.Round)
        when (section) {
            Section.SEARCH -> {
                drawCircle(color, radius = w * 0.27f, center = Offset(w * 0.42f, h * 0.42f), style = stroke)
                drawLine(
                    color,
                    Offset(w * 0.62f, h * 0.62f),
                    Offset(w * 0.88f, h * 0.88f),
                    strokeWidth = line * 1.3f,
                    cap = StrokeCap.Round,
                )
            }
            Section.LIVE -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.08f, h * 0.3f),
                    size = Size(w * 0.84f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = stroke,
                )
                drawLine(
                    color,
                    Offset(w * 0.34f, h * 0.08f),
                    Offset(w * 0.5f, h * 0.28f),
                    strokeWidth = line,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color,
                    Offset(w * 0.66f, h * 0.08f),
                    Offset(w * 0.5f, h * 0.28f),
                    strokeWidth = line,
                    cap = StrokeCap.Round,
                )
            }
            Section.GUIDE ->
                for (i in 0..2) {
                    val y = h * (0.25f + 0.25f * i)
                    drawLine(
                        color,
                        Offset(w * 0.1f, y),
                        Offset(w * 0.24f, y),
                        strokeWidth = line,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color,
                        Offset(w * 0.38f, y),
                        Offset(w * 0.9f, y),
                        strokeWidth = line,
                        cap = StrokeCap.Round,
                    )
                }
            Section.CATCHUP -> {
                drawArc(
                    color,
                    startAngle = -50f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(w * 0.12f, h * 0.12f),
                    size = Size(w * 0.76f, h * 0.76f),
                    style = stroke,
                )
                drawLine(
                    color,
                    Offset(w * 0.5f, h * 0.5f),
                    Offset(w * 0.5f, h * 0.3f),
                    strokeWidth = line,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color,
                    Offset(w * 0.5f, h * 0.5f),
                    Offset(w * 0.36f, h * 0.6f),
                    strokeWidth = line,
                    cap = StrokeCap.Round,
                )
                val tip =
                    Path().apply {
                        moveTo(w * 0.62f, h * 0.06f)
                        lineTo(w * 0.86f, h * 0.2f)
                        lineTo(w * 0.62f, h * 0.32f)
                        close()
                    }
                drawPath(tip, color)
            }
            Section.FILMS -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.08f, h * 0.18f),
                    size = Size(w * 0.84f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = stroke,
                )
                val play =
                    Path().apply {
                        moveTo(w * 0.42f, h * 0.36f)
                        lineTo(w * 0.64f, h * 0.5f)
                        lineTo(w * 0.42f, h * 0.64f)
                        close()
                    }
                drawPath(play, color)
            }
            Section.SERIES -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.3f, h * 0.1f),
                    size = Size(w * 0.6f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.06f),
                    style = stroke,
                )
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.1f, h * 0.32f),
                    size = Size(w * 0.6f, h * 0.5f),
                    cornerRadius = CornerRadius(w * 0.06f),
                )
            }
            Section.RECORDINGS -> {
                drawCircle(color, radius = w * 0.42f, center = center, style = stroke)
                drawCircle(color, radius = w * 0.24f, center = center)
            }
            Section.APPS ->
                for (x in 0..1) for (y in 0..1) {
                    drawRoundRect(
                        color,
                        topLeft = Offset(w * (0.1f + 0.44f * x), h * (0.1f + 0.44f * y)),
                        size = Size(w * 0.36f, h * 0.36f),
                        cornerRadius = CornerRadius(w * 0.07f),
                    )
                }
            Section.SETTINGS -> {
                // The same cog as in every Kue app.
                val s24 = size.minDimension / 24f
                withTransform({ scale(s24, s24, pivot = Offset.Zero) }) {
                    drawPath(
                        cogPath,
                        color,
                        style =
                            Stroke(
                                width = 1.8f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                    )
                }
            }
            Section.HOME -> {
                val house =
                    Path().apply {
                        moveTo(w * 0.5f, h * 0.1f)
                        lineTo(w * 0.9f, h * 0.48f)
                        lineTo(w * 0.78f, h * 0.48f)
                        lineTo(w * 0.78f, h * 0.88f)
                        lineTo(w * 0.22f, h * 0.88f)
                        lineTo(w * 0.22f, h * 0.48f)
                        lineTo(w * 0.1f, h * 0.48f)
                        close()
                    }
                drawPath(house, color)
            }
        }
    }
}
