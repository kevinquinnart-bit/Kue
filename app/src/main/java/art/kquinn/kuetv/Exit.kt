// v2026.12.29
package art.kquinn.kuetv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Out of KueTV, to the TV's own home screen. With KueTV set to open with the TV, the Home button always comes back to
 * KueTV and Back stops at KueTV's Home, so this is the way out: until KueTV is opened again, or the TV is next switched
 * on, the Home button is the TV's own.
 */
internal object Exit {
    /** The button's one name, wherever it is. */
    const val NAME = "Exit"
    /** A door with an arrow going out of it. */
    const val ICON = "M13.5 4H5v16h8.5M10 12h11M17 8l4 4-4 4"

    /** Asking first: KueTV is the TV's only home screen, so the TV's own has to be switched on before there is one. */
    var asking by mutableStateOf(false)

    /** Whether KueTV is where the TV's Home button leads, so Back on KueTV's Home would lead nowhere. */
    fun homeIsKueTv(context: Context): Boolean = Launcher.isHome(context) || TvHome.isOn(context)

    fun press(context: Context) {
        if (TvHome.isOn(context)) asking = true else go(context)
    }

    /** To the TV's own home screen, closing KueTV behind it. */
    fun go(context: Context) {
        asking = false
        HomeGuard.left(context, true)
        HomeGuard.cancelAlarm(context)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(home) }
        Report.note(
            "Home",
            "Exit: the TV's own home screen " +
                (opened.exceptionOrNull()?.let { "refused (" + it.javaClass.simpleName + ")" } ?: "opened"),
        )
        if (opened.isFailure) {
            HomeGuard.left(context, false)
            kueToast(context, "The TV's home screen wouldn't open.")
            return
        }
        activity(context)?.finishAndRemoveTask()
    }

    private fun activity(context: Context): Activity? =
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
}

/**
 * Where KueTV is the TV's home screen, Back never closes it: the TV would only open it again, from the start. Put in
 * before anything else that answers Back, so it has what they all leave, as while KueTV is still opening.
 */
@Composable
internal fun BackStays() {
    val context = LocalContext.current
    val isHome by
        produceState(false, TvHome.changes) { value = withContext(Dispatchers.Default) { TvHome.isOn(context) } }
    BackHandler(enabled = isHome) {}
}

/** Exit as a row, on the TV's pages that have no bar along the top: still loading, or the provider not answering. */
@Composable
internal fun ExitRow(modifier: Modifier) {
    if (LocalPhone.current) return
    val context = LocalContext.current
    Box(modifier) { FocusRow(Exit.NAME, { Exit.press(context) }, look = Look.OTHER, drawn = Exit.ICON) }
}

/** Exit, where KueTV is the TV's home screen: the TV's own switched on until the TV is next switched off. */
@Composable
internal fun ExitCard(modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    BackHandler { if (busy.isEmpty()) Exit.asking = false }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    Column(
        modifier
            .padding(12.dp)
            .widthIn(max = 560.dp)
            .background(Looks.panel.copy(alpha = 1f), RoundedCornerShape(16.dp))
            .border(2.dp, Accent, RoundedCornerShape(16.dp))
            // The remote stays on the card until it is answered.
            .focusProperties { onExit = { if (Exit.asking) cancelFocusChange() } }
            .focusGroup()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "KueTV is this TV's home screen",
            color = Ink,
            fontSize = Sizes.ROW,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
        )
        FocusRow(
            busy.ifEmpty { "Go to the TV's own home screen" },
            {
                if (busy.isEmpty()) {
                    busy = "Opening the TV's home screen…"
                    outcome = ""
                    scope.launch {
                        val wrong =
                            withContext(Dispatchers.IO) {
                                TvHome.lend(context) { step -> scope.launch { busy = step } }
                            }
                        busy = ""
                        if (wrong != null) outcome = wrong else Exit.go(context)
                    }
                }
            },
            Modifier.focusRequester(first),
            look = Look.MAIN,
            below = "KueTV opens again when the TV next comes on",
        )
        FocusRow("Stay in KueTV", { if (busy.isEmpty()) Exit.asking = false }, look = Look.OTHER)
        if (outcome.isNotEmpty()) Note(outcome)
    }
}
