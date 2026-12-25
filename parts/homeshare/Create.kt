// v2026.12.25
package com.hierynomus.mssmb2

enum class SMB2CreateDisposition(internal val value: Int) {
    FILE_SUPERSEDE(0),
    FILE_OPEN(1),
    FILE_CREATE(2),
    FILE_OPEN_IF(3),
    FILE_OVERWRITE(4),
    FILE_OVERWRITE_IF(5),
}

enum class SMB2CreateOptions(internal val value: Int) {
    FILE_DIRECTORY_FILE(1),
    FILE_WRITE_THROUGH(2),
    FILE_NON_DIRECTORY_FILE(0x40),
    FILE_DELETE_ON_CLOSE(0x1000),
}

enum class SMB2ShareAccess(internal val value: Int) {
    FILE_SHARE_READ(1),
    FILE_SHARE_WRITE(2),
    FILE_SHARE_DELETE(4);

    companion object {
        val ALL: Set<SMB2ShareAccess> = entries.toSet()
    }
}

class SMBApiException(val statusCode: Long, message: String) : RuntimeException(message)
