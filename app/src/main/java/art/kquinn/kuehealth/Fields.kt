package art.kquinn.kuehealth

// v1 (18 December 2026): typed fields, dates and rows, the same as KueMoney's and KueCar's.

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime

object Fields {
    val Warn = Color(0xFFFFA62B)
    val Good = Color(0xFF3DDC97)
    val Wrong = Color(0xFFE5534B)

    /** A typed field with its name above and an edge round it. */
    @Composable
    fun Field(label: String, value: String, example: String = "", number: Boolean = false, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
        val focus = LocalFocusManager.current
        Column(modifier) {
            Words(label, 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().border(1.dp, K.Edge, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 14.dp)) {
                if (value.isEmpty() && example.isNotEmpty()) Words(example, 16, K.Soft.copy(alpha = 0.55f))
                BasicTextField(
                    value = value, onValueChange = onChange, singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, capitalization = KeyboardCapitalization.Sentences),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
            }
        }
    }

    /** A date or time as words that open Android's own picker. */
    @Composable
    fun Pick(label: String, shown: String, icon: String, modifier: Modifier = Modifier, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
        Column(modifier) {
            Words(label, 13, K.Soft)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Choose $label", onClick = onClick),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(icon, 20.dp, K.KueBlue)
                    Spacer(Modifier.width(10.dp))
                    Words(shown, 16, K.KueBlue)
                }
                if (onClear != null) KueSettings.CloseButton(K.look, "Clear $label", 40.dp, onClear)
            }
        }
    }

    fun pickDate(context: android.content.Context, day: String, onPick: (String) -> Unit) {
        val d = runCatching { LocalDate.parse(day) }.getOrNull() ?: LocalDate.now()
        @Suppress("DEPRECATION")
        DatePickerDialog(context, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK, { _, y, m, dd -> onPick(LocalDate.of(y, m + 1, dd).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    fun pickTime(context: android.content.Context, time: String, onPick: (String) -> Unit) {
        val t = runCatching { LocalTime.parse(time) }.getOrNull() ?: LocalTime.of(9, 0)
        @Suppress("DEPRECATION")
        TimePickerDialog(context, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK, { _, h, m -> onPick("%02d:%02d".format(h, m)) }, t.hour, t.minute, false).show()
    }

    /** Short choices side by side. */
    @Composable
    fun Chips(options: List<String>, picked: String, onPick: (String) -> Unit) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (o in options) KueSettings.SubChip(o, o == picked, K.look) { onPick(o) }
        }
    }

    /** A row that opens something: a drawn icon, its name and a line under it, and an amount at the end. No box round it. */
    @Composable
    fun OpenRow(icon: String, name: String, line: String = "", end: String = "", colour: Color = K.KueBlue, lineColour: Color = K.Soft, endSmall: String = "", onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = name, onClick = onClick).padding(horizontal = 4.dp, vertical = 7.dp),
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
                    Words(end, 18, bold = true)
                    if (endSmall.isNotEmpty()) Words(endSmall, 11, K.Soft)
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
            Words("Remove $what for good?", 14)
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Button("Remove it", main = true, onClick = onRemove)
                Button("Not now") { sure = false }
            }
        }
    }

    @Composable
    fun Head(text: String) { KueSettings.GroupLabel(text, K.look, Modifier.padding(top = 20.dp, bottom = 6.dp)) }
}
