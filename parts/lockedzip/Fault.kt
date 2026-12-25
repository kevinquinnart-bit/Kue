// v2026.12.25
package net.lingala.zip4j.exception

import java.io.IOException

class ZipException(message: String, val type: Type = Type.UNKNOWN) : IOException(message) {
    enum class Type {
        WRONG_PASSWORD,
        CHECKSUM_MISMATCH,
        UNKNOWN,
    }
}
