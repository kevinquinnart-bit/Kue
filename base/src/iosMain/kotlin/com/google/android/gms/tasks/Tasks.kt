// v2026.12.31
package com.google.android.gms.tasks

import java.lang.Thread
import kotlinx.coroutines.CancellationException
import kue.base.Phone
import kue.base.synchronized

/**
 * Work that gives an answer later. It is begun when somebody first waits for its answer, away from the page, and the
 * page's own listeners are told on the page.
 */
class Task<T> private constructor(private val begin: ((Result<T>) -> Unit) -> Unit, unused: Unit) {
    constructor(work: () -> T) : this({ done -> Thread { done(runCatching(work)) }.start() }, Unit)

    private var answer: Result<T>? = null
    private var begun = false
    private val waiting = ArrayList<(Result<T>) -> Unit>()

    /** [then] is told the answer wherever it comes. */
    fun told(then: (Result<T>) -> Unit) {
        val known = synchronized(waiting) { answer.also { if (it == null) waiting += then } }
        if (known != null) return then(known)
        if (synchronized(waiting) { begun.also { begun = true } }) return
        begin { r ->
            val all =
                synchronized(waiting) {
                    answer = r
                    waiting.toList().also { waiting.clear() }
                }
            for (w in all) w(r)
        }
    }

    val isComplete: Boolean
        get() = synchronized(waiting) { answer != null }

    val isSuccessful: Boolean
        get() = synchronized(waiting) { answer?.isSuccess == true }

    val result: T
        get() = synchronized(waiting) { answer }!!.getOrThrow()

    val exception: Throwable?
        get() = synchronized(waiting) { answer }?.exceptionOrNull()

    fun addOnSuccessListener(then: (T) -> Unit): Task<T> = apply { told { r -> r.onSuccess { Phone.onMain { then(it) } } } }

    fun addOnFailureListener(then: (Throwable) -> Unit): Task<T> = apply {
        told { r -> r.exceptionOrNull()?.let { if (it !is CancellationException) Phone.onMain { then(it) } } }
    }

    fun addOnCanceledListener(then: () -> Unit): Task<T> = apply {
        told { r -> if (r.exceptionOrNull() is CancellationException) Phone.onMain { then() } }
    }

    fun addOnCompleteListener(then: (Task<T>) -> Unit): Task<T> = apply { told { Phone.onMain { then(this) } } }

    companion object {
        /** Something that says itself when it is done, such as a page the person answers. */
        fun <T> later(begin: ((Result<T>) -> Unit) -> Unit): Task<T> = Task(begin, Unit)
    }
}
