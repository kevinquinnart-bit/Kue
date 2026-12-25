// v2026.12.25
package com.hierynomus.msdtyp

enum class AccessMask(internal val bits: Int) {
    GENERIC_READ(0x80000000.toInt()),
    GENERIC_WRITE(0x40000000),
    GENERIC_ALL(0x10000000),
    DELETE(0x00010000),
    FILE_READ_ATTRIBUTES(0x80),
    MAXIMUM_ALLOWED(0x02000000),
}
