// v2026.12.30
package androidx.compose.foundation

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates

/** On Android, keeps the phone's own Back swipe off part of the screen's edge. An iPhone leaves its edges to the app. */
fun Modifier.systemGestureExclusion(exclusion: (LayoutCoordinates) -> Rect): Modifier = this
