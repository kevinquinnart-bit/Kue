// v2026.12.25
package com.hierynomus.msfscc

enum class FileAttributes(val value: Long) {
    FILE_ATTRIBUTE_READONLY(1),
    FILE_ATTRIBUTE_HIDDEN(2),
    FILE_ATTRIBUTE_SYSTEM(4),
    FILE_ATTRIBUTE_DIRECTORY(16),
    FILE_ATTRIBUTE_ARCHIVE(32),
    FILE_ATTRIBUTE_NORMAL(128),
}
