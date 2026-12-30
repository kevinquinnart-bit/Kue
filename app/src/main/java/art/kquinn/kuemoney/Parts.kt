// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuemoney.KueSettings.field
import java.util.Locale

/** KueMoney's own drawn icons (24 by 24, lines). */
object MoreIcons {
    const val WALLET = "M4 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4zM4 7V6a2 2 0 0 1 2-2h10M15 13.5h2"
    const val BARS = "M5 20V11M10 20V5M15 20v-7M20 20V9M3.5 20h17"
    const val GAUGE = "M4 16a8 8 0 1 1 16 0M12 16l4-5"
    const val TAG = "M3.5 12.5V4h8.5l8.5 8.5-8 8zM8.5 9.5a1 1 0 1 0 0-2 1 1 0 0 0 0 2z"
    const val CARD = "M3 6h18v12H3zM3 10h18M6.5 14.5h4"
    const val BELL = "M6 17V11a6 6 0 0 1 12 0v6l1.5 2h-15zM10 21h4"
    const val BULB = "M9 18h6M10 21h4M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2.1h5c0-.9.4-1.6 1-2.1A6 6 0 0 0 12 3z"
    const val LEFT = "M15 5l-7 7 7 7"
    const val RIGHT = "M9 5l7 7-7 7"
}

object Parts {
    val Good: Color
        get() = KueSettings.Good

    val Bad: Color
        get() = KueSettings.Bad

    /** The header box of a page: the big sums. */
    @Composable
    fun Hero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        val look = K.look
        Column(
            modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueHero(look) }).padding(16.dp),
            content = content,
        )
    }

    /** A thin bar, [part] of it filled; red once it passes the whole. */
    @Composable
    fun Bar(part: Float, colour: Color = K.KueBlue, modifier: Modifier = Modifier) {
        val over = part > 1f
        Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(K.Raised)) {
            Box(
                Modifier.fillMaxWidth(part.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (over) Bad else colour)
            )
        }
    }

    /** Words on the left, a sum on the right. */
    @Composable
    fun Line(left: String, right: String, colour: Color = K.Ink, size: Int = 15, bold: Boolean = false) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(left, size, if (colour == K.Ink) K.Soft else colour, modifier = Modifier.weight(1f))
            Words(right, size, colour, bold = bold)
        }
    }

    /** A row to tap: an icon (or [lead]), a name with a line under it, and a sum on the right. No box round it. */
    @Composable
    fun Item(
        icon: String?,
        name: String,
        detail: String = "",
        right: String = "",
        rightDetail: String = "",
        detailColour: Color = K.Soft,
        rightColour: Color = K.Ink,
        lead: (@Composable () -> Unit)? = null,
        onClick: (() -> Unit)? = null,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .then(if (onClick != null) Modifier.clickable(onClickLabel = name, onClick = onClick) else Modifier)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                KueSettings.Icon(icon, 22.dp, K.KueBlue)
                Spacer(Modifier.width(12.dp))
            } else if (lead != null) {
                lead()
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Words(name, 15, bold = true)
                if (detail.isNotEmpty()) Words(detail, 12, detailColour)
            }
            if (right.isNotEmpty() || rightDetail.isNotEmpty())
                Column(horizontalAlignment = Alignment.End) {
                    if (right.isNotEmpty()) Words(right, 15, rightColour)
                    if (rightDetail.isNotEmpty()) Words(rightDetail, 12, K.Soft)
                }
        }
    }

    /** One choice from a row of chips. */
    @Composable
    fun Chips(label: String, options: List<String>, chosen: String, onPick: (String) -> Unit) {
        Column {
            if (label.isNotEmpty()) {
                Words(label, 13, K.Soft)
                Spacer(Modifier.height(6.dp))
            }
            FlowRow(
                Modifier,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (o in options) KueSettings.SubChip(o, o == chosen, K.look) { onPick(o) }
            }
        }
    }

    /** Who a line belongs to: shared, someone or somewhere already used, or a new name typed in. */
    @Composable
    fun Who(value: String, onChange: (String) -> Unit) {
        val known = Budget.whos(Books.lines.toList(), Money.payments.toList())
        var typing by rememberSaveable {
            mutableStateOf(value.isNotEmpty() && value !in known)
        }
        Column {
            Words("Belongs to", 13, K.Soft)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                Modifier,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KueSettings.SubChip("Shared", value.isEmpty() && !typing, K.look) {
                    typing = false
                    onChange("")
                }
                for (w in known) KueSettings.SubChip(w, value == w && !typing, K.look) {
                    typing = false
                    onChange(w)
                }
                KueSettings.SubChip("+ Someone or somewhere", typing, K.look) {
                    typing = true
                    onChange("")
                }
            }
            if (typing) {
                Spacer(Modifier.height(8.dp))
                Bits.Field("A person or a property", value, "Sam, or Flat 2") { onChange(it.take(30)) }
            }
            Words("Gives the budget a column each, like a sheet.", 12, K.Soft)
        }
    }

    /** A password, shown as dots, with an eye to show what was typed. */
    @Composable
    fun Password(label: String, value: String, onChange: (String) -> Unit) {
        var shown by rememberSaveable { mutableStateOf(false) }
        Column {
            Words(label, 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            Row(Modifier.field(K.look, KueSettings.FIELD_EYE), verticalAlignment = Alignment.CenterVertically) {
                KueUpdate.Typing(value)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.weight(1f),
                )
                KueSettings.Eye(shown, K.look) { shown = !shown }
            }
        }
    }

    /** A line through [points] (oldest first), scaled between [low] and [high]. */
    @Composable
    fun Chart(points: List<Long>, low: Long, high: Long, colour: Color = K.KueBlue, modifier: Modifier = Modifier) {
        if (points.size < 2) return
        Canvas(modifier.fillMaxWidth().height(90.dp).padding(vertical = 6.dp)) {
            val span = (high - low).coerceAtLeast(1).toFloat()
            fun at(i: Int) =
                Offset(size.width * i / (points.size - 1), size.height - size.height * ((points[i] - low) / span))
            val path =
                Path().apply {
                    moveTo(at(0).x, at(0).y)
                    for (i in 1 until points.size) lineTo(at(i).x, at(i).y)
                }
            drawLine(K.Raised, Offset(0f, size.height), Offset(size.width, size.height), 2f)
            drawPath(path, colour, style = Stroke(width = 5f, cap = StrokeCap.Round))
            drawCircle(colour, 8f, at(points.size - 1))
        }
    }

    /** Opens a web page in the phone's browser. */
    fun open(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Money.told = "No browser to open it." }
    }

    /** Typed money as pence, for fields that may be left empty. */
    fun typed(pence: Long): String = if (pence == 0L) "" else "%.2f".format(Locale.UK, pence / 100.0)
}
