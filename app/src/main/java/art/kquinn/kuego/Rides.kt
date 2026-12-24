// v2026.12.24
package art.kquinn.kuego

// Cabs, coaches and turn-by-turn guidance are each company's own app: KueGo opens them with the
// journey filled in where the company allows it (Uber), and copies the destination for pasting where it doesn't
// (Bolt, FREE NOW, Addison Lee, Gett and the coach companies have no public link that fills a route). Nothing calls a
// company's prices: Uber's terms bar price comparison through its API, Bolt has none, FREE NOW's is for partners
// only. The person types back the price they saw and KueGo marks the cheapest.

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri

/** A company with an app: [pkg] its Android app, [web] its website for when the app isn't on the phone. */
data class Firm(val key: String, val name: String, val line: String, val pkg: String, val web: String)

object Rides {
    val cabs =
        listOf(
            Firm("uber", "Uber", "Opens with the route filled in", "com.ubercab", "https://m.uber.com/"),
            Firm("bolt", "Bolt", "Where to is copied, paste it in", "ee.mtakso.client", "https://bolt.eu/en-gb/"),
            Firm(
                "freenow",
                "FREE NOW",
                "Where to is copied, paste it in",
                "taxi.android.client",
                "https://www.free-now.com/uk/",
            ),
            Firm(
                "addison",
                "Addison Lee",
                "Where to is copied, paste it in",
                "com.haulmont.shamrock.android",
                "https://www.addisonlee.com/",
            ),
            Firm(
                "gett",
                "Gett",
                "Black cabs. Where to is copied, paste it in",
                "com.gettaxi.android",
                "https://www.gett.com/uk/",
            ),
        )

    val coaches =
        listOf(
            Firm(
                "natex",
                "National Express",
                "Coaches across Britain",
                "com.utrack.nationalexpress",
                "https://www.nationalexpress.com/",
            ),
            Firm("megabus", "Megabus", "Low-cost coaches", "com.versko.megabusapp", "https://uk.megabus.com/"),
            Firm(
                "flix",
                "FlixBus",
                "Coaches across Britain and Europe",
                "de.flixbus.app",
                "https://www.flixbus.co.uk/",
            ),
        )

    val trains =
        listOf(
            Firm(
                "natrail",
                "National Rail",
                "Train times beyond London",
                "uk.co.nationalrail.google",
                "https://www.nationalrail.co.uk/",
            )
        )

    fun installed(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    /** Uber's own link that opens the app (or its website) with the pick-up and drop-off set. */
    fun uberLink(from: Place, fromPt: Pt?, to: Place, toPt: Pt): Uri =
        Uri.parse("https://m.uber.com/ul/")
            .buildUpon()
            .apply {
                appendQueryParameter("action", "setPickup")
                if (from.here || fromPt == null) appendQueryParameter("pickup", "my_location")
                else {
                    appendQueryParameter("pickup[latitude]", fromPt.lat.toString())
                    appendQueryParameter("pickup[longitude]", fromPt.lon.toString())
                    appendQueryParameter("pickup[nickname]", from.name)
                }
                appendQueryParameter("dropoff[latitude]", toPt.lat.toString())
                appendQueryParameter("dropoff[longitude]", toPt.lon.toString())
                appendQueryParameter("dropoff[nickname]", to.name)
                if (to.line.isNotEmpty()) appendQueryParameter("dropoff[formatted_address]", to.name + ", " + to.line)
            }
            .build()

    /** What is copied for pasting into another company's app: the place's name and its street line. */
    fun pasteText(to: Place): String =
        if (to.line.isNotEmpty() && !to.line.startsWith("Station")) to.name + ", " + to.line.substringBefore(" ·")
        else to.name

    fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("KueGo", text))
    }

    /** Opens a company's app, else its page in the Play Store, else its website. Says what it did in one line. */
    fun open(context: Context, firm: Firm, copied: String = ""): String {
        if (copied.isNotEmpty()) copy(context, copied)
        val launch = context.packageManager.getLaunchIntentForPackage(firm.pkg)
        val tries =
            listOfNotNull(
                launch,
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + firm.pkg)),
                Intent(Intent.ACTION_VIEW, Uri.parse(firm.web)),
            )
        for (i in tries) if (
            runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        ) {
            return when {
                launch == null && i.data?.scheme == "market" ->
                    firm.name + " isn't on this phone. Its page in the Play Store is open."
                copied.isNotEmpty() -> "\"" + copied + "\" copied. Paste it into " + firm.name + "."
                else -> ""
            }
        }
        return "Couldn't open " + firm.name + "."
    }

    /** Opens any link: an app that takes it, else the browser. */
    fun view(context: Context, uri: Uri): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
        .isSuccess

    /** Spoken turn-by-turn guidance in another app, from where you are to [to]. */
    data class Guide(val name: String, val pkg: String, val uri: (Pt, How) -> Uri)

    val guides =
        listOf(
            Guide("Google Maps", "com.google.android.apps.maps") { to, how ->
                Uri.parse(
                    "google.navigation:q=" +
                        to.lat +
                        "," +
                        to.lon +
                        "&mode=" +
                        when (how) {
                            How.WALK -> "w"
                            How.CYCLE -> "b"
                            else -> "d"
                        }
                )
            },
            Guide("Waze", "com.waze") { to, _ ->
                Uri.parse("https://waze.com/ul?ll=" + to.lat + "," + to.lon + "&navigate=yes")
            },
            // Apple's partner (every Kue app is built as if for iPhone too): Apple Maps on the web, the app on an
            // iPhone.
            Guide("Apple Maps", "") { to, how ->
                Uri.parse(
                    "https://maps.apple.com/?daddr=" +
                        to.lat +
                        "," +
                        to.lon +
                        "&dirflg=" +
                        when (how) {
                            How.WALK -> "w"
                            How.CYCLE -> "c"
                            else -> "d"
                        }
                )
            },
        )
}
