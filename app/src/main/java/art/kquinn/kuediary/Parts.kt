// v2026.12.27
package art.kquinn.kuediary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuediary.KueSettings.surface
import java.time.LocalDate

object Parts {
    /** One box of a page, as the month and the add page have. */
    @Composable
    fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier.fillMaxWidth().surface(K.look, shape).padding(horizontal = 14.dp, vertical = 6.dp),
            content = content,
        )
    }

    /** The thin line between things in a box. */
    @Composable fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(K.Soft.copy(alpha = 0.18f)))

    /** The day showing, the same one on every page: arrows or a swipe for the day before and after, a tap for today. */
    @Composable
    fun DayBar() {
        val day = Diary.picked
        val swipe = with(LocalDensity.current) { 48.dp.toPx() }
        Row(
            Modifier.fillMaxWidth().pointerInput(day) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        if (dx < -swipe) Diary.show(day.plusDays(1)) else if (dx > swipe) Diary.show(day.minusDays(1))
                    },
                ) { change, amount ->
                    change.consume()
                    dx += amount
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(KueSettings.Icons.BACK, "Day before") { Diary.show(day.minusDays(1)) }
            // One line whatever the day: a long one is a little smaller.
            BasicText(
                Say.longDay(day) + if (day.year != LocalDate.now().year) " " + day.year else "",
                style =
                    TextStyle(
                        color = K.Ink,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    ),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 15.sp, stepSize = 0.5.sp),
                modifier =
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Today") { Diary.show(LocalDate.now()) }
                        .padding(vertical = 8.dp),
            )
            IconButton(KueSettings.Icons.CHEVRON, "Day after") { Diary.show(day.plusDays(1)) }
        }
    }

    /** Somewhere to write, as tall as what is in it and at least [lines] lines. */
    @Composable
    fun Writing(
        value: String,
        hint: String,
        modifier: Modifier = Modifier,
        lines: Int = 1,
        onChange: (String) -> Unit,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            minLines = lines,
            modifier = modifier.fillMaxWidth(),
            textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, lineHeight = 24.sp, fontFamily = K.Poppins),
            cursorBrush = SolidColor(K.Accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 10.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    if (value.isEmpty()) Words(hint, 15, K.Soft)
                    inner()
                }
            },
        )
    }

    /**
     * Ruled lines to write on, in the person's own hand: at least [lines] of them, and as many as the words need.
     * [soon]: what is being said, before it has been settled on.
     */
    @Composable
    fun Ruled(
        value: String,
        hint: String,
        modifier: Modifier = Modifier,
        lines: Int = 1,
        soon: String = "",
        onChange: (String) -> Unit,
    ) {
        val style = Book.written
        val feint = K.Feint
        val gap = with(LocalDensity.current) { Book.LINE.toPx() }
        // Where each line of the words stands, so that they sit on the ruling and not across it.
        var feet by remember { mutableStateOf(listOf(gap * 0.72f)) }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            minLines = lines,
            modifier = modifier.fillMaxWidth(),
            textStyle = style,
            cursorBrush = SolidColor(K.Accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            onTextLayout = { t -> feet = (0 until t.lineCount).map { t.getLineBaseline(it) } },
            decorationBox = { inner ->
                Column(
                    Modifier.fillMaxWidth().drawBehind {
                        val under = 5.dp.toPx()
                        fun rule(y: Float) = drawLine(feint, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                        for (y in feet) rule(y + under)
                        var y = feet.last() + under + gap
                        while (y < size.height + 1f) {
                            rule(y)
                            y += gap
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.TopStart) {
                        if (value.isEmpty() && soon.isEmpty() && hint.isNotEmpty())
                            Text(hint, style = style.copy(color = K.Soft, fontFamily = Book.Printed, fontSize = 17.sp))
                        if (value.isEmpty() && soon.isNotEmpty()) Text(soon, style = style.copy(color = K.Soft))
                        inner()
                    }
                    if (value.isNotEmpty() && soon.isNotEmpty()) Text(soon, style = style.copy(color = K.Soft))
                }
            },
        )
    }

    /** The first few words of [text], whole words only. */
    fun few(text: String, most: Int = 140): String =
        if (text.length <= most) text else text.take(most).substringBeforeLast(' ')
}
