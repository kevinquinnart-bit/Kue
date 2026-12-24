// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.field
import org.json.JSONObject

/**
 * An app's cover. [sign]: a drawing, or empty for words; [words] what it says (empty: the app's name); [look] 0 the Kue
 * panel, 1 clear, 2 filled, 3 an outline; [colour] one of [Styles.COLOURS]; [shape] 0 rounded, 1 round, 2 square, 3
 * teardrop.
 */
data class AppCover(
    val sign: String = "",
    val words: String = "",
    val look: Int = 0,
    val colour: Int = 0,
    val shape: Int = 0,
) {
    fun toJson(): JSONObject =
        JSONObject().put("i", sign).put("t", words).put("l", look).put("c", colour).put("s", shape)

    companion object {
        fun fromJson(o: JSONObject): AppCover =
            AppCover(
                o.optString("i"),
                o.optString("t"),
                o.optInt("l").coerceIn(0, 3),
                o.optInt("c").coerceIn(0, 6),
                o.optInt("s").coerceIn(0, 3),
            )
    }
}

object Covers {
    /** The drawings to choose from: the phone's jobs, then a few more. */
    private val signs: List<String> by lazy {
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
        val colour = Styles.COLOURS[c.colour]
        val ink = if (c.look == 2) K.Dark else colour
        Box(
            modifier
                .size(size)
                .clip(shape)
                .then(
                    when (c.look) {
                        1 -> Modifier
                        2 -> Modifier.background(colour)
                        3 -> Modifier.border(if (size < 30.dp) 1.dp else 2.dp, colour, shape)
                        else ->
                            Modifier.background(K.Panel)
                                .border(
                                    1.dp,
                                    Brush.verticalGradient(
                                        listOf(colour.copy(alpha = 0.8f), colour.copy(alpha = 0.3f))
                                    ),
                                    shape,
                                )
                    }
                ),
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

    /** Choosing it, seen at once here and on the home screen. */
    @Composable
    fun Choose(key: String) {
        val now = Store.layout.covers[key]
        fun set(c: AppCover?) = Store.update {
            it.copy(covers = if (c == null) it.covers - key else it.covers + (key to c))
        }
        Sheets.Frame(Apps.labelOf(key).ifEmpty { "App" } + " cover", { Sheets.Emblem(PhoneIcons.PALETTE) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(key, 64.dp)
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f)) {
                    Styles.Chips(
                        listOf("App's own", "Words", "Sign"),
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
            } else
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (row in signs.chunked(7)) Row(Modifier.fillMaxWidth()) {
                        for (i in row) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable(
                                    role = Role.RadioButton,
                                    onClickLabel = "Sign",
                                ) {
                                    set(now.copy(sign = i))
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                KueSettings.Icon(i, 24.dp, if (i == now.sign) K.Accent else K.Ink)
                            }
                        }
                        repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            Styles.Chips(listOf("Panel", "Clear", "Filled", "Outline"), now.look) { set(now.copy(look = it)) }
            Styles.Chips(listOf("Rounded", "Round", "Square", "Drop"), now.shape) { set(now.copy(shape = it)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Styles.COLOURS.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton, onClickLabel = "Colour") { set(now.copy(colour = i)) }
                            .then(if (i == now.colour) Modifier.border(2.dp, K.Ink, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(c))
                    }
                }
            }
        }
    }
}
