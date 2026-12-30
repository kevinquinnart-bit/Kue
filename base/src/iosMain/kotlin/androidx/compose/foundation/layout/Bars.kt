// v2026.12.30
package androidx.compose.foundation.layout

import androidx.compose.runtime.Composable

/**
 * The room the phone's bars take, whether they show or not. An iPhone's hardly changes: its cut-out and the line at the
 * foot are there with the clock hidden too.
 */
val WindowInsets.Companion.systemBarsIgnoringVisibility: WindowInsets
    @Composable get() = systemBars
