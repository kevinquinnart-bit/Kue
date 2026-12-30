// v2026.12.30
package android.graphics.drawable

import android.graphics.Bitmap

/** A picture of its own size or none. An iPhone gives none from another app. */
abstract class Drawable {
    abstract fun bitmap(width: Int, height: Int): Bitmap
}

/** One colour all over. */
class ColorDrawable(val color: Int) : Drawable() {
    override fun bitmap(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
}
