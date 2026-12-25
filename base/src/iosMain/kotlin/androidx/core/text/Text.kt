// v2026.12.25
package androidx.core.text

import android.text.Html

object HtmlCompat {
    const val FROM_HTML_MODE_LEGACY = 0
    const val FROM_HTML_MODE_COMPACT = 63

    fun fromHtml(html: String, how: Int) = Html.fromHtml(html, how)
}
