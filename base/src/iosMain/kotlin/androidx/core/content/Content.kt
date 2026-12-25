// v2026.12.25
package androidx.core.content

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import java.io.File
import java.util.concurrent.Executor

object ContextCompat {
    const val RECEIVER_EXPORTED = 2
    const val RECEIVER_NOT_EXPORTED = 4

    fun getMainExecutor(context: Context): Executor = context.mainExecutor

    fun checkSelfPermission(context: Context, name: String): Int = context.checkSelfPermission(name)

    fun registerReceiver(context: Context, receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int): Intent? =
        context.registerReceiver(receiver, filter, flags)

    fun startForegroundService(context: Context, intent: Intent) {
        context.startForegroundService(intent)
    }

    fun getColor(context: Context, id: Int): Int = context.getColor(id)
}

/** The address of one of the app's own files, for handing to the share sheet. */
object FileProvider {
    fun getUriForFile(context: Context, authority: String, file: File): Uri = Uri.fromFile(file)
}

inline fun SharedPreferences.edit(commit: Boolean = false, action: SharedPreferences.Editor.() -> Unit) {
    val e = edit()
    action(e)
    if (commit) e.commit() else e.apply()
}
