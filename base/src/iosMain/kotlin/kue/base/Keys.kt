// v2026.12.25
package kue.base

import android.view.KeyEvent
import androidx.compose.ui.input.key.KeyEvent as Pressed

/** Android's own form of a button press, which the page's code asks for its number and how long it has been held. */
val Pressed.asAndroid: KeyEvent
    get() = KeyEvent()
