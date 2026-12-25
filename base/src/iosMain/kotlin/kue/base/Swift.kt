// v2026.12.25
package kue.base

/**
 * The few things only Swift can do on an iPhone, such as a map drawn by a Swift library. The app's own Swift code opens
 * a door for each by name; the app's page asks through the door, and what happens there later is told back by name.
 */
object Swift {
    private val doors = HashMap<String, (List<Any?>) -> Any?>()
    private val heard = HashMap<String, (List<Any?>) -> Unit>()

    fun door(name: String, to: (List<Any?>) -> Any?) {
        doors[name] = to
    }

    fun has(name: String): Boolean = name in doors

    fun ask(name: String, vararg what: Any?): Any? = doors[name]?.invoke(what.toList())

    fun hear(name: String, then: (List<Any?>) -> Unit) {
        heard[name] = then
    }

    fun tell(name: String, what: List<Any?>) = Phone.onMain { heard[name]?.invoke(what) }
}
