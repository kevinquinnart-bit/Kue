// v2026.12.25
package com.hierynomus.msfscc.fileinformation

import com.hierynomus.msdtyp.FileTime

class FileStandardInformation(val endOfFile: Long, val isDirectory: Boolean)

class FileAllInformation(val standardInformation: FileStandardInformation)

/** One thing in a folder. */
class FileIdBothDirectoryInformation(
    val fileName: String,
    val endOfFile: Long,
    val fileAttributes: Long,
    val lastWriteTime: FileTime,
    val changeTime: FileTime,
    val creationTime: FileTime,
)
