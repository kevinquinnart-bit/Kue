// v2026.12.30
package art.kquinn.kueapp

import android.content.Context
import android.net.Uri

/** An iPhone lets no app look at what another has, so the audiobooks aren't on KueBooks' shelf there. */
object BookShelfProvider {
    const val LISTEN = "art.kquinn.kuesounds.LISTEN"
    const val BOOK = "book"

    fun shelf(@Suppress("UNUSED_PARAMETER") context: Context): Uri = Uri.EMPTY
}
