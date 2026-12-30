// v2026.12.30.2
package art.kquinn.kuemoney

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import java.util.Locale

/**
 * Apps whose notifications are other people's words: mail, chats, browsers, news, shops and house hunting. A sum in one
 * is a price or a headline, not money spent, so none is ever read for payments. A text is read only when it is from a
 * bank by name.
 */
object Talk {
    private val known =
        setOf(
            "com.google.android.gm",
            "com.google.android.gm.lite",
            "com.microsoft.office.outlook",
            "com.yahoo.mobile.client.android.mail",
            "com.samsung.android.email.provider",
            "ch.protonmail.android",
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.magazines",
            "com.google.android.youtube",
            "com.android.vending",
            "com.whatsapp",
            "com.facebook.katana",
            "com.facebook.orca",
            "com.instagram.android",
            "com.ebay.mobile",
            "com.amazon.mShop.android.shopping",
            "com.rightmove.android",
            "com.zoopla.activity",
        )

    /** What such apps are called, for entries kept by name alone. */
    private val names =
        setOf(
            "gmail",
            "outlook",
            "yahoo mail",
            "email",
            "mail",
            "samsung email",
            "proton mail",
            "google",
            "google news",
            "chrome",
            "youtube",
            "whatsapp",
            "facebook",
            "messenger",
            "instagram",
            "ebay",
            "amazon shopping",
            "rightmove",
            "zoopla",
        )

    private val kinds =
        setOf(
            ApplicationInfo.CATEGORY_GAME,
            ApplicationInfo.CATEGORY_AUDIO,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_IMAGE,
            ApplicationInfo.CATEGORY_SOCIAL,
            ApplicationInfo.CATEGORY_NEWS,
            ApplicationInfo.CATEGORY_MAPS,
        )

    /** Whether an app that is no listed bank's is one of these. */
    fun isTalk(context: Context, app: String): Boolean {
        if (Banks.forApp(app) != null || isTexts(context, app)) return false
        return app in known ||
            opens(context, app, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))) ||
            opens(
                context,
                app,
                Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            ) ||
            runCatching { context.packageManager.getApplicationInfo(app, 0).category in kinds }.getOrDefault(false)
    }

    /** Whether an app is one for texts. */
    fun isTexts(context: Context, app: String): Boolean =
        opens(context, app, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))

    /**
     * Whether an entry read from a notification came from one of these, by its app or, where that isn't kept, its name.
     */
    fun wrote(context: Context, t: Txn): Boolean {
        if (t.source != "notice") return false
        if (t.app.isNotEmpty() && Banks.forApp(t.app) != null) return false
        if (t.app.isNotEmpty() && isTalk(context, t.app)) return true
        return t.account.lowercase(Locale.UK).trim() in names
    }

    private fun opens(context: Context, app: String, what: Intent): Boolean = runCatching {
        context.packageManager.queryIntentActivities(what.setPackage(app), 0).isNotEmpty()
    }
        .getOrDefault(false)
}
