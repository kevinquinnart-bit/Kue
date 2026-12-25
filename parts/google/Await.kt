// v2026.12.25
package kotlinx.coroutines.tasks

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

suspend fun <T> Task<T>.await(): T = withContext(Dispatchers.IO) { work() }
