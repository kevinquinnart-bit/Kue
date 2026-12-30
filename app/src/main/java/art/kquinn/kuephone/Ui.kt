// v2026.12.30
package art.kquinn.kuephone

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.field
import art.kquinn.kuephone.KueSettings.row
import art.kquinn.kuephone.KueSettings.surface

/** KuePhone's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
object K {
    // Dark (the Kue dark blue, to start) or light, chosen in Settings › KuePhone › Themes.
    val Page: Color
        get() = if (Phone.light) Color(0xFFF2F5FA) else Color(0xFF0E1626)

    val Panel: Color
        get() = if (Phone.light) Color(0xFFFFFFFF) else Color(0xFF16213A)

    val Raised: Color
        get() = if (Phone.light) Color(0xFFE2E8F2) else Color(0xFF263A63)

    /** What pops up over the page: a shade nearer than its boxes, with a line round it that stands off them all. */
    val Sheet: Color
        get() = if (Phone.light) Color(0xFFFFFFFF) else Color(0xFF21315A)

    /** A place let into it: darker than what pops up on the dark theme, greyer on the light one. */
    val Inset: Color
        get() = if (Phone.light) Raised.copy(alpha = 0.5f) else Page.copy(alpha = 0.5f)

    val Rim: Color
        get() = if (Phone.light) Color(0xFF7C8AA3) else Color(0xFF8DA4D4)

    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color
        get() = KueSettings.edgeColour(look)

    /** Kue yellow; a deep gold on light, as in every Kue app, so yellow words can be read on white. */
    val Accent: Color
        get() = if (Phone.light) Color(0xFF946300) else Color(0xFFFFD23F)

    val Ink: Color
        get() = if (Phone.light) Color(0xFF101828) else Color.White

    /** Soft grey text; nearly white with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color
        get() =
            if (Phone.light) (if (KueSettings.contrast) Color(0xFF1F2937) else Color(0xFF4B5563))
            else if (KueSettings.contrast) Color(0xFFE8EDF5) else Color(0xFFB9C2D3)

    /** The light blue of the Kue K: "where you are". */
    val KueBlue: Color
        get() = if (Phone.light) Color(0xFF0A6FB0) else Color(0xFF5CCEFF)

    /** What a colour says, as in every Kue app; deeper on light, so the words can still be read. */
    val Good: Color
        get() = if (Phone.light) Color(0xFF2E7D32) else KueSettings.Good

    val Warn: Color
        get() = if (Phone.light) Color(0xFFB26A00) else KueSettings.Warn

    val Bad: Color
        get() = if (Phone.light) Color(0xFFC62828) else KueSettings.Bad

    /** The round call buttons, with white signs on them. */
    val CallGreen = Color(0xFF2FA84F)
    val CallRed = Color(0xFFD9453B)

    val Dark = Color(0xFF111111)

    /** Words and signs on [Accent]. */
    val OnAccent: Color
        get() = if (Phone.light) Color.White else Dark

    /** A sticky note's paper, with [Dark] on it, whatever the theme. */
    val Note = Color(0xFFFFD23F)

    val Poppins =
        FontFamily(
            Font(R.font.poppins_regular, FontWeight.Normal),
            Font(R.font.poppins_bold, FontWeight.Bold),
            Font(R.font.poppins_bold, FontWeight.SemiBold),
        )

    val look: KueSettings.Look
        get() =
            KueSettings.Look(
                page = Page,
                panel = Panel,
                raised = Raised,
                accent = Accent,
                onAccent = OnAccent,
                ink = Ink,
                soft = { Soft },
                font = Poppins,
                cue = KueBlue,
            )
}

/** Whatever pops up over the page: its shade, its line and a shadow, so it never runs into the boxes under it. */
internal fun Modifier.popped(shape: Shape = RoundedCornerShape(24.dp)): Modifier =
    shadow(16.dp, shape).surface(K.look, shape, K.Sheet).border(1.5.dp, K.Rim, shape)

/** KuePhone's own drawn icons, in the Kue style (24 by 24, drawn as lines). */
object PhoneIcons {
    const val WIDGET = "M4 4h7v7H4zM13 4h7v7h-7zM4 13h16v7H4z"
    const val WALLPAPER = "M4 4h16v16H4zM4 15l4.5-4.5 4 4 2.5-2.5L20 17M15.5 9a1.5 1.5 0 1 0 0-.01"
    const val FOLDER = "M3.5 6.5h6l2 2h9v10h-17z"
    const val HIDE = "M3 12s3.3-6 9-6 9 6 9 6-3.3 6-9 6-9-6-9-6zM12 14.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM4 20L20 4"
    const val SHOW = "M3 12s3.3-6 9-6 9 6 9 6-3.3 6-9 6-9-6-9-6zM12 14.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"
    const val UP = "M12 19V5M6 11l6-6 6 6"
    const val DOWN = "M12 5v14M6 13l6 6 6-6"
    const val HOME_ADD = "M4 11l8-7 8 7M6 9.5V20h5M18 9.5V13M17 16v6M14 19h6"
    const val APART = "M4 4h6v6H4zM14 14h6v6h-6zM14 4h6v6h-6zM4 14h6v6H4z"
    const val APPS =
        "M5 5h2v2H5zM11 5h2v2h-2zM17 5h2v2h-2zM5 11h2v2H5zM11 11h2v2h-2zM17 11h2v2h-2zM5 17h2v2H5zM11 17h2v2h-2zM17 17h2v2h-2z"
    const val PAUSE = "M8 5v14M16 5v14"
    const val RESIZE = "M4 9V4h5M20 15v5h-5M4 4l6 6M20 20l-6-6"
    const val SHAPE = "M4 4h10v10H4zM15 9.5a5.5 5.5 0 1 1-5.5 5.5"
    const val GRID =
        "M3 4.5h4.6v6H3zM9.7 4.5h4.6v6H9.7zM16.4 4.5H21v6h-4.6zM3 13.5h4.6v6H3zM9.7 13.5h4.6v6H9.7zM16.4 13.5H21v6h-4.6z"
    const val SORT_FOLDERS = "M3.5 6.5h6l2 2h9v10h-17zM8 13h8M8 16h5"
    const val PALETTE =
        "M12 3a9 9 0 0 0 0 18c1.2 0 2-.8 2-2 0-.6-.3-1-.5-1.4-.3-.4-.5-.8-.5-1.3 0-1.1.9-2 2-2h2.3c2.6 0 4.7-2.1 4.7-4.7C22 6.1 17.5 3 12 3zM7.5 12a1.3 1.3 0 1 0 0-.01M10 8a1.3 1.3 0 1 0 0-.01M15 8a1.3 1.3 0 1 0 0-.01"
    /** A page with a plus. */
    const val PAGE_ADD = "M6 3h8l4 4v5M6 3v18h6M14 3v4h4M18 15v6M15 18h6"
    /** Two boxes with room between them. */
    const val GAP = "M3.5 5H9v14H3.5zM15 5h5.5v14H15zM12 9v6"
    const val UNDO = "M9 14L4 9l5-5M4 9h10.5a5.5 5.5 0 0 1 0 11H11"
    const val UNLOCK = "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 6.8-1.2"
    const val GESTURE =
        "M9 11V5.5a1.5 1.5 0 0 1 3 0V11M12 10V4.5a1.5 1.5 0 0 1 3 0V11M15 10.5V6a1.5 1.5 0 0 1 3 0v7a7 7 0 0 1-7 7h-.5a6 6 0 0 1-5-2.7L3 13.5a1.5 1.5 0 0 1 2.4-1.8L9 15"
    const val PIN = "M9 4h6l-1 6 3 3H7l3-3zM12 13v7"
    const val CLEAR = "M6.5 6.5l11 11M17.5 6.5l-11 11"
    const val CONTACT = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20a7.5 7.5 0 0 1 15 0"
    const val MESSAGE = "M4 5h16v11H9l-5 4z"
    /** One sheet over another. */
    const val COPY = "M9 9h11v11H9zM15 9V4H4v11h5"
    const val CALL =
        "M6.6 3.5l2.8.3 1.3 4-2 1.6a12 12 0 0 0 6 6l1.6-2 4 1.3.3 2.8c0 1.2-1 2-2.2 2A17.6 17.6 0 0 1 4.5 5.7c0-1.2.9-2.2 2.1-2.2z"
}

/** Words, never cut short with "…" (every Kue app). */
@Composable
internal fun Words(
    text: String,
    size: Int = 15,
    colour: Color = K.Ink,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    centre: Boolean = false,
) {
    Text(
        text,
        color = colour,
        fontSize = size.sp,
        fontFamily = K.Poppins,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        lineHeight = (size * 1.3f).sp,
        modifier = modifier,
        textAlign = if (centre) TextAlign.Center else TextAlign.Start,
        style = if (centre) LocalTextStyle.current.copy(lineBreak = LineBreak.Heading) else LocalTextStyle.current,
    )
}

/**
 * Something to press: its icon and words, with no fill and no edge (only the TV draws boxes, for the remote); the main
 * one is yellow words. Its words can't be selected, or a quick second tap would pick out the word in place of pressing.
 */
@Composable
internal fun Button(
    text: String,
    main: Boolean = false,
    modifier: Modifier = Modifier,
    icon: String? = null,
    onClick: () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    DisableSelection {
        Row(
            with(KueMotion) { modifier.dips(touch).flush() }
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(touch, LocalIndication.current, role = Role.Button, onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                KueSettings.Icon(icon, 20.dp, if (main) K.Accent else K.Ink)
                Spacer(Modifier.width(10.dp))
            }
            Words(text, 15, if (main) K.Accent else K.Ink, bold = main, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

/**
 * The space round an action's words is for the finger only: on the page, its words start on the same edge as the rest.
 */
private fun Modifier.flush() = layout { m, room ->
    val out = 12.dp.roundToPx()
    val p = m.measure(room.offset(horizontal = out))
    layout((p.width - out).coerceAtLeast(0), p.height) { p.place(-out / 2, 0) }
}

/** A drawn icon to press, with its name read out; yellow when on. */
@Composable
internal fun IconButton(
    icon: String,
    label: String,
    on: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    Box(
        with(KueMotion) { modifier.dips(touch, 0.9f) }
            .size(KueSettings.TITLE_ROW)
            .clip(RoundedCornerShape(12.dp))
            .clickable(touch, LocalIndication.current, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Ink)
    }
}

/** How far a [Raised] key stands off the page. */
private val FOOT = 3.dp

/**
 * A key that stands a little off the page, such as the keypad's: lit from above, a darker foot and a soft shadow under
 * it, and pressed down onto that foot by the finger. [face] is its colour, [label] what is read out.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Raised(
    label: String,
    face: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    onTap: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val sunk = animateDpAsState(if (down) FOOT else 0.dp, tween(if (down) 40 else 160), label = "sunk")
    val pale = face.luminance() > 0.5f
    Box(modifier) {
        Box(
            Modifier.matchParentSize()
                .padding(top = FOOT)
                .shadow(FOOT, shape)
                .background(lerp(face, Color.Black, if (pale) 0.2f else 0.25f))
        )
        Column(
            Modifier.fillMaxSize()
                .offset { IntOffset(0, sunk.value.roundToPx()) }
                .padding(bottom = FOOT)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(lerp(face, Color.White, 0.14f), lerp(face, Color.Black, if (pale) 0.05f else 0.04f))
                    )
                )
                .border(1.dp, KueSettings.hairline(K.look), shape)
                .combinedClickable(
                    touch,
                    ripple(color = K.Ink),
                    role = Role.Button,
                    onClickLabel = label,
                    onLongClick = onHold,
                    onClick = onTap,
                )
                .semantics { contentDescription = label },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

/** At a row's end the space round a sign is for the finger only: the sign itself ends on the page's edge. */
internal fun Modifier.atEnd() = offset(x = 13.dp)

/**
 * A page's header, the same on every Kue page: the handle, the name in the middle and any button at the right, in one
 * box, with a face at the left on a page about someone. The whole of it is the pull area: pull it down and the page
 * follows the finger and closes; a tap on the handle closes it too. A [form] closes only from here, not by a pull on
 * the page under it.
 */
@Composable
internal fun Title(
    text: String,
    onBack: (() -> Unit)? = null,
    form: Boolean = false,
    start: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    val page = KueMotion.page(onBack, form)
    val drag =
        if (onBack == null || page == null) Modifier
        else
            Modifier.draggable(
                rememberDraggableState { page.drag(it) },
                Orientation.Vertical,
                onDragStopped = { page.letGo(it) },
            )
    Box(
        Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
            .surface(K.look)
            .then(drag)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth()
                    .height(KueSettings.HEAD_STRIP)
                    .then(
                        if (onBack != null) Modifier.clickable(onClickLabel = "Back", onClick = onBack) else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (onBack != null) KueSettings.Handle(page?.stretch ?: 0f, K.look)
            }
            Box(
                Modifier.fillMaxWidth().heightIn(min = KueSettings.HEAD_ROW).padding(bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text,
                    modifier = Modifier.padding(horizontal = 56.dp),
                    color = K.Ink,
                    fontSize = KueSettings.TITLE_SP.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // In the middle of the whole box, so a button keeps its full size in the shorter header.
        if (start != null) Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) { start() }
        if (end != null)
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { end() }
    }
}

/** A spinner and what is being done, for anything that takes time. */
@Composable
internal fun Working(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Words(text, 13, K.Soft)
    }
}

/** Drawn [by] wider at each side than the room it is given, for things that bring their own room at the sides. */
internal fun Modifier.outset(by: Dp): Modifier = layout { m, c ->
    val o = by.roundToPx()
    val p = m.measure(if (c.hasBoundedWidth) c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * o) else c)
    layout((p.width - 2 * o).coerceAtLeast(0), p.height) { p.place(-o, 0) }
}

/** The box that narrows a list as it is typed in, the same on every list. */
@Composable
internal fun Find(typed: String, hint: String = "Find an app", onType: (String) -> Unit) {
    Row(Modifier.field(K.look, KueSettings.FIELD_ROW), verticalAlignment = Alignment.CenterVertically) {
        KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) { Typed(typed, hint, onType = onType) }
        if (typed.isNotEmpty()) KueSettings.Clear(K.look) { onType("") }
    }
}

/** What is typed in a box, with [hint] while there is nothing. [onDone]: what the keyboard's own Done key does. */
@Composable
internal fun Typed(
    value: String,
    hint: String,
    size: Int = 15,
    modifier: Modifier = Modifier,
    onDone: (() -> Unit)? = null,
    onType: (String) -> Unit,
) {
    if (value.isEmpty()) Words(hint, size, K.Soft)
    KueUpdate.Typing(value)
    BasicTextField(
        value,
        onType,
        modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = TextStyle(color = K.Ink, fontSize = size.sp, fontFamily = K.Poppins),
        cursorBrush = SolidColor(K.Accent),
        keyboardOptions = if (onDone == null) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    )
}

/** A name to tick or untick, with its [picture] when it has one. */
@Composable
internal fun Tick(
    name: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    picture: (@Composable () -> Unit)? = null,
    onTap: () -> Unit,
) {
    Row(
        modifier
            .row(36.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Checkbox, onClick = onTap)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(
            if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
            24.dp,
            if (on) K.Accent else K.Soft,
        )
        Spacer(Modifier.width(12.dp))
        if (picture != null) {
            picture()
            Spacer(Modifier.width(12.dp))
        }
        Words(name, 15, modifier = Modifier.weight(1f))
    }
}
