// v2026.12.30
package kotlinx.coroutines.android

import java.lang.System
import kotlinx.coroutines.delay

/** Waits for about as long as one picture is on the screen. */
suspend fun awaitFrame(): Long {
    delay(17)
    return System.nanoTime()
}
