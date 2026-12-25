// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.field
import org.json.JSONObject

/**
 * An app's cover. [sign]: a drawing, or empty for words; [words] what it says (empty: the app's name). [fill], [edge]
 * (its border, [wide] dp thick) and [ink], what it is written or drawn in, are colours by number ([Paint]); [shape] 0
 * rounded, 1 round, 2 square, 3 teardrop.
 */
data class AppCover(
    val sign: String = "",
    val words: String = "",
    val fill: Long = Paint.BOX,
    val edge: Long = Paint.YELLOW,
    val wide: Int = 1,
    val ink: Long = Paint.OWN,
    val shape: Int = 0,
) {
    fun toJson(): JSONObject =
        JSONObject()
            .put("i", sign)
            .put("t", words)
            .put("fill", fill)
            .put("edge", edge)
            .put("wide", wide)
            .put("ink", ink)
            .put("s", shape)

    companion object {
        /**
         * As kept by [toJson]. One from an earlier version, a look and a colour, is turned into what it looked like.
         */
        fun fromJson(o: JSONObject): AppCover {
            val c = AppCover(o.optString("i"), o.optString("t"), shape = o.optInt("s").coerceIn(0, 3))
            if (!o.has("l"))
                return c.copy(
                    fill = o.optLong("fill", c.fill),
                    edge = o.optLong("edge", c.edge),
                    wide = o.optInt("wide", c.wide).coerceIn(1, 4),
                    ink = o.optLong("ink"),
                )
            val colour = PanelStyle.OLD[o.optInt("c").coerceIn(0, PanelStyle.OLD.size - 1)]
            return when (o.optInt("l")) {
                1 -> c.copy(fill = Paint.NONE, edge = Paint.NONE, ink = colour)
                2 -> c.copy(fill = colour, edge = Paint.NONE)
                3 -> c.copy(fill = Paint.NONE, edge = colour, wide = 2, ink = colour)
                else -> c.copy(edge = colour, ink = colour)
            }
        }
    }
}

object Covers {
    /** The drawings to choose from: the phone's jobs, then a few more. */
    internal val signs: List<String> by lazy {
        (listOf(PhoneIcons.MESSAGE, PhoneIcons.CALL, PhoneIcons.CONTACT) +
                Functions.KEYS.map { Functions.iconOf(it) } +
                listOf(
                    KueCard.CAMERA,
                    KueSettings.Icons.VIDEO,
                    KueSettings.Icons.STAR,
                    KueSettings.Icons.HUB,
                    KueSettings.Icons.DOCUMENT,
                    KueSettings.Icons.RADIO,
                    KueSettings.Icons.SEARCH,
                    KueSettings.Icons.GEAR,
                ))
            .distinct()
    }

    /** The cover drawn [size] across. Too small for words, it has the first letter. */
    @Composable
    fun Face(key: String, c: AppCover, size: Dp, modifier: Modifier = Modifier) {
        val shape =
            IconLook.composeShape(
                when (c.shape) {
                    1 -> 2
                    2 -> 4
                    3 -> 5
                    else -> 1
                }
            )
        val fill = Paint.of(c.fill)
        // One that is the fill's own colour couldn't be seen.
        val ink =
            Paint.of(c.ink).takeIf { c.ink != c.fill }
                ?: if (fill != null && Paint.bright(c.fill)) Paint.against(fill) else K.Accent
        val edge = Paint.of(c.edge)
        val line =
            if (edge != null && c.wide > 1 && size < 30.dp) Modifier.border(1.dp, edge, shape)
            else Styles.edged(PanelStyle(edge = c.edge, wide = c.wide), shape)
        Box(
            modifier.size(size).clip(shape).then(if (fill == null) Modifier else Modifier.background(fill)).then(line),
            contentAlignment = Alignment.Center,
        ) {
            if (c.sign.isNotEmpty()) KueSettings.Icon(c.sign, size * 0.56f, ink, 2f)
            else {
                val all = c.words.ifBlank { Apps.labelOf(key) }.trim()
                val short = size < 34.dp
                // One line for one word, two for more; as big as its shape has room for.
                val lines = if (!short && ' ' in all) 2 else 1
                val scale = LocalDensity.current.fontScale
                BasicText(
                    if (short) all.take(1).uppercase() else all.split(' ').take(2).joinToString("\n"),
                    maxLines = lines,
                    softWrap = false,
                    autoSize =
                        TextAutoSize.StepBased(
                            minFontSize = 5.sp,
                            maxFontSize = (size.value * (if (short) 0.6f else 0.36f) / scale).coerceAtLeast(6f).sp,
                            stepSize = 0.5.sp,
                        ),
                    style =
                        TextStyle(
                            color = ink,
                            fontFamily = K.Poppins,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        ),
                    modifier = Modifier.padding(horizontal = size * (if (c.shape == 1) 0.11f else 0.07f)),
                )
            }
        }
    }

    /** Choosing it, seen at once here and on the page, small above it. */
    @Composable
    fun Choose(key: String) {
        val now = Store.layout.covers[key]
        fun set(c: AppCover?) = Store.update {
            it.copy(covers = if (c == null) it.covers - key else it.covers + (key to c))
        }
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        Sheets.Frame(
            Apps.labelOf(key).ifEmpty { "App" } + " cover",
            { Sheets.Emblem(PhoneIcons.PALETTE) },
            onBounds = { Arrange.under(it.top) },
            tall = 0.6f,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(key, 64.dp)
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f)) {
                    Styles.Chips(
                        listOf(if (isButton(key)) "Its own" else "App's own", "Words", "Sign"),
                        if (now == null) 0 else if (now.sign.isEmpty()) 1 else 2,
                    ) { n ->
                        val c = now ?: AppCover()
                        set(
                            when (n) {
                                0 -> null
                                1 -> c.copy(sign = "")
                                else -> c.copy(sign = c.sign.ifEmpty { signs[0] })
                            }
                        )
                    }
                }
            }
            if (now == null) return@Frame
            if (now.sign.isEmpty()) {
                var typed by remember(key) { mutableStateOf(now.words) }
                Box(Modifier.field(K.look), contentAlignment = Alignment.CenterStart) {
                    Typed(typed, Apps.labelOf(key) + "  (tap to change)") { v ->
                        typed = v.take(20)
                        set(now.copy(words = typed.trim()))
                    }
                }
            } else StyleCard.Drawings(signs[0], now.sign) { d -> set(now.copy(sign = d.ifEmpty { signs[0] })) }
            KueSettings.GroupLabel("Fill", K.look)
            StyleCard.Colours(now.fill, StyleCard.NO_FILL, "Fill") { c -> set(now.copy(fill = c)) }
            KueSettings.GroupLabel("Border", K.look)
            StyleCard.Colours(now.edge, listOf(Paint.NONE to "None"), "Border") { c ->
                set(now.copy(edge = c, wide = 2))
            }
            KueSettings.GroupLabel(if (now.sign.isEmpty()) "Words" else "Sign", K.look)
            StyleCard.Colours(now.ink, StyleCard.OWN_INK, "Words") { c -> set(now.copy(ink = c)) }
            KueSettings.GroupLabel("Shape", K.look)
            Styles.Chips(listOf("Rounded", "Round", "Square", "Drop"), now.shape) { set(now.copy(shape = it)) }
        }
    }
}
