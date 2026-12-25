// v2026.12.25
package kue.base

/** Who hears a swipe back from the edge of the screen: the last one to ask that is listening. */
object BackStack {
    class Ear(var on: Boolean, var hear: () -> Unit)

    private val all = ArrayList<Ear>()

    fun add(ear: Ear) {
        all += ear
    }

    fun drop(ear: Ear) {
        all -= ear
    }

    val waiting: Boolean
        get() = all.any { it.on }

    fun go(): Boolean {
        val ear = all.lastOrNull { it.on } ?: return false
        ear.hear()
        return true
    }
}
