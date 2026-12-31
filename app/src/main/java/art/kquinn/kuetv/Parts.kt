// v2026.12.31
package art.kquinn.kuetv

import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * One row that takes focus and OK: yellow while focused, a pale bar while it is the chosen one. On a phone a row that
 * is a button is drawn as one, so it reads as something to tap.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun FocusRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chosen: Boolean = false,
    onFocus: () -> Unit = {},
    onHold: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    look: Look = Look.ROW,
    /** A second, smaller line under the first: what is on a channel, say. */
    below: String? = null,
    textSize: TextUnit = Sizes.ROW,
    /** The room above and below the words. The side menu uses less, so all of it fits on the screen. */
    padV: Dp = 12.dp,
    /** In the narrow list of categories the words have a little more of the row. */
    narrow: Boolean = false,
    /** The channel playing now: edged and named in yellow, so it stands out in its list. */
    playing: Boolean = false,
    /** One of KueTV's own drawn pictures in front of the words, in place of an emoji. */
    icon: Glyph? = null,
    /** A drawn Kue icon by its lines (KueSettings.Icons), for the settings groups and profile pictures. */
    drawn: String? = null,
    /** A Kue app's logo in front of the words. */
    logo: Int? = null,
    /** Settings, as in KueSounds and KueVault: the drawn icon sits in a rounded box of its own. */
    boxed: Boolean = false,
    /** An arrow at the end of the row: pointing right (false) for something that opens, down (true) when it is open. */
    arrow: Boolean? = null,
    /** The words in bold whatever the row's state: a settings group's or section's name. */
    bold: Boolean = false,
    /** The row's own background in place of the usual one, while the remote isn't on it: a section's raised box. */
    fill: Color? = null,
    /** On or off, drawn as a switch at the end, as in KueSounds. */
    switch: Boolean? = null,
    /** The setting's current value, at the end of the row in the accent colour: "Record on … Cloud". */
    value: String? = null,
    /** How far through what is on now is, 0 to 1, as a line under the words. */
    bar: Float? = null,
    /** Whose version of a channel it is ("IRE"), after its name. Never cut, however long the name. */
    tag: String = "",
    /** Who took the photo in front of the words, on a small line of its own that is always there in full. */
    credit: String? = null,
) {
    if (LocalSettingLines.current && look == Look.OTHER && leading == null) {
        SettingLine(text, onClick, modifier, onFocus, onHold, below, drawn, logo, icon, switch, value, arrow, bold)
        return
    }
    var focused by remember { mutableStateOf(false) }
    // A sign at the start of the words (a tick, a star, a dot) stands before them, drawn.
    val (mark, words) = Signs.lead(text)
    // In Settings every row has a drawn icon of its own, unless it shows a picture already.
    val lines =
        drawn
            ?: mark?.lines
            ?: if (LocalSettingIcons.current && icon == null && logo == null && leading == null)
                SettingIcons.forLabel(words)
            else null
    val phoneRow = LocalPhone.current
    val button = if (phoneRow) look else Look.ROW
    // A button or a setting shows all its words, on more lines where it needs them. A row in a long list on the TV
    // keeps to one, so the list stays even: it is cut short with "…", and scrolls along while the remote is on it.
    val wraps = phoneRow || look != Look.ROW
    val along =
        if (focused && !wraps) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_200)
        else Modifier
    val end = if (focused && !wraps) TextOverflow.Clip else TextOverflow.Ellipsis
    val card = LocalRowCards.current && fill == null
    Row(
        modifier
            .fillMaxWidth()
            .then(if (card) Modifier.padding(vertical = 2.dp) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .focusRing(focused)
            .then(if (playing && !focused) Modifier.border(2.dp, Accent, RoundedCornerShape(12.dp)) else Modifier)
            .background(
                when {
                    focused || button == Look.MAIN -> Accent
                    fill != null -> fill
                    chosen -> LocalTone.current.chosen
                    playing -> Accent.copy(alpha = 0.16f)
                    button == Look.OTHER || card -> Panel.copy(alpha = Panel.alpha * 0.82f)
                    else -> Color.Transparent
                }
            )
            .onFocusChanged {
                val now = it.isFocused
                if (now && !focused) onFocus()
                focused = now
            }
            .press(onClick, onHold)
            .padding(horizontal = if (narrow) 12.dp else 16.dp, vertical = padV),
        verticalAlignment = Alignment.CenterVertically,
        // Only the main yellow button is centred; every other row lines up on the left, so a list of them is even.
        horizontalArrangement =
            if (button == Look.MAIN) Arrangement.Center else Arrangement.spacedBy(if (narrow) 10.dp else 14.dp),
    ) {
        leading?.invoke()
        if (logo != null) AppLogo(logo, if (phoneRow) 42.dp else 46.dp)
        if (icon != null)
            KueIcon(
                icon,
                if (focused || button == Look.MAIN) Color.Black else if (playing) Accent else AccentInk,
                Modifier.size((textSize.value * 1.2f).dp),
            )
        val iconInk = if (focused || button == Look.MAIN) Color.Black else if (playing) Accent else AccentInk
        if (lines != null && boxed) {
            Box(
                Modifier.size(if (phoneRow) 42.dp else 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (focused) Color.Black.copy(alpha = 0.12f) else Looks.faint),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(lines, if (phoneRow) 24.dp else 26.dp, iconInk, 1.8f)
            }
        } else if (lines != null)
            KueSettings.Icon(
                lines,
                (textSize.value * 1.25f).dp,
                iconInk,
                2f,
                filled = drawn == null && mark?.filled == true,
            )
        Column(if (arrow != null || switch != null || value != null) Modifier.weight(1f) else Modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    words,
                    color = if (focused || button == Look.MAIN) Color.Black else if (playing) Accent else Ink,
                    fontSize = textSize,
                    fontWeight =
                        if (bold || focused || chosen || playing || button == Look.MAIN) FontWeight.Bold
                        else FontWeight.Normal,
                    maxLines = if (wraps) 4 else 1,
                    overflow = end,
                    modifier = Modifier.weight(1f, fill = false).then(along),
                )
                PlaceTag(tag, focused, 14.sp, Modifier.padding(start = 10.dp))
            }
            if (below != null) {
                Text(
                    // Dark on yellow, light on dark: the main button is yellow even when the remote isn't on it.
                    below,
                    color = if (focused || button == Look.MAIN) SoftOnYellow else Soft,
                    fontSize = Sizes.SUB,
                    maxLines = if (wraps) 4 else 1,
                    overflow = end,
                    modifier = along,
                )
            }
            if (credit != null)
                androidx.compose.material3.Text(
                    credit,
                    color = if (focused || button == Look.MAIN) SoftOnYellow else Soft,
                    fontSize = Sizes.here(12.sp),
                )
            if (bar != null)
                Box(
                    Modifier.padding(top = 6.dp)
                        .fillMaxWidth(0.7f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (focused) Color.Black.copy(alpha = 0.2f) else Looks.faint)
                ) {
                    Box(
                        Modifier.fillMaxWidth(bar.coerceIn(0.02f, 1f))
                            .fillMaxHeight()
                            .background(
                                if (focused) Brush.linearGradient(listOf(Color.Black, Color.Black))
                                else LocalTone.current.mark
                            )
                    )
                }
        }
        if (value != null)
            Text(
                value,
                color = if (focused || button == Look.MAIN) Color.Black else Accent,
                fontSize = textSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        if (switch != null) OnOff(switch, focused)
        if (arrow != null) {
            val turn by
                animateFloatAsState(
                    if (arrow) 90f else 0f,
                    tween(KueMotion.FOLD),
                    label = "arrow",
                )
            Box(Modifier.graphicsLayer { rotationZ = turn }) {
                KueSettings.Icon(
                    KueSettings.Icons.CHEVRON,
                    if (phoneRow) 18.dp else 20.dp,
                    if (focused || button == Look.MAIN) Color.Black else Soft,
                    2.2f,
                )
            }
        }
    }
}

/** Whose version of a channel it is, "IRE" or "UK", in a small box of its own; nothing when there is only one. */
@Composable
internal fun PlaceTag(place: String, focused: Boolean, size: TextUnit, modifier: Modifier = Modifier) {
    if (place.isEmpty()) return
    Text(
        place,
        color = if (focused) Accent else AccentInk,
        fontSize = size,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        modifier =
            modifier
                .background(if (focused) Color.Black else Accent.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** A setting's value longer than this goes under its name; a shorter one sits at the end of the line. */
private const val BESIDE = 14

/**
 * A setting, as a line of its section's box: its name, what there is to say about it underneath, and at the end its
 * switch, how it is set, or an arrow where pressing it opens or does something. Every line has them in the same place,
 * so the eye runs straight down. Nothing is cut short: long words take the lines they need.
 */
@Composable
private fun SettingLine(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    onFocus: () -> Unit,
    onHold: (() -> Unit)?,
    below: String?,
    drawn: String?,
    logo: Int?,
    icon: Glyph?,
    switch: Boolean?,
    value: String?,
    arrow: Boolean?,
    bold: Boolean,
) {
    var focused by remember { mutableStateOf(false) }
    val phone = LocalPhone.current
    val (mark, words) = Signs.lead(text)
    val lines = drawn ?: mark?.lines
    val shape = RoundedCornerShape(12.dp)
    val sign = if (focused) Color.Black else LocalTone.current.ink
    val set = value?.let { UiLang.tr(it).replaceFirstChar(Char::uppercaseChar) }?.takeIf { it.isNotBlank() }
    val atEnd = set?.takeIf { it.length <= BESIDE }
    val small = if (phone) 15.sp else 16.sp
    Row(
        Modifier.asLine()
            .then(modifier)
            .fillMaxWidth()
            .heightIn(min = if (phone) 50.dp else 44.dp)
            .clip(shape)
            .focusRing(focused, shape)
            .background(if (focused) Accent else Color.Transparent)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .press(onClick, onHold)
            .padding(horizontal = LINE_IN, vertical = if (phone) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (logo != null) AppLogo(logo, 32.dp)
        else if (icon != null) KueIcon(icon, sign, Modifier.size(22.dp))
        else if (lines != null) KueSettings.Icon(lines, 22.dp, sign, 2f, filled = drawn == null && mark?.filled == true)
        Column(Modifier.weight(1f)) {
            Text(
                words,
                color = if (focused) Color.Black else Ink,
                fontSize = if (phone) 17.sp else 18.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                lineHeight = 1.25.em,
            )
            if (set != null && atEnd == null)
                Text(set, color = if (focused) Color.Black else AccentInk, fontSize = small, lineHeight = 1.25.em)
            if (!below.isNullOrBlank())
                Text(below, color = if (focused) SoftOnYellow else Soft, fontSize = small, lineHeight = 1.25.em)
        }
        if (switch != null) OnOff(switch, focused)
        else if (atEnd != null)
            Text(
                atEnd,
                color = if (focused) Color.Black else AccentInk,
                fontSize = if (phone) 17.sp else 18.sp,
                fontWeight = FontWeight.Bold,
            )
        // An arrow for what opens or does something; none on what is only chosen from, or already the one in use.
        else if (arrow != null || (set == null && onHold == null && mark?.filled != true)) {
            val turn by animateFloatAsState(if (arrow == true) 90f else 0f, tween(KueMotion.FOLD), label = "arrow")
            Box(Modifier.graphicsLayer { rotationZ = turn }) {
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, if (focused) Color.Black else Soft, 2.2f)
            }
        }
    }
}

/** A job done from the top of a page: a small box with its picture beside its name. Laid out by [TileFlow]. */
@Composable
internal fun ToolTile(name: String, line: String, icon: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val phone = LocalPhone.current
    val tone = LocalTone.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.asTile()
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Brush.linearGradient(listOf(Accent, Accent)) else tone.fill)
            .then(if (focused) Modifier else Modifier.border(1.dp, tone.edge, shape))
            .focusRing(focused, shape)
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, null)
            .padding(horizontal = if (phone) 10.dp else 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 14.dp),
    ) {
        KueSettings.Icon(icon, if (phone) 20.dp else 26.dp, if (focused) Color.Black else tone.sign, 2f)
        Column(Modifier.weight(1f)) {
            Text(
                name,
                color = if (focused) Color.Black else tone.words,
                fontSize = if (phone) 15.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 1.25.em,
            )
            Text(
                line,
                color = if (focused) SoftOnYellow else tone.words.copy(alpha = 0.86f),
                fontSize = if (phone) 13.sp else 16.sp,
                lineHeight = 1.25.em,
            )
        }
    }
}

/**
 * A subject on the first page of Settings: a box with its picture, its name and how it is set now, in as many lines as
 * they need.
 */
@Composable
internal fun SubjectTile(
    name: String,
    icon: String,
    line: String,
    tone: Tone,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val phone = LocalPhone.current
    val shape = RoundedCornerShape(16.dp)
    val called: @Composable (Modifier) -> Unit = {
        Text(
            UiLang.tr(name),
            color = tone.words,
            fontSize = if (phone) 17.sp else 18.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 1.25.em,
            modifier = it,
        )
    }
    Column(
        with(KueMotion) { modifier.lifts(focused) }
            .clip(shape)
            .background(tone.fill)
            .then(if (focused) Modifier.border(4.dp, Accent, shape) else Modifier.border(1.dp, tone.edge, shape))
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, null)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        // The pictures of a row of boxes line up on the phone, however many lines the words under them take.
        verticalArrangement = if (phone) Arrangement.Top else Arrangement.Center,
    ) {
        // A TV's boxes are wide and low, with the picture beside the name; a phone's are narrow, so it sits above.
        if (phone) {
            KueSettings.Icon(icon, 26.dp, tone.sign, 2f)
            called(Modifier.padding(top = 8.dp))
        } else
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.Icon(icon, 24.dp, tone.sign, 2f)
                called(Modifier.weight(1f))
            }
        if (line.isNotBlank())
            Text(
                line,
                color = tone.words.copy(alpha = 0.86f),
                fontSize = if (phone) 15.sp else 16.sp,
                lineHeight = 1.25.em,
                modifier = Modifier.padding(top = 2.dp),
            )
    }
}

/** Two to four choices side by side, all the same width, the chosen one filled, as in KueSounds. */
@Composable
internal fun ChoiceRow(label: String, options: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    val phone = LocalPhone.current
    Column(
        Modifier.asLine().fillMaxWidth().padding(horizontal = LINE_IN, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(UiLang.tr(label), color = Ink, fontSize = if (phone) 17.sp else 18.sp)
        // ▲ or ▼ into the row lands on the one chosen, not on whichever is nearest.
        val chosenSpot = remember { FocusRequester() }
        Row(
            Modifier.fillMaxWidth()
                .height(IntrinsicSize.Min)
                .focusProperties {
                    onEnter = {
                        if (
                            requestedFocusDirection != FocusDirection.Left &&
                                requestedFocusDirection != FocusDirection.Right
                        )
                            chosenSpot.take()
                    }
                }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEachIndexed { i, o ->
                var focused by remember { mutableStateOf(false) }
                val on = i == chosen
                Box(
                    Modifier.weight(1f)
                        .then(if (on) Modifier.focusRequester(chosenSpot) else Modifier)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .focusRing(focused, RoundedCornerShape(12.dp))
                        .then(
                            if (!focused && !on) Modifier.border(1.dp, Looks.faint2, RoundedCornerShape(12.dp))
                            else Modifier
                        )
                        .background(
                            if (focused) Brush.linearGradient(listOf(Accent, Accent))
                            else if (on) LocalTone.current.pick
                            else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .onFocusChanged { focused = it.isFocused }
                        .clickable { onPick(i) }
                        .padding(horizontal = 6.dp, vertical = if (phone) 10.dp else 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        UiLang.tr(o),
                        color = if (focused) Color.Black else if (on) LocalTone.current.pickInk else Soft,
                        fontSize = if (phone) 15.sp else 16.sp,
                        fontWeight = if (focused || on) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** A switch, as KueSounds draws one: a pill, its knob to the right and filled when on. */
@Composable
private fun OnOff(on: Boolean, focused: Boolean) {
    val phone = LocalPhone.current
    val w = if (phone) 46.dp else 52.dp
    val h = if (phone) 26.dp else 30.dp
    val at by
        animateDpAsState(
            if (on) w - h else 0.dp,
            tween(KueMotion.SWITCH, easing = KueMotion.settle),
            label = "switch",
        )
    val track =
        when {
            focused -> if (on) Color.Black else Color.Black.copy(alpha = 0.25f)
            on -> Accent
            else -> Looks.faint2
        }
    val knob = if (focused && on) Accent else if (on) Color.Black else Ink
    Box(Modifier.size(w, h).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.offset(x = at).padding(4.dp).size(h - 6.dp).clip(RoundedCornerShape(50)).background(knob))
    }
}

/**
 * Holding OK for half a second does [onHold] once, and the release that follows is swallowed so it does not also count
 * as a press.
 */
@Composable
private fun Modifier.holdOk(onHold: (() -> Unit)?): Modifier {
    if (onHold == null) return this
    val held = remember { booleanArrayOf(false) }
    return this.onPreviewKeyEvent { e ->
        if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter)
            return@onPreviewKeyEvent false
        val native = e.nativeKeyEvent
        when {
            e.type == KeyEventType.KeyDown && native.repeatCount == 0 -> {
                held[0] = false
                false
            }
            e.type == KeyEventType.KeyDown && !held[0] && native.eventTime - native.downTime >= 500 -> {
                held[0] = true
                onHold()
                true
            }
            e.type == KeyEventType.KeyDown && held[0] -> true
            e.type == KeyEventType.KeyUp && held[0] -> {
                held[0] = false
                true
            }
            else -> false
        }
    }
}

/** OK or a tap does [onClick]. Holding OK on a TV, or pressing and holding on a phone, does [onHold]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.press(
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    touch: MutableInteractionSource? = null,
): Modifier {
    val ripple = LocalIndication.current
    return if (LocalPhone.current && onHold != null) {
        if (touch != null)
            this.combinedClickable(
                interactionSource = touch,
                indication = ripple,
                onClick = onClick,
                onLongClick = onHold,
            )
        else this.combinedClickable(onClick = onClick, onLongClick = onHold)
    } else if (touch != null)
        this.holdOk(onHold).clickable(interactionSource = touch, indication = ripple, onClick = onClick)
    else this.holdOk(onHold).clickable(onClick = onClick)
}

/** A pill to tap, for the phone's menu and category strips: yellow while it is the chosen one. */
@Composable
internal fun Chip(
    text: String,
    chosen: Boolean,
    onHold: (() -> Unit)? = null,
    icon: Glyph? = null,
    section: Section? = null,
    onClick: () -> Unit,
) {
    val phone = LocalPhone.current
    Row(
        Modifier.clip(RoundedCornerShape(24.dp))
            .background(
                if (chosen)
                    (if (section != null) Tones.section(section.label).pick
                    else Brush.linearGradient(listOf(Accent, Accent)))
                else Brush.linearGradient(listOf(Panel, Panel))
            )
            .then(
                if (onHold != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onHold)
                else Modifier.clickable(onClick = onClick)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // KueTV's own drawn picture in front, where the pill has one.
        if (icon != null) {
            KueIcon(icon, if (chosen) Color.Black else AccentInk, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        } else if (section != null) {
            SectionIcon(
                section,
                if (chosen) Tones.section(section.label).pickInk else Tones.section(section.label).ink,
                Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            color = if (chosen) (if (section != null) Tones.section(section.label).pickInk else Color.Black) else Ink,
            fontSize = if (phone) 15.sp else 18.sp,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/**
 * Where a section's screen goes. On a TV it sits to the right of the menu, categories beside the list. On a phone it
 * sits under the menu strip, categories in a strip above the list.
 */
internal class Pane(private val row: RowScope?, private val column: ColumnScope?, private val section: Section) {
    /** Takes all the room that is left, and fades in as the section is opened. */
    @Composable
    fun fill(): Modifier =
        with(KueMotion) {
            when {
                row != null -> with(row) { Modifier.weight(1f).fillMaxHeight() }
                column != null -> with(column) { Modifier.weight(1f).fillMaxWidth() }
                else -> Modifier
            }.fadesIn(section)
        }
}

@Composable
internal fun Heading(text: String) {
    // A bar of the part's own colour, then the name in bold, as KueSounds heads its lists.
    Row(
        Modifier.padding(start = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier.size(width = 5.dp, height = 20.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(LocalTone.current.mark)
        )
        val whole = UiLang.tr(text)
        val cut = if (whole.length > 26) whole.indexOf(" · ") else -1
        val small = Sizes.here(14.sp)
        androidx.compose.material3.Text(
            buildAnnotatedString {
                append(if (cut < 0) whole else whole.substring(0, cut))
                if (cut >= 0) {
                    pushStyle(
                        SpanStyle(
                            color = Soft,
                            fontSize = small,
                            fontWeight = FontWeight.Normal,
                        )
                    )
                    append(whole.substring(cut))
                    pop()
                }
            },
            color = Ink,
            fontSize = Sizes.here(18.sp),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LoadingScreen(onReport: () -> Unit) {
    DisposableEffect(Unit) {
        LoadStep.onScreen = true
        onDispose { LoadStep.onScreen = false }
    }
    // A count of the seconds spent on the present step, and after 45 of them, the report to send.
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(LoadStep.sinceMs) {
        while (true) {
            seconds = ((SystemClock.uptimeMillis() - LoadStep.sinceMs) / 1000).toInt().coerceAtLeast(0)
            delay(1_000)
        }
    }
    val stuck = seconds >= STUCK_SECONDS
    val first = remember { FocusRequester() }
    LaunchedEffect(stuck) {
        if (stuck) {
            withFrameNanos {}
            runCatching { first.requestFocus() }
        }
    }
    // The logo where the opening leaves it, so the one becomes the other; what is being waited for goes under it.
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val logo = (OpeningReel.side(maxWidth.value, maxHeight.value) / OpeningReel.AROUND).dp
        KueMark(logo)
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = maxHeight / 2 + logo / 2 + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(Modifier.size(28.dp), color = AccentInk, strokeWidth = 3.dp)
            Text(
                if (LoadStep.step.isNotEmpty() && seconds >= 5) LoadStep.step + " · " + seconds + " s"
                else "Loading your channels and movies…",
                color = Soft,
                fontSize = Sizes.HEADING,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
            if (stuck)
                Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.width(280.dp)) {
                        FocusRow("Problem report", onReport, Modifier.focusRequester(first), look = Look.MAIN)
                    }
                    ExitRow(Modifier.width(280.dp))
                }
        }
    }
}

/** Longer than this on one step, and the loading page offers a report to send. */
private const val STUCK_SECONDS = 45

@Composable
internal fun ProblemScreen(message: String, onRetry: () -> Unit, onEdit: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(
        Modifier.fillMaxSize().padding(horizontal = if (LocalPhone.current) 12.dp else 220.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = Ink, fontSize = Sizes.ROW, modifier = Modifier.padding(start = 16.dp, bottom = 26.dp))
        FocusRow("Try again", onRetry, Modifier.focusRequester(first), look = Look.MAIN)
        Spacer(Modifier.height(8.dp))
        FocusRow("Change provider details", onEdit, look = Look.OTHER)
        ExitRow(Modifier.padding(top = 8.dp))
    }
}

/** The eye on a password or PIN box, open or crossed out. */
private const val EYE =
    "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"

private const val EYE_OFF = EYE + "M3 3l18 18"

/** Shows or hides what a password or PIN box says. */
@Composable
private fun EyeButton(shown: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = if (shown) "Hide what is typed" else "Show what is typed",
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        KueSettings.Icon(if (shown) EYE_OFF else EYE, 24.dp, LocalContentColor.current)
    }
}

/** A typed box in the Kue colours: the panel's shade with a thin edge, yellow while it is being typed in. */
@Composable
internal fun fieldColours() =
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Panel,
        unfocusedContainerColor = Panel,
        unfocusedBorderColor = Soft.copy(alpha = 0.45f),
        focusedBorderColor = Accent,
        cursorColor = Accent,
        focusedTextColor = Ink,
        unfocusedTextColor = Ink,
        focusedLabelColor = AccentInk,
        unfocusedLabelColor = Soft,
    )

@Composable
internal fun Field(
    label: String,
    value: String,
    onDone: (() -> Unit)? = null,
    /** A password: shown as dots, with an eye to show it. */
    secret: Boolean = false,
    /** Put on the row a TV shows, so a screen can land the remote on it. */
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    val box: @Composable (Modifier, () -> Unit) -> Unit = { m, finish ->
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label, fontSize = 16.sp) },
            singleLine = true,
            visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon =
                if (secret) {
                    { EyeButton(shown) { shown = !shown } }
                } else null,
            keyboardOptions =
                KeyboardOptions(
                    imeAction = if (onDone != null || !LocalPhone.current) ImeAction.Done else ImeAction.Next,
                    keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
                ),
            keyboardActions =
                KeyboardActions(
                    onDone = {
                        finish()
                        onDone?.invoke()
                    }
                ),
            textStyle = MaterialTheme.typography.titleLarge.copy(fontSize = Sizes.here(21.sp)),
            shape = RoundedCornerShape(12.dp),
            colors = fieldColours(),
            modifier = m.fillMaxWidth(),
        )
    }
    if (LocalPhone.current) {
        KueUpdate.Typing(value)
        box(Modifier) {}
        return
    }
    // TV: a row showing what has been typed. OK opens the box and the keyboard; Done, Back, up or down closes it.
    var editing by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    val input = remember { FocusRequester() }
    val backToRow = remember { booleanArrayOf(false) }
    if (!editing) {
        val typed =
            when {
                value.isEmpty() -> "not typed yet"
                secret && !shown -> "•".repeat(minOf(value.length, 12))
                else -> value
            }
        val line = LocalSettingLines.current
        FocusRow(
            if (line) label else "$label: $typed",
            { editing = true },
            modifier.focusRequester(row),
            look = Look.OTHER,
            // A link's key is never shown in full on the TV.
            below =
                when {
                    !line -> "OK to type"
                    value.isEmpty() -> UiLang.tr(typed).replaceFirstChar(Char::uppercaseChar)
                    else -> typed.replace(Regex("(key=).+"), "$1…")
                },
        )
        // A TV has no touch for the eye in the box: a row below does it.
        if (secret && value.isNotEmpty())
            FocusRow(if (shown) "Hide what is typed" else "Show what is typed", { shown = !shown }, look = Look.OTHER)
        LaunchedEffect(Unit) {
            if (!backToRow[0]) return@LaunchedEffect
            backToRow[0] = false
            withFrameNanos {}
            runCatching { row.requestFocus() }
        }
    } else {
        val finish: () -> Unit = {
            backToRow[0] = true
            editing = false
        }
        box(
            Modifier.focusRequester(input).onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.Back,
                    Key.DirectionUp,
                    Key.DirectionDown -> {
                        if (e.type == KeyEventType.KeyUp) finish()
                        true
                    }
                    else -> false
                }
            },
            finish,
        )
        LaunchedEffect(Unit) {
            withFrameNanos {}
            runCatching { input.requestFocus() }
        }
    }
}

/** Which of the TV's side columns the remote is in: the menu, the categories, or the list beside them. */
internal enum class Zone {
    MENU,
    CATEGORIES,
    CONTENT,
}

/**
 * The TV's two side columns fold to a thin edge when the remote moves right, past them, and open again when it moves
 * left onto that edge. The menu is open only while the remote is in it. The categories are open while the remote is in
 * them or in the menu, and fold when it moves right into the list.
 */
internal class Panels {
    var zone by mutableStateOf(Zone.MENU)
    var menuHas by mutableStateOf(false)
    var catsHas by mutableStateOf(false)
    var anyHas by mutableStateOf(false)

    /** Set when the remote lands on a folded edge: once the column has opened, the remote goes onto its chosen row. */
    var menuWanted by mutableStateOf(false)
    var catsWanted by mutableStateOf(false)

    /** Whether the section on screen has a categories column, so ▶ from the menu goes into it. */
    var catsShown by mutableStateOf(false)

    /** The bar along the top: ▼ from it goes past the categories into the list. */
    var bar: BarReach? = null
}

/** The side columns on a TV; null on a phone, where nothing folds. */
internal val LocalPanels = staticCompositionLocalOf<Panels?> { null }

@Composable
internal fun Note(text: String) {
    // In a section of Settings, a line like its settings.
    val line = LocalSettingLines.current
    val phone = LocalPhone.current
    Text(
        text,
        color = Soft,
        fontSize = if (!line) Sizes.BODY else if (phone) 15.sp else 16.sp,
        modifier =
            if (line) Modifier.asLine().padding(horizontal = LINE_IN, vertical = 10.dp)
            else Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

// Search

/**
 * KueTV's own keyboard for Search on a TV: the letters and numbers in a block, then Space, Delete and Clear. Each key
 * types the moment OK is pressed on it; what has been typed shows above, in the box.
 *
 * A cursor in the box: Start, ◀ and ▶ move it, letters go in where it is, and Delete takes the letter before it. Words
 * put in from elsewhere (voice, a recent search) leave it at the end. Go searches at once and takes the remote to the
 * first result.
 */
@Composable
internal fun TvKeyboard(
    text: String,
    onText: (String) -> Unit,
    modifier: Modifier,
    firstKey: FocusRequester? = null,
    onGo: (() -> Unit)? = null,
) {
    val rows = remember { listOf("abcdef", "ghijkl", "mnopqr", "stuvwx", "yz1234", "567890") }
    // Where the cursor is, for the words this keyboard last put in; other words have it at their end.
    var mine by remember { mutableStateOf(text) }
    var cursor by remember { mutableIntStateOf(text.length) }
    val at = if (text == mine) cursor.coerceIn(0, text.length) else text.length
    val put: (String, Int) -> Unit = { t, c ->
        mine = t
        cursor = c
        onText(t)
    }
    val move: (Int) -> Unit = { c ->
        mine = text
        cursor = c.coerceIn(0, text.length)
    }
    val keyCap: @Composable RowScope.(String, Float, () -> Unit) -> Unit = { label, weight, act ->
        var focused by remember { mutableStateOf(false) }
        Box(
            Modifier.weight(weight)
                .height(38.dp)
                .then(if (label == "A" && firstKey != null) Modifier.focusRequester(firstKey) else Modifier)
                .clip(RoundedCornerShape(12.dp))
                .background(if (focused) Accent else Panel)
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClickLabel = label, onClick = act),
            contentAlignment = Alignment.Center,
        ) {
            val ink = if (focused) Color.Black else Ink
            when (label) {
                "Left" -> KueSettings.Icon(KueSettings.Icons.BACK, 20.dp, ink, 2.4f)
                "Right" -> KueSettings.Icon(KueSettings.Icons.CHEVRON, 20.dp, ink, 2.4f)
                else ->
                    Text(
                        label,
                        color = ink,
                        fontSize = if (label.length == 1) 18.sp else 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Panel)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Text("Search", color = Soft, fontSize = 16.sp, maxLines = 1)
            else {
                // The cursor as a yellow bar; with the words too long for the box, the part around it shows.
                val before = text.substring(0, at)
                val after = text.substring(at)
                val shownBefore = if (before.length > 14 && after.length < 4) "…" + before.takeLast(14) else before
                androidx.compose.material3.Text(
                    buildAnnotatedString {
                        append(shownBefore)
                        pushStyle(SpanStyle(color = Accent))
                        append("|")
                        pop()
                        append(after)
                    },
                    color = Ink,
                    fontSize = Sizes.here(21.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in r) keyCap(c.uppercase(), 1f) { put(text.substring(0, at) + c + text.substring(at), at + 1) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // No space at the start, and never two together.
                keyCap("Space", 2f) {
                    if (at > 0 && text[at - 1] != ' ' && (at == text.length || text[at] != ' '))
                        put(text.substring(0, at) + " " + text.substring(at), at + 1)
                }
                keyCap("Delete", 2f) { if (at > 0) put(text.removeRange(at - 1, at), at - 1) }
                keyCap("Clear", 2f) { put("", 0) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                keyCap("Start", 2f) { move(0) }
                keyCap("Left", 1.5f) { move(at - 1) }
                keyCap("Right", 1.5f) { move(at + 1) }
                // Go: search now and go to the results.
                if (onGo != null) keyCap("Go", 2f) { onGo() }
            }
        }
    }
}

/**
 * Beside an open series, or a film or series in Search, on a TV: the poster (when there is one), the name, the year,
 * kind and rating, and what it is about, scrolling up by itself when long. Details the list didn't have are asked of
 * the film index.
 */
@Composable
internal fun InfoBox(card: InfoCard, modifier: Modifier) {
    // What the place it came from didn't say is asked of the film index: by its number when known, else by its name.
    val fetched by
        produceState<CatItem?>(null, card.name, card.catalogue, card.kind) {
            if (card.about.plot.isNotBlank() && card.poster.isNotBlank() && card.about.backdrop.isNotBlank())
                return@produceState
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val (type, id) =
                            card.catalogue
                                ?: card.kind?.let { k -> AddOns.idFor(k, card.name)?.let { k to it } }
                                ?: return@runCatching null
                        AddOns.meta(type, id)
                    }
                        .getOrNull()
                }
        }
    val got = fetched?.about
    val about =
        card.about.copy(
            plot = card.about.plot.ifBlank { got?.plot.orEmpty() },
            genre = card.about.genre.ifBlank { got?.genre.orEmpty() },
            year = card.about.year.ifBlank { got?.year.orEmpty() },
            rating = card.about.rating.ifBlank { got?.rating.orEmpty() },
            minutes = if (card.about.minutes > 0) card.about.minutes else got?.minutes ?: 0,
            backdrop = card.about.backdrop.ifBlank { got?.backdrop.orEmpty() },
        )
    val poster = card.poster.ifBlank { fetched?.poster.orEmpty() }
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The wide picture when there is one, as a TV's own panels show; the poster otherwise.
        if (about.backdrop.isNotBlank()) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Looks.faint)) {
                AsyncImage(
                    model = about.backdrop,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else if (poster.isNotBlank()) {
            Box(
                Modifier.fillMaxWidth(0.5f)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Looks.faint)
                    .align(Alignment.CenterHorizontally)
            ) {
                AsyncImage(
                    model = poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            card.name,
            color = Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (about.line.isNotBlank())
            Text(about.line, color = AccentInk, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (card.places.isNotEmpty())
            Text(
                "Watch on: " + card.places.joinToString(" · ") { it.substringBefore(" · ") },
                color = Ink,
                fontSize = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        if (about.plot.isNotBlank())
            Box(Modifier.weight(1f, fill = false)) { AutoScrollText(about.plot, Soft, Sizes.ABOUT, 30, msPerDot = 45) }
        else if ((card.catalogue == null && card.kind == null) || fetched != null)
            Text("No details for this one.", color = Soft, fontSize = 14.sp)
    }
}

/**
 * Like produceState, but the starting value is worked out again for each [key]; produceState keeps the first key's
 * value when the key changes.
 */
@Composable
internal fun <T> keyedState(
    key: Any?,
    initial: () -> T,
    producer: suspend MutableState<T>.() -> Unit,
): State<T> {
    val state = remember(key) { mutableStateOf(initial()) }
    LaunchedEffect(key) { state.producer() }
    return state
}

/**
 * Sections that fold away: a heading is a row with an arrow; OK opens its rows underneath, OK again closes them. All
 * closed until opened; Search all settings opens the one it goes to. [id] must be unique on its screen:
 * "Screen|Heading".
 */
internal object Folds {
    val open = mutableStateListOf<String>()

    fun isOpen(id: String) = id in open

    fun flip(id: String) {
        if (id in open) open.remove(id) else open.add(id)
    }
}

/** A section of a Settings page, as KueSounds draws one: a box, its name at the top, its settings a line each. */
@Composable
internal fun SettingsPanel(title: String, content: @Composable () -> Unit) {
    val phone = LocalPhone.current
    val shape = RoundedCornerShape(16.dp)
    val spot = remember { FlowSpot() }
    Column(
        Modifier.flowSpot(spot)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Looks.nowCell.copy(alpha = 0.55f), Panel)))
            .border(1.dp, Soft.copy(alpha = 0.22f), shape)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Row(
            Modifier.padding(horizontal = LINE_IN, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KueSettings.Icon(
                SettingIcons.forSection(title) ?: LocalToneIcon.current,
                if (phone) 22.dp else 24.dp,
                LocalTone.current.ink,
                2f,
            )
            Text(
                UiLang.tr(title),
                color = Ink,
                fontSize = if (phone) 17.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 1.25.em,
            )
        }
        CompositionLocalProvider(LocalSettingLines provides true) { LineFlow(content) }
    }
}

@Composable
internal fun Fold(
    id: String,
    title: String,
    modifier: Modifier = Modifier,
    below: String? = null,
    content: @Composable () -> Unit,
) {
    val phone = LocalPhone.current
    val open = Folds.isOpen(id)
    // Drawn as KueSounds' and KueVault's sections: a raised box, the name in bold, an arrow at the end that turns down
    // when it is open; the rows inside sit under it, set in a little.
    FocusRow(
        title,
        { Folds.flip(id) },
        modifier,
        look = Look.OTHER,
        below = below,
        arrow = open,
        bold = true,
        fill = Looks.faint2,
    )
    if (open && LocalSettingLines.current) Box(Modifier.asLine().padding(start = 16.dp)) { LineFlow(content) }
    else if (open)
        Column(
            Modifier.padding(start = if (phone) 12.dp else 20.dp),
            verticalArrangement = if (phone) Arrangement.spacedBy(8.dp) else Arrangement.Top,
        ) {
            content()
        }
}

// A film's or series' own

// page

/** Movies' and Series' strip about the poster the remote is on, with the small TV beside it. */
@Composable
internal fun StripWithTv(chips: FocusRequester? = null, strip: @Composable () -> Unit) {
    val tv = LocalSideTv.current
    if (tv == null || LocalPhone.current) {
        strip()
        return
    }
    val tall = 138.dp * LocalTextScale.current
    Row(Modifier.fillMaxWidth().height(tall), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { strip() }
        // Back from the small TV to the chips it was reached from, not past them to the categories.
        val back = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionRight else Key.DirectionLeft
        tv(Modifier.fillMaxHeight().aspectRatio(16f / 9f).onArrow(back) { chips?.take() == true })
    }
}

/** A button on a film's or series' page: a drawn icon, and words when it needs them. Yellow under the remote. */
@Composable
internal fun HeroButton(
    icon: String,
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    main: Boolean = false,
    filled: Boolean = false,
    /** Its word stays on a phone too. */
    worded: Boolean = main,
) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused || main) Color.Black else Ink
    // Phone: a smaller button, and only the main one (Play) keeps its word, so the row fits across the screen.
    val phone = LocalPhone.current
    val word = if (phone && !worded) null else label
    Row(
        modifier
            .height(if (phone) 46.dp else 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .focusRing(focused)
            .background(if (focused) Accent else if (main) Accent.copy(alpha = 0.85f) else Panel.copy(alpha = 0.85f))
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, null)
            .semantics { if (label != null) contentDescription = label }
            .padding(horizontal = if (word == null) (if (phone) 12.dp else 14.dp) else (if (phone) 16.dp else 20.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KueSettings.Icon(
            icon,
            if (phone) 22.dp else 24.dp,
            ink,
            2.2f,
            filled = filled || icon == KueSettings.Icons.PLAY,
        )
        if (word != null)
            Text(word, color = ink, fontSize = if (phone) 17.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/**
 * On the TV, the poster the remote moves onto is scrolled to the top of the grid, in one move. A phone scrolls as
 * usual.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RowsToTop(content: @Composable () -> Unit) {
    if (LocalPhone.current) {
        content()
        return
    }
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides TopOfGrid,
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
internal object TopOfGrid : BringIntoViewSpec {
    // The poster's top edge to the top of the grid; the grid stops by itself at its first and last rows.
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset
}

/**
 * Words on screen can be held to select and copy, on the phone. A pop-up is a window of its own, so each one is wrapped
 * too. Not on the TV: no touch there, and the remote's buttons stay as they are.
 */
@Composable
fun Grab(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalSettingLines provides false) {
        if (LocalPhone.current) SelectionContainer { content() } else content()
    }
