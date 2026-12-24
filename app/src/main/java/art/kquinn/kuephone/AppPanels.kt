// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Panels from the other Kue apps. Each Kue app that has any answers at `content://<its package>.panel`, and only to
 * apps signed with the Kue key, so nothing else on the phone can read them. KuePhone draws them as it draws its own
 * panels.
 *
 * The plain contract, the same in every Kue app:
 * - `panels`: one row for each panel it offers: `id`, `name`.
 * - `panel/<id>`: what the panel shows now, one row each: `kind` ("title", "number", "line" or "button"), `text`,
 *   `detail`, `action`.
 * - A tap on a row with an action: "open:<where>" opens the app there (it reads [OPEN] from its starting intent);
 *   anything else is done by the app without opening, through `call("act", action)`, which may answer `say` (a line to
 *   show) and always leaves the panel to be read again.
 *
 * A panel is known in the layout by its [key]: "app:<package>/<id>".
 */
object AppPanels {
    /** The word a Kue app reads from its starting intent to open at the right place. */
    const val OPEN = "art.kquinn.kue.OPEN"

    /** One panel another Kue app offers. */
    data class Offer(val pkg: String, val id: String, val name: String, val app: String) {
        val key: String
            get() = "app:$pkg/$id"
    }

    /** One row of what a panel shows. */
    data class Row(val kind: String, val text: String, val detail: String, val action: String)

    fun isApp(key: String): Boolean = key.startsWith("app:")

    fun pkgOf(key: String): String = key.removePrefix("app:").substringBefore('/')

    fun idOf(key: String): String = key.substringAfter('/')

    /** Names of the panels seen, so a panel keeps its name while its app is busy or gone. */
    private val names = HashMap<String, String>()

    fun name(key: String): String =
        names[key] ?: KueSettings.apps.firstOrNull { it.pkg == pkgOf(key) }?.name ?: "Kue app"

    /** The Kue apps on this phone, other than KuePhone, and their colour. */
    fun installed(context: Context): List<KueSettings.KueApp> =
        KueSettings.apps.filter {
            it.pkg != context.packageName && context.packageManager.getLaunchIntentForPackage(it.pkg) != null
        }

    /** Every panel the Kue apps on this phone offer. Call off the main thread. */
    fun offers(context: Context): List<Offer> =
        installed(context)
            .flatMap { app ->
                runCatching {
                        context.contentResolver
                            .query(Uri.parse("content://" + app.pkg + ".panel/panels"), null, null, null, null)
                            ?.use { c ->
                                val out = ArrayList<Offer>()
                                while (c.moveToNext()) out +=
                                    Offer(
                                        app.pkg,
                                        c.getString(c.getColumnIndexOrThrow("id")),
                                        c.getString(c.getColumnIndexOrThrow("name")),
                                        app.name,
                                    )
                                out
                            }
                            .orEmpty()
                    }
                    .onFailure { Report.note("panels from " + app.name + ": " + it.message) }
                    .getOrDefault(emptyList())
            }
            .onEach { names[it.key] = it.app + ": " + it.name }

    /** What panel [key] shows now; null when its app is gone or won't answer. Call off the main thread. */
    fun read(context: Context, key: String): List<Row>? = runCatching {
        context.contentResolver
            .query(
                Uri.parse("content://" + pkgOf(key) + ".panel/panel/" + Uri.encode(idOf(key))),
                null,
                null,
                null,
                null,
            )
            ?.use { c ->
                fun col(n: String) = c.getColumnIndex(n)
                val out = ArrayList<Row>()
                while (c.moveToNext()) out +=
                    Row(
                        c.getString(col("kind")) ?: "line",
                        c.getString(col("text")).orEmpty(),
                        if (col("detail") >= 0) c.getString(col("detail")).orEmpty() else "",
                        if (col("action") >= 0) c.getString(col("action")).orEmpty() else "",
                    )
                c.extras?.getString("name")?.let { names[key] = it }
                out
            }
    }
        .onFailure { Report.note("panel " + key + ": " + it.message) }
        .getOrNull()

    /**
     * A tap on a row's [action]: opens the app there, or has the app do it. Call off the main thread for the second.
     */
    fun act(context: Context, key: String, action: String): String? {
        val pkg = pkgOf(key)
        if (action.startsWith("open:") || action.isEmpty()) {
            val i =
                context.packageManager.getLaunchIntentForPackage(pkg) ?: return "That app isn't on the phone any more"
            runCatching {
                context.startActivity(
                    i.putExtra(OPEN, action.removePrefix("open:")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return null
        }
        return runCatching {
            context.contentResolver.call(Uri.parse("content://$pkg.panel"), "act", action, Bundle())?.getString("say")
        }
            .onFailure { Report.note("panel act " + key + " " + action + ": " + it.message) }
            .getOrElse { "That didn't work" }
    }

    /** Read again after anything is done, so every copy of a panel shows the change. */
    var changes by mutableIntStateOf(0)
}
