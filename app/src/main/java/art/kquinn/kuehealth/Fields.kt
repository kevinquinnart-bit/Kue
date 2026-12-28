// v2026.12.28
package art.kquinn.kuehealth

// Typed fields, dates and rows, the same as KueMoney's and KueCar's.

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuehealth.KueSettings.field
import java.time.LocalDate
import java.time.LocalTime

object Fields {
    val Warn: Color
        get() = KueSettings.Warn

    val Good: Color
        get() = KueSettings.Good

    val Wrong: Color
        get() = KueSettings.Bad

    /** A typed field with its name above and an edge round it. */
    @Composable
    fun Field(
        label: String,
        value: String,
        example: String = "",
        number: Boolean = false,
        modifier: Modifier = Modifier,
        keys: KeyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
        onChange: (String) -> Unit,
    ) {
        val focus = LocalFocusManager.current
        Column(modifier) {
            Words(label, 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.field(K.look)) {
                if (value.isEmpty() && example.isNotEmpty()) Words(example, 15, K.Soft.copy(alpha = 0.55f))
                KueUpdate.Typing(value)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions =
                        KeyboardOptions(
                            imeAction = ImeAction.Done,
                            keyboardType = keys,
                            capitalization =
                                if (keys == KeyboardType.Text) KeyboardCapitalization.Sentences
                                else KeyboardCapitalization.None,
                        ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
            }
        }
    }

    /** A password: dots, nothing learnt by the keyboard, and an eye to show what was typed. */
    @Composable
    fun Secret(label: String, value: String, onDone: () -> Unit, seen: Boolean = false, onChange: (String) -> Unit) {
        var shown by rememberSaveable { mutableStateOf(seen) }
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
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = KeyboardType.Password),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
            )
            KueSettings.Eye(shown, K.look) { shown = !shown }
        }
    }

    /** A date or time as words that open Android's own picker. */
    @Composable
    fun Pick(
        label: String,
        shown: String,
        icon: String,
        modifier: Modifier = Modifier,
        onClear: (() -> Unit)? = null,
        onClick: () -> Unit,
    ) {
        Column(modifier) {
            Words(label, 13, K.Soft)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClickLabel = "Choose $label", onClick = onClick),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(icon, 20.dp, K.KueBlue)
                    Spacer(Modifier.width(10.dp))
                    Words(shown, 15, K.KueBlue)
                }
                if (onClear != null) KueSettings.CloseButton(K.look, "Clear $label", 40.dp, onClear)
            }
        }
    }

    fun pickDate(context: Context, day: String, onPick: (String) -> Unit) {
        val d = runCatching { LocalDate.parse(day) }.getOrNull() ?: LocalDate.now()
        @Suppress("DEPRECATION")
        DatePickerDialog(
                context,
                KueSettings.dialogs,
                { _, y, m, dd -> onPick(LocalDate.of(y, m + 1, dd).toString()) },
                d.year,
                d.monthValue - 1,
                d.dayOfMonth,
            )
            .show()
    }

    fun pickTime(context: Context, time: String, onPick: (String) -> Unit) {
        val t = runCatching { LocalTime.parse(time) }.getOrNull() ?: LocalTime.of(9, 0)
        @Suppress("DEPRECATION")
        TimePickerDialog(
                context,
                KueSettings.dialogs,
                { _, h, m -> onPick("%02d:%02d".format(h, m)) },
                t.hour,
                t.minute,
                false,
            )
            .show()
    }

    /** Short choices side by side. */
    @Composable
    fun Chips(options: List<String>, picked: String, onPick: (String) -> Unit) {
        FlowRow(
            Modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (o in options) KueSettings.SubChip(o, o == picked, K.look) { onPick(o) }
        }
    }

    /**
     * A row that opens something: a drawn icon, its name and a line under it, and an amount at the end. No box round
     * it.
     */
    @Composable
    fun OpenRow(
        icon: String,
        name: String,
        line: String = "",
        end: String = "",
        colour: Color = K.KueBlue,
        lineColour: Color = K.Soft,
        endSmall: String = "",
        onClick: () -> Unit,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 58.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = name, onClick = onClick)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 24.dp, colour)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Words(name, 15, bold = true)
                if (line.isNotEmpty()) Words(line, 12, lineColour)
            }
            if (end.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Words(end, 17, bold = true)
                    if (endSmall.isNotEmpty()) Words(endSmall, 12, K.Soft)
                }
            }
            Spacer(Modifier.width(6.dp))
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft)
        }
    }

    /** Remove, asked once more in its own place. */
    @Composable
    fun Remove(what: String, onRemove: () -> Unit) {
        var sure by rememberSaveable { mutableStateOf(false) }
        if (!sure) Button("Remove", icon = KueSettings.Icons.BIN) { sure = true }
        else {
            Words("Remove $what for good?", 15)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Remove it", main = true, onClick = onRemove)
                Button("Not now") { sure = false }
            }
        }
    }

    @Composable
    fun Head(text: String, first: Boolean = false) {
        KueSettings.GroupLabel(text, K.look, Modifier.padding(top = if (first) 0.dp else 20.dp, bottom = 6.dp))
    }
}
