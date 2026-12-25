// v2026.12.25
package com.hierynomus.msdtyp

/** A time as Windows counts it: ten-millionths of a second since 1601. */
class FileTime(val windowsTimeStamp: Long) {
    fun toEpochMillis(): Long = windowsTimeStamp / 10_000L - 11_644_473_600_000L
}
