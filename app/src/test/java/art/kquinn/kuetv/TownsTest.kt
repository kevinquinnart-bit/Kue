// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.RouteInfo
import java.io.File
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Where the TV is: the towns in KueTV, and which one belongs to which home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TownsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val all by lazy { File("src/main/assets/towns.txt").readLines().mapNotNull { Towns.read(it) } }

    private fun found(typed: String, here: String = "GB") = Towns.find(all, typed, here).map { it.words(here) }

    @Test
    fun theListIsWholeAndEveryLineReads() {
        assertEquals(File("src/main/assets/towns.txt").readLines().size, all.size)
        assertTrue(all.count { it.country == "GB" } > 4_000)
        assertTrue(all.count { it.country == "IE" } > 300)
        assertTrue(all.all { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 && it.country.length == 2 })
        assertEquals("kept as it was read", all[500], Towns.read(all[500].line))
    }

    @Test
    fun aTownIsFoundByTheStartOfItsName() {
        assertEquals("Belfast, Northern Ireland", found("belf").first())
        assertEquals("both names for it", "Londonderry, Northern Ireland", found("londonderry").first())
        assertEquals("Derry, Northern Ireland", found("Derry").first())
        assertEquals("Navan, Meath", found("navan", "IE").first())
        assertEquals("the one across the border comes as near", "Navan, Meath, Ireland", found("navan").first())
        assertEquals("the one called just that, not Newport Pagnell", listOf("Newport, Wales", "Newport, Isle of Wight"), found("Newport").take(2))
        assertEquals("Bangor, Gwynedd", found("bangor, gwyn").single())
        assertEquals("Stoke-on-Trent, Stoke-on-Trent".substringBefore(','), found("stoke on tr").first().substringBefore(','))
        assertEquals("no accents needed", "Málaga", found("malaga", "ES").first().substringBefore(','))
        assertTrue(found("b").isEmpty())
        assertTrue(found("BT23 5AB").isEmpty())
        assertEquals("the UK's Boston before America's", "Boston, Lincolnshire", found("boston").first())
        assertEquals("and America's there", "Boston, Massachusetts", found("boston", "US").first())
    }

    private val belfast = "Belfast|Northern Ireland|GB|54.60|-5.93"
    private val navan = "Navan|Meath|IE|53.65|-6.68"

    @Test
    fun eachHomeHasItsOwnTown() {
        val one = Towns.Marks("192.168.1.1", "fe80::1", "home")
        val two = Towns.Marks("192.168.1.1", "fe80::2", "")
        val homes = listOf(Towns.Home(two, navan), Towns.Home(one, belfast))
        assertEquals("Belfast", Towns.town(homes, one, navan)?.name)
        assertEquals("routers of the same address, told apart", "Navan", Towns.town(homes, two, belfast)?.name)
        assertEquals("before its second address is known", "Belfast", Towns.town(listOf(homes[1]), one.copy(six = ""), navan)?.name)
        assertEquals("another home, not answered: the last town", "Navan", Towns.town(homes, Towns.Marks("10.0.0.1"), navan)?.name)
        assertEquals("no network: the last town", "Navan", Towns.town(homes, Towns.Marks(), navan)?.name)
        assertNull("no weather wanted there", Towns.town(listOf(Towns.Home(one, Towns.NONE)), one, navan))
        assertEquals("left for later: the last town", "Navan", Towns.town(listOf(Towns.Home(one, Towns.LATER)), one, navan)?.name)
        assertNull("nobody has said", Towns.town(emptyList(), one, ""))
        assertEquals("kept as written", homes, Towns.homes(Towns.text(homes)))
        assertTrue(Towns.homes("nonsense").isEmpty())
    }

    @Test
    fun whatIsSaidIsKept() {
        assertFalse("a phone isn't asked", Towns.asking(context))
        Shadows.shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        assertNull(Towns.now(context))
        Towns.say(context, Towns.read(navan))
        assertEquals("Navan", Towns.now(context)?.name)
        assertEquals("IE", Towns.country(context))
        assertEquals("IE", AerialLists.country(context))
        assertEquals(listOf("Navan"), Towns.used(context).map { it.name })
    }

    /** The network the TV is on: its router's two addresses, and a VPN beside it or not. */
    private fun network(four: String, six: String, vpn: Boolean = false) {
        val m = context.getSystemService(ConnectivityManager::class.java)
        val shadow = Shadows.shadowOf(m)
        shadow.clearAllNetworks()
        fun add(id: Int, transport: Int, vararg gateways: String) {
            val n = ShadowNetwork.newInstance(id)
            shadow.addNetwork(n, null)
            val can = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(can).addTransportType(transport)
            shadow.setNetworkCapabilities(n, can)
            val links = LinkProperties()
            for (g in gateways) {
                val made = RouteInfo::class.java.getDeclaredConstructor(IpPrefix::class.java, InetAddress::class.java, String::class.java)
                made.isAccessible = true
                val any = IpPrefix::class.java.getDeclaredConstructor(InetAddress::class.java, Int::class.java)
                any.isAccessible = true
                val zero = InetAddress.getByName(if (':' in g) "::" else "0.0.0.0")
                val route = made.newInstance(any.newInstance(zero, 0), InetAddress.getByName(g), null)
                LinkProperties::class.java.getMethod("addRoute", RouteInfo::class.java).invoke(links, route)
            }
            shadow.setLinkProperties(n, links)
        }
        if (vpn) add(1, NetworkCapabilities.TRANSPORT_VPN, "10.8.0.1")
        add(2, NetworkCapabilities.TRANSPORT_WIFI, four, six)
    }

    /** A TV carried from Belfast to Navan and back: asked once in each, and right by itself after that. */
    @Test
    fun aTvThatMovesIsAskedOnceInEachHome() {
        Shadows.shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        network("192.168.1.1", "fe80::aaaa")
        assertTrue(Towns.asking(context))
        Towns.say(context, Towns.read(belfast))
        assertFalse(Towns.asking(context))
        assertEquals("Belfast", Towns.now(context)?.name)
        network("192.168.1.1", "fe80::aaaa", vpn = true)
        assertFalse("a VPN isn't another home", Towns.asking(context))
        network("192.168.1.1", "fe80::bbbb")
        assertTrue("the same kind of router somewhere else is", Towns.asking(context))
        Towns.say(context, Towns.read(navan))
        assertEquals("Navan", Towns.now(context)?.name)
        assertEquals("IE", Towns.country(context))
        network("192.168.1.1", "fe80::aaaa")
        assertFalse(Towns.asking(context))
        assertEquals("Belfast", Towns.now(context)?.name)
        assertEquals("GB", Towns.country(context))
        assertEquals(listOf("Navan", "Belfast"), Towns.used(context).map { it.name })
        network("192.168.0.1", "fe80::cccc")
        Towns.say(context, null)
        assertFalse("not now is an answer", Towns.asking(context))
        assertEquals("Navan", Towns.now(context)?.name)
    }

    @Test
    fun withNoTownTheCountryIsWhereItWasLastFoundOrItsClocks() {
        val was = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Dublin"))
            assertEquals("IE", Towns.country(context))
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/London"))
            assertEquals("GB", Towns.country(context))
            context.getSharedPreferences("aerial", Context.MODE_PRIVATE).edit().putString("where", "IE").commit()
            assertEquals("IE", Towns.country(context))
        } finally {
            java.util.TimeZone.setDefault(was)
        }
    }
}
