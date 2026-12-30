// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Getting away on time. A "time to go" notice has On my way on it; how long after the notice that is pressed is how
 * long this person takes to go once told. The middle of the last ten is put on the front, so the next one comes that
 * much sooner.
 */
object Away {
    /** Minutes from being told to going, the last ten. */
    var late by mutableStateOf<List<Int>>(emptyList())
        private set

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("kue-away", Context.MODE_PRIVATE)
        late = prefs?.getString("late", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }
    }

    /** How many minutes sooner to say it. */
    val sooner: Int
        get() = if (Ways.learns) slack(late) else 0

    /** Gone, [minutes] after being told. */
    fun went(minutes: Int) {
        late = (late + minutes.coerceIn(0, 60)).takeLast(10)
        prefs?.edit()?.putString("late", late.joinToString(","))?.apply()
    }

    fun forget() {
        late = emptyList()
        prefs?.edit()?.remove("late")?.apply()
    }

    /** The middle of [late], half an hour at most; nothing until there are three to go by. Pure, tested. */
    fun slack(late: List<Int>): Int = if (late.size < 3) 0 else late.sorted()[late.size / 2].coerceIn(0, 30)
}
