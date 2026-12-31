// v2026.12.31
package kotlinx.coroutines.tasks

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c -> told { r -> if (c.isActive) c.resumeWith(r) } }
