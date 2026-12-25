// v2026.12.25
package java.util.function

fun interface Consumer<T> {
    fun accept(what: T)
}

fun interface Supplier<T> {
    fun get(): T
}

fun interface Predicate<T> {
    fun test(what: T): Boolean
}
