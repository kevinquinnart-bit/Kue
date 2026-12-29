// v2026.12.28
package art.kquinn.kuesounds

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuesounds.KueSettings.field
import art.kquinn.kuesounds.Ui.Item
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fix these files: by hand, one after another or picked from the list; or with AI, once a free key is in. The ones the
 * AI is sure of are written into the files, and its other answers wait under that to be looked over.
 */
@Composable
internal fun Ui.AiSortPanel(items: List<ReviewUi.Item>, onByHand: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val k = remember(AiSort.keyChanges) { AiSort.key }
    var changing by remember { mutableStateOf(AiSort.whose(k).isEmpty()) }
    var works by remember { mutableStateOf(false) }
    var listing by remember { mutableStateOf(false) }
    if (listing) NotFixedList(items) { listing = false }
    Over("Fix these files", onClose, line = headCount(items.size)) { close ->
        val toAsk = remember(items, AiSort.lastResult) { AiSort.notAsked(items) }
        Column(
            // The key's own words can be long; the AI's answers have the room under it otherwise.
            if (changing) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // By hand first: it needs no key.
            if (items.isNotEmpty())
                Grouped.Group("By Hand", KueSettings.Icons.EDIT) {
                    Grouped.Line(
                        "One after another",
                        icon = MoreIcons.CHAPTERS,
                        below = "Each with what KueSounds suggests",
                        onClick = onByHand,
                    )
                    Grouped.Line(
                        "Pick from the list",
                        icon = KueSettings.Icons.VIEW_LIST,
                        below = "Each with why it isn't fixed",
                    ) {
                        listing = true
                    }
                }
            Grouped.Group("With AI", KueSettings.Icons.STAR) {
                when {
                    changing ->
                        AiKey {
                            works = true
                            changing = false
                        }
                    AiSort.running -> {
                        Row(
                            Modifier.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Dots while the AI works.
                            Motion.ThinkingDots()
                            Words(AiSort.status, 15, K.Accent, modifier = Modifier.weight(1f))
                        }
                        ProgressLine(
                            if (AiSort.total == 0) 0f else AiSort.done.toFloat() / AiSort.total,
                            track = K.Page,
                        )
                        Words("It carries on with this closed and the screen off.", 12, K.Soft)
                        Grouped.Line("Stop", icon = KueSettings.Icons.CROSS) { AiSort.stop() }
                    }
                    else -> {
                        if (AiSort.lastResult.isNotEmpty()) Words(AiSort.lastResult, 13, K.Soft)
                        if (toAsk > 0)
                            Grouped.Line(
                                "Fix " + count(toAsk, "file"),
                                icon = KueSettings.Icons.FIX,
                                lit = true,
                                below = "The sure ones are written in; you look over the rest",
                            ) {
                                AiSort.queue(ctx, items)
                            }
                        Grouped.Line(
                            "Change the key",
                            icon = KueSettings.Icons.LOCK,
                            below = AiSort.whose(k) + ", ending " + k.takeLast(4) + if (works) ". It works." else "",
                        ) {
                            changing = true
                        }
                    }
                }
            }
        }
        if (!changing) with(ReviewUi) { AiAnswersBody(items, onSaved = close) }
    }
}

/** Getting a free key for the AI, and putting it in: it is tried first, so one that won't work says why at once. */
@Composable
private fun Ui.AiKey(onWorks: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf("") }
    val open = { url: String ->
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Unit
    }
    Words(
        "AI looks up each song and puts its details right. The ones it is sure of are written into the files; you look over the rest.",
        13,
        K.Soft,
    )
    Grouped.Line(
        "Get a free Google key",
        icon = KueSettings.Icons.WEB,
        lit = true,
        below = "Sign in, tap Create API key, then copy it. No card needed.",
    ) {
        open("https://aistudio.google.com/apikey")
    }
    Grouped.Line(
        "Or an OpenRouter key",
        icon = KueSettings.Icons.WEB,
        below = "Only its free models are used, so it costs nothing.",
    ) {
        open("https://openrouter.ai/keys")
    }
    Words("Then paste it here:", 13, K.Soft, modifier = Modifier.padding(top = 6.dp))
    Row(
        Modifier.padding(top = 6.dp, end = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(1f)) { EditField(typed) { typed = it.trim() } }
        CompositionLocalProvider(KueSettings.LocalLeft provides true) {
            Button("Paste", main = typed.isBlank()) {
                typed =
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                        ?.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(ctx)
                        ?.toString()
                        .orEmpty()
                        .trim()
            }
        }
    }
    if (typed.isNotBlank() && AiSort.whose(typed).isEmpty())
        Words(
            "That isn't a Google or OpenRouter key. A Google key starts AQ. or AIza, an OpenRouter key sk-or-.",
            13,
            K.Accent,
        )
    if (checking) Working("Checking the key…")
    else if (AiSort.whose(typed).isNotEmpty())
        Grouped.Line("Use this key", icon = KueSettings.Icons.TICK, lit = true) {
            checking = true
            said = ""
            val tried = typed
            scope.launch {
                val why = withContext(Dispatchers.IO) { AiSort.test(tried) }
                checking = false
                if (why == null) {
                    AiSort.key = tried
                    onWorks()
                } else said = why
            }
        }
    if (said.isNotEmpty()) Words(said, 13, K.Accent)
    Words(
        "The key stays on this phone. When the day's free allowance is used up it stops and says so. Tap Fix again the next day to carry on.",
        12,
        K.Soft,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/**
 * The reviewed tick on a song KueSounds or the AI changed, not the person by hand. Nothing shows for a song they put
 * right themselves.
 */
@Composable
fun Ui.ReviewTick(t: Track) {
    val d = Scanner.data
    if (!Scanner.changedForMe(t, d)) return
    val on = t.id in d.reviewed
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = if (on) "Untick reviewed" else "Tick as reviewed") {
                Scanner.markReviewed(t.id, !on)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Words(if (on) "Reviewed" else "Not reviewed yet", 15, if (on) K.Accent else K.Ink, bold = true)
            Words(if (t.id in d.aiWritten) "Put right by the AI." else "Put right by KueSounds.", 13, K.Soft)
        }
        KueSettings.Icon(
            if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
            28.dp,
            if (on) K.Accent else K.Soft,
            2f,
        )
    }
}

@Composable
fun Ui.EditField(value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    Box(
        Modifier.field(look, if (secret) KueSettings.FIELD_EYE else KueSettings.FIELD),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KueUpdate.Typing(value)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = secret,
                // A password shows as dots, with an eye to show what was typed.
                visualTransformation =
                    if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                modifier = Modifier.weight(1f),
            )
            if (secret) KueSettings.Eye(shown, look) { shown = !shown }
        }
    }
}
