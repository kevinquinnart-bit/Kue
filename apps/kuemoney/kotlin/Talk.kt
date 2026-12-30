// v2026.12.30
package art.kquinn.kueapp

import android.content.Context

/** Which apps' notices are other people's words. An iPhone lets no app read another's, so there are none to judge. */
@Suppress("UNUSED_PARAMETER")
object Talk {
    fun isTalk(context: Context, app: String): Boolean = false

    fun isTexts(context: Context, app: String): Boolean = false

    fun wrote(context: Context, t: Txn): Boolean = false
}
