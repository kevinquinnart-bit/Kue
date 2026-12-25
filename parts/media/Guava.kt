// v2026.12.25
package com.google.common.util.concurrent

import java.lang.Runnable
import java.util.concurrent.Executor

/** An answer that is here already, as everything is in the one app. */
class ListenableFuture<T> internal constructor(private val answer: Result<T>) {
    val isDone: Boolean
        get() = true

    val isCancelled: Boolean
        get() = false

    fun get(): T = answer.getOrThrow()

    fun addListener(then: Runnable, by: Executor) = by.execute(then)

    fun cancel(now: Boolean): Boolean = false
}

object Futures {
    fun <T> immediateFuture(answer: T): ListenableFuture<T> = ListenableFuture(Result.success(answer))

    fun <T> immediateFailedFuture(why: Throwable): ListenableFuture<T> = ListenableFuture(Result.failure(why))

    fun <A, B> transform(from: ListenableFuture<A>, how: (A) -> B, by: Executor): ListenableFuture<B> =
        ListenableFuture(runCatching { how(from.get()) })
}

object MoreExecutors {
    fun directExecutor(): Executor = Executor { it.run() }
}
