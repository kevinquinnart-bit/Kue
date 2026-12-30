// v2026.12.30
package art.kquinn.kueapp

import android.content.Context

/** An iPhone lets no app read another's notices, so payments come from statements and by hand. */
object NoticeListener {
    fun allowed(context: Context): Boolean = false

    fun appName(context: Context, pkg: String): String = pkg
}
