// v2026.12.31
package androidx.core.content.res

import android.content.Context
import android.graphics.Letters
import android.graphics.Typeface

object ResourcesCompat {
    /** One of the app's own fonts, for words drawn on a picture. */
    fun getFont(context: Context, id: Int): Typeface? = Letters.own(id)
}
