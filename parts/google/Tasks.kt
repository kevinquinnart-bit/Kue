// v2026.12.25
package com.google.android.gms.tasks

/** Work that gives an answer later. */
class Task<T> internal constructor(internal val work: () -> T) {
    private val said by lazy { runCatching(work) }

    /** For work that is done in a moment: it is done here, and [then] told. */
    fun addOnSuccessListener(then: (T) -> Unit): Task<T> = apply { said.onSuccess(then) }

    fun addOnFailureListener(then: (Throwable) -> Unit): Task<T> = apply { said.onFailure(then) }
}
