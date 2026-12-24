// v2026.12.24
package art.kquinn.kuephotos

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Process
import java.security.MessageDigest

/**
 * This app's panels, for KuePhone to draw on the home screen (KuePhone's AppPanels has the contract): `panels` lists
 * them, `panel/<id>` is what one shows now, and `call("act", action)` does a button's job without opening the app.
 * Answers only the Kue apps: signed with this app's key, or with the Kue key KuePhone is signed with ([KUE_KEY]).
 */
class KuePanelProvider : ContentProvider() {
    override fun onCreate() = true

    private fun allowed(): Boolean {
        val context = context ?: return false
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        val pm = context.packageManager
        if (pm.checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH) return true
        return pm.getPackagesForUid(uid).orEmpty().any { p ->
            runCatching {
                    @Suppress("DEPRECATION")
                    val certs =
                        if (Build.VERSION.SDK_INT >= 28)
                            pm.getPackageInfo(p, PackageManager.GET_SIGNING_CERTIFICATES)
                                .signingInfo
                                ?.apkContentsSigners
                        else pm.getPackageInfo(p, PackageManager.GET_SIGNATURES).signatures
                    certs.orEmpty().any { sha256(it.toByteArray()) == KUE_KEY }
                }
                .getOrDefault(false)
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        if (!allowed()) throw SecurityException("Kue apps only")
        val context = requireNotNull(context)
        val parts = uri.pathSegments
        return when (parts.firstOrNull()) {
            "panels" ->
                MatrixCursor(arrayOf("id", "name")).apply {
                    for ((id, name) in KuePanels.list(context)) addRow(arrayOf<Any>(id, name))
                }
            "panel" ->
                MatrixCursor(arrayOf("kind", "text", "detail", "action")).apply {
                    for (r in
                        runCatching { KuePanels.rows(context, parts.getOrNull(1).orEmpty()) }
                            .getOrDefault(emptyList())) addRow(arrayOf<Any>(r.kind, r.text, r.detail, r.action))
                }
            else -> MatrixCursor(arrayOf("id"))
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!allowed()) throw SecurityException("Kue apps only")
        if (method != "act") return null
        val said = runCatching {
            KuePanels.act(requireNotNull(context), arg.orEmpty())
        }
            .getOrElse { "That didn't work" }
        return Bundle().apply { if (said != null) putString("say", said) }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        /** The SHA-256 of the certificate KuePhone and most Kue apps are signed with. */
        const val KUE_KEY = "da42e4b09f4586cadee0fc8c3450189352851a96a22b6a5399529f66691a98f7"

        /** The word KuePhone's panels open this app with, and where to (after "open:"). */
        const val OPEN = "art.kquinn.kue.OPEN"

        private fun sha256(b: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    }
}

/** One row of a panel: "title", "number", "line" or "button"; its words, a detail at the end, and what a tap does. */
data class PanelRow(val kind: String, val text: String, val detail: String = "", val action: String = "")
