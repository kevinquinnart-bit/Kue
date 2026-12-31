// v2026.12.31
package art.kquinn.kuehome

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * What KueHome shows on KuePhone's home screen (see [KuePanelProvider]): "Lights", each light on or off (tap one to
 * switch it), then All on and All off. Done from the home screen without opening KueHome, as the timers do.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("lights" to "Lights")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "lights") return emptyList()
        val lights = Lights.load(context)
        if (lights.isEmpty()) return listOf(PanelRow("line", "No lights yet", "Add one", "open:"))
        return buildList {
            for (l in lights.take(4)) add(PanelRow("line", l.name, if (l.on) "On" else "Off", "toggle:" + l.address))
            if (lights.size > 4) add(PanelRow("line", "+" + (lights.size - 4) + " more", "", "open:"))
            add(PanelRow("button", "All on", "", "all:on"))
            add(PanelRow("button", "All off", "", "all:off"))
        }
    }

    /** A light switched, or all of them, by Bluetooth from here; what happened in a few words. */
    fun act(context: Context, action: String): String? {
        val app = context.applicationContext
        Report.init(app)
        val lights = Lights.load(app)
        val (which, on) =
            when {
                action.startsWith("toggle:") ->
                    lights
                        .filter { it.address == action.removePrefix("toggle:") }
                        .let { l -> l to !(l.firstOrNull()?.on ?: false) }
                action == "all:on" -> lights.filter { it.isLight } to true
                action == "all:off" -> lights.filter { it.isLight } to false
                else -> return null
            }
        if (which.isEmpty()) return null
        val done = runBlocking {
            withContext(Dispatchers.IO) { Ble.sendNow(app, which.map { it to Protocol.power(it.kind, on) }) }
        }
        val updated = lights.map { if (it.address in done) it.copy(on = on) else it }
        Lights.save(app, updated)
        // KueHome open too: its screen shows the change (on its own thread).
        Handler(Looper.getMainLooper()).post {
            if (Lights.list.isNotEmpty())
                for (i in Lights.list.indices) updated
                    .firstOrNull { it.address == Lights.list[i].address }
                    ?.let { Lights.list[i] = it }
        }
        // Let go straight away, so the remote or another phone can reach them.
        if (!Lights.inFront) for (a in done) Ble.drop(a)
        Report.note(
            "from KuePhone: " + which.joinToString { it.name } + (if (on) " on" else " off") + ", reached " + done.size
        )
        val missed = which.size - done.size
        return when {
            missed == 0 && which.size == 1 -> which[0].name + (if (on) " on" else " off")
            missed == 0 -> if (on) "Lights on" else "Lights off"
            done.isEmpty() ->
                "Couldn't reach " +
                    (if (which.size == 1) which[0].name else "the lights") +
                    ". Is Bluetooth on and are they in range?"
            else -> "Couldn't reach " + missed + " of them"
        }
    }
}
