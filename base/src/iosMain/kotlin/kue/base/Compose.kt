// v2026.12.30
package kue.base

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font as OwnFont
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font as LoadedFont
import androidx.compose.ui.window.Dialog as OwnDialog
import androidx.compose.ui.window.DialogProperties

/** One of the app's own fonts, by the number its code calls it by. */
fun Font(id: Int, weight: FontWeight = FontWeight.Normal, style: FontStyle = FontStyle.Normal): OwnFont =
    LoadedFont("kue-font-$id-" + weight.weight, Res.font(id), weight, style)

/** Whether the phone is on its dark look: the app's own page may be on the other. */
@Composable fun isSystemInDarkTheme(): Boolean = Phone.night

/** What VoiceOver reads for something drawn that has no words on it. */
fun Modifier.named(name: String): Modifier = semantics { contentDescription = name }

/** A page of its own over the rest, with its own view, so what is inside can tell it isn't on the page below. */
@Composable
fun Dialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    OwnDialog(onDismissRequest, properties) {
        BackHandler(properties.dismissOnBackPress, onDismissRequest)
        val context = LocalContext.current
        val view = remember { View(context) }
        CompositionLocalProvider(LocalView provides view, content = content)
    }
}
