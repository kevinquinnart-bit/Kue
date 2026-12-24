// v2026.12.24
package art.kquinn.kuephone

/**
 * Which apps are new to KuePhone, and which of them get an icon on the home screen. Every app already dealt with is
 * remembered, so one put on while KuePhone wasn't running is still found at the next start. Pure Kotlin, so it is
 * tested on a computer.
 */
object NewApps {
    /** One app: its key, its package, whether it is in the work profile, and whether it is new and not opened yet. */
    data class App(val key: String, val pkg: String, val other: Boolean = false, val unopened: Boolean = false)

    /**
     * [fresh] the apps to put in folders ([everything]: every app in none, the first time), [icons] the ones to get an
     * icon.
     */
    data class Plan(val fresh: List<String>, val icons: List<String>, val everything: Boolean)

    /**
     * [known] is every app dealt with before (null the first time), [first] whether the first profile's home screen is
     * showing, [added] the package just put on. While another profile shows, only that one app goes on it. On the
     * [simple] home screen nothing is put: a new app is in All apps, and is filed when another home screen is back.
     */
    fun plan(all: List<App>, known: Set<String>?, first: Boolean, added: String?, simple: Boolean = false): Plan {
        if (simple) return Plan(emptyList(), emptyList(), false)
        val fresh =
            when {
                !first -> all.filter { it.pkg == added }
                known == null -> all.filter { it.unopened || it.pkg == added }
                else -> all.filter { it.key !in known }
            }
        // One icon for each app new to the phone. An update that only renames an app's opening screen isn't a new app.
        val had = if (first) known.orEmpty().map { it.substringBefore('/') }.toSet() else emptySet()
        val icons = fresh.filter { !it.other && it.pkg !in had }.distinctBy { it.pkg }
        return Plan(fresh.map { it.key }, icons.map { it.key }, first && known == null)
    }
}
