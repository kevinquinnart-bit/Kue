// v2026.12.25
package kue.base

/** What the person has said the app may do. A part of the base that needs a yes adds its own way of asking. */
object Permissions {
    class Way(val has: () -> Boolean, val refused: () -> Boolean, val ask: ((Boolean) -> Unit) -> Unit)

    val ways =
        hashMapOf(
            "android.permission.POST_NOTIFICATIONS" to
                Way({ Notices.allowed }, { Notices.refused }, { done -> Notices.ask(done) })
        )

    fun has(name: String): Boolean = ways[name]?.has?.invoke() ?: true

    fun refused(name: String): Boolean = ways[name]?.refused?.invoke() ?: false

    /** Asks for each in turn; the ones with nothing to ask are a yes. */
    fun ask(names: List<String>, done: (Map<String, Boolean>) -> Unit) {
        val said = LinkedHashMap<String, Boolean>()
        fun next(i: Int) {
            if (i == names.size) return Phone.onMain { done(said) }
            val way = ways[names[i]]
            if (way == null || way.has()) {
                said[names[i]] = true
                next(i + 1)
            } else
                way.ask {
                    said[names[i]] = it
                    next(i + 1)
                }
        }
        next(0)
    }
}
