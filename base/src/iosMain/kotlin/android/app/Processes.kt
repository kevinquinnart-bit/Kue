// v2026.12.25
package android.app

import java.io.InputStream
import platform.Foundation.NSProcessInfo

/** The app's own running, as much as an iPhone tells of it. */
class ActivityManager {
    class MemoryInfo {
        var totalMem = 0L
        var availMem = 0L
        var threshold = 0L
        var lowMemory = false
    }

    val isLowRamDevice: Boolean
        get() = false

    val memoryClass: Int
        get() = (NSProcessInfo.processInfo.physicalMemory.toLong() / 8 / 1_048_576).toInt()

    val largeMemoryClass: Int
        get() = memoryClass

    fun getMemoryInfo(into: MemoryInfo) {
        into.totalMem = NSProcessInfo.processInfo.physicalMemory.toLong()
        into.availMem = into.totalMem / 4
        into.threshold = into.totalMem / 20
    }

    /** An iPhone keeps why an app was last closed to itself. */
    fun getHistoricalProcessExitReasons(name: String?, process: Int, most: Int): List<ApplicationExitInfo> = emptyList()
}

class ApplicationExitInfo private constructor() {
    val processName = ""
    val reason = REASON_UNKNOWN
    val status = 0
    val timestamp = 0L
    val importance = 0
    val description: String? = null
    val pss = 0L
    val rss = 0L
    val processStateSummary: ByteArray? = null
    val traceInputStream: InputStream? = null

    companion object {
        const val REASON_UNKNOWN = 0
        const val REASON_EXIT_SELF = 1
        const val REASON_SIGNALED = 2
        const val REASON_LOW_MEMORY = 3
        const val REASON_CRASH = 4
        const val REASON_CRASH_NATIVE = 5
        const val REASON_ANR = 6
        const val REASON_INITIALIZATION_FAILURE = 7
        const val REASON_PERMISSION_CHANGE = 8
        const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
        const val REASON_USER_REQUESTED = 10
        const val REASON_USER_STOPPED = 11
        const val REASON_DEPENDENCY_DIED = 12
        const val REASON_OTHER = 13
        const val REASON_FREEZER = 14
        const val REASON_PACKAGE_STATE_CHANGE = 15
        const val REASON_PACKAGE_UPDATED = 16
    }
}

object SearchManager {
    const val QUERY = "query"
}
