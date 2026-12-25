// v2026.12.25
package android.graphics.drawable

import android.graphics.Bitmap

/** A picture from another app, of which an iPhone gives none. */
abstract class Drawable {
    abstract fun bitmap(width: Int, height: Int): Bitmap
}
