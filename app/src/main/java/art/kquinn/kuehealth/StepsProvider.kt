// v2026.12.24
package art.kquinn.kuehealth

// The phone's own steps, for KuePhone's card, so both apps settle on one number.

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Today's steps as this phone counted them, hour by hour (start and end in milliseconds, count), read only, and only
 * for the other Kue apps: an app not signed with the Kue key is turned away. The switch in Settings goes with it
 * ("together"), and what the watch's face last said ("face", "faceAt").
 */
class StepsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val context = requireNotNull(context)
        val asking = Binder.getCallingUid()
        if (
            asking != Process.myUid() &&
                context.packageManager.checkSignatures(asking, Process.myUid()) != PackageManager.SIGNATURE_MATCH
        )
            throw SecurityException("Kue apps only")
        WatchKeep.soon(context)
        val together = context.getSharedPreferences("health", Context.MODE_PRIVATE).getBoolean("together", true)
        val out = MatrixCursor(arrayOf("start", "end", "count"))
        out.extras =
            Bundle().apply {
                putBoolean("together", together)
                WatchKeep.face(context)?.let {
                    putLong("face", it.bpm)
                    putLong("faceAt", it.at.toEpochMilli())
                }
            }
        if (!together) return out
        val from = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
        val mine = runBlocking {
            withTimeoutOrNull(3_000) { PhoneSteps.read(context, from, Instant.now(), start = false) }
        }
            .orEmpty()
        for (p in mine) out.addRow(arrayOf<Any>(p.start.toEpochMilli(), p.end.toEpochMilli(), p.count))
        return out
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
