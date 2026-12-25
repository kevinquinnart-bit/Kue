// v2026.12.25
package androidx.core.graphics.drawable

import android.graphics.Bitmap
import android.graphics.drawable.Drawable

fun Drawable.toBitmap(width: Int, height: Int): Bitmap = bitmap(width, height)
