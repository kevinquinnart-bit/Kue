// v2026.12.25
package art.kquinn.kuesounds

import android.content.Context

object KueWidgets {
    /** Opens KueSounds on one of the sleep sounds parts ("sleep", "relax", "focus", "meditate"). */
    const val OPEN_RELAX = "art.kquinn.kuesounds.OPEN_RELAX"

    /** Keeps the next three things to play. */
    fun showQueue(context: Context, next: List<String>) =
        context.applicationContext
            .getSharedPreferences("widget", Context.MODE_PRIVATE)
            .edit()
            .putString("next", next.take(3).joinToString("\n"))
            .apply()
}
