// v2026.12.25
package java.lang.ref

/** Something known of without keeping it. */
class WeakReference<T : Any>(of: T) {
    private var held: kotlin.native.ref.WeakReference<T>? = kotlin.native.ref.WeakReference(of)

    fun get(): T? = held?.get()

    fun clear() {
        held = null
    }
}
