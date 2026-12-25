// v2026.12.25
package kue.base

/** The rest of the names a line that is added to and taken from at both ends goes by. */
fun <T> ArrayDeque<T>.poll(): T? = removeFirstOrNull()

fun <T> ArrayDeque<T>.pollFirst(): T? = removeFirstOrNull()

fun <T> ArrayDeque<T>.pollLast(): T? = removeLastOrNull()

fun <T> ArrayDeque<T>.peek(): T? = firstOrNull()

fun <T> ArrayDeque<T>.peekFirst(): T? = firstOrNull()

fun <T> ArrayDeque<T>.peekLast(): T? = lastOrNull()

fun <T> ArrayDeque<T>.offer(one: T): Boolean = add(one)

fun <T> ArrayDeque<T>.push(one: T) = addFirst(one)

fun <T> ArrayDeque<T>.pop(): T = removeFirst()
