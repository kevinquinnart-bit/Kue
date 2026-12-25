// v2026.12.25
package art.kquinn.kuesounds

import android.content.Context

/** What was played last, kept as Android's widget keeps it. An iPhone shows what is playing on its lock screen. */
object KueWidget {
    fun show(context: Context, title: String, below: String, playing: Boolean) {
        val p = context.applicationContext.getSharedPreferences("widget", Context.MODE_PRIVATE).edit()
        if (title.isNotEmpty()) p.putString("title", title).putString("below", below)
        p.putBoolean("playing", playing).apply()
    }
}
