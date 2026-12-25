// v2026.12.25
package java.util.concurrent

/** Something being found out on another thread, to be asked for when it is wanted. */
class CompletableFuture<T> private constructor(private val by: Future<T>) {
    fun get(): T = by.get()

    fun get(wait: Long, unit: TimeUnit): T = by.get(wait, unit)

    fun join(): T = by.get()

    companion object {
        private val many by lazy { Executors.newCachedThreadPool() }

        fun <T> supplyAsync(what: () -> T): CompletableFuture<T> = CompletableFuture(many.submit(Callable { what() }))

        fun <T> supplyAsync(what: () -> T, by: ExecutorService): CompletableFuture<T> =
            CompletableFuture(by.submit(Callable { what() }))
    }
}
