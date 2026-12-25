// v2026.12.25
package com.google.android.gms.tasks

/** Work that gives an answer later. */
class Task<T> internal constructor(internal val work: () -> T)
