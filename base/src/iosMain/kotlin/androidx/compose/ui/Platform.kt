// v2026.12.25
package androidx.compose.ui.platform

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

/** The surroundings a page stands in, as an Android page has them. */
val LocalContext = staticCompositionLocalOf<Context> { kue.base.Phone.activity ?: kue.base.Phone.app }

val LocalView = staticCompositionLocalOf<View> { error("no view here") }

val LocalConfiguration = compositionLocalOf { Configuration() }
