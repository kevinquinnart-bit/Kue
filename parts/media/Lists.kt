// v2026.12.25
package com.google.common.collect

/** A list that doesn't change. */
class ImmutableList<T> private constructor(private val all: List<T>) : List<T> by all {
    override fun toString(): String = all.toString()

    companion object {
        fun <T> of(vararg all: T): ImmutableList<T> = ImmutableList(all.toList())

        fun <T> copyOf(all: Collection<T>): ImmutableList<T> = ImmutableList(all.toList())
    }
}
