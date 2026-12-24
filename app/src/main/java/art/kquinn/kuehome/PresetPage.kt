// v2026.12.24
package art.kquinn.kuehome

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuehome.KueSettings.field

/** One preset: put it on now, which lights, its own on and off times, its name. */
object PresetPage {
    /** The preset's look as a round dot: its colour or white, or the sparkle for an effect. */
    @Composable
    fun Dot(p: Preset, size: Dp = 30.dp) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            when (p.show) {
                Show.EFFECT -> KueSettings.Icon(HomeIcons.SPARKLE, size - 4.dp, K.Accent)
                Show.WHITE ->
                    Colours.white(p.warmth).let { (r, g, b) ->
                        Box(
                            Modifier.size(size)
                                .clip(CircleShape)
                                .background(Color(r, g, b))
                                .border(1.dp, K.Edge, CircleShape)
                        )
                    }
                Show.COLOUR ->
                    Box(
                        Modifier.size(size)
                            .clip(CircleShape)
                            .background(Color(p.colour or (0xFF shl 24)))
                            .border(1.dp, K.Edge, CircleShape)
                    )
            }
        }
    }

    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val p = Lights.preset(id)
        if (p == null) {
            LaunchedEffect(Unit) { onBack() }
            return
        }
        Column(Modifier.fillMaxSize()) {
            Title(p.name, onBack, form = true) { Button("Put on", main = true) { Lights.applyPreset(context, p) } }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(p, 34.dp)
                    Spacer(Modifier.width(14.dp))
                    Words(
                        Lights.lookName(p.show, p.colour, p.warmth, p.effect) +
                            if (p.show == Show.EFFECT) " · speed " + p.speed + "%" else " · " + p.brightness + "%",
                        15,
                    )
                }

                KueSettings.GroupLabel("Every day", K.look, Modifier.padding(top = 10.dp))
                LightPage.TimeRow(
                    "On at",
                    p.onAt,
                    onPick = { m -> Lights.changePreset(context, id) { it.copy(onAt = m) } },
                    onClear = { Lights.changePreset(context, id) { it.copy(onAt = -1) } },
                )
                LightPage.TimeRow(
                    "Off at",
                    p.offAt,
                    onPick = { m -> Lights.changePreset(context, id) { it.copy(offAt = m) } },
                    onClear = { Lights.changePreset(context, id) { it.copy(offAt = -1) } },
                )
                if (p.onAt >= 0 || p.offAt >= 0)
                    LightPage.DaysRow(p.days) { d -> Lights.changePreset(context, id) { it.copy(days = d) } }
                LightPage.ExactNote()

                KueSettings.GroupLabel("Lights", K.look, Modifier.padding(top = 10.dp))
                KueSettings.Toggle("All lights", "Including any found later.", p.lights.isEmpty(), K.look) { all ->
                    Lights.changePreset(context, id) {
                        it.copy(lights = if (all) emptyList() else Lights.list.map { l -> l.address })
                    }
                }
                if (p.lights.isNotEmpty())
                    for (l in Lights.list) {
                        val chosen = l.address in p.lights
                        KueSettings.Toggle(l.name, "", chosen, K.look) { on ->
                            Lights.changePreset(context, id) {
                                val next = if (on) it.lights + l.address else it.lights - l.address
                                // None chosen means every light again.
                                it.copy(lights = next.distinct())
                            }
                        }
                    }

                KueSettings.GroupLabel("This preset", K.look, Modifier.padding(top = 10.dp))
                Name(p)
                Words("New look? Set a light, then Save as preset.", 13, K.Soft)
                Button("Delete this preset", icon = KueSettings.Icons.BIN) {
                    Lights.deletePreset(context, id)
                    Lights.told = p.name + " deleted."
                    onBack()
                }
            }
        }
    }

    @Composable
    private fun Name(p: Preset) {
        val context = LocalContext.current
        var text by remember(p.id) { mutableStateOf(p.name) }
        val focus = LocalFocusManager.current
        Column {
            Words("Name", 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = text,
                onValueChange = { v ->
                    text = v.take(40)
                    if (text.isNotBlank()) Lights.changePreset(context, p.id) { it.copy(name = text.trim()) }
                },
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.field(K.look),
            )
        }
    }
}
