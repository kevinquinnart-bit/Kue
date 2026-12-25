// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Asking the other device over the home network, with a VPN on here or not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeNetworkTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val connections = app.getSystemService(ConnectivityManager::class.java)
    private val before = PhoneSetup.app

    @Before
    fun nothingOn() {
        PhoneSetup.app = app
        shadowOf(connections).clearAllNetworks()
    }

    @After
    fun asItWas() {
        PhoneSetup.app = before
    }

    private fun turnOn(id: Int, transport: Int, address: String): Network {
        val network = ShadowNetwork.newInstance(id)
        val can = ShadowNetworkCapabilities.newInstance()
        shadowOf(can).addTransportType(transport)
        val at =
            ReflectionHelpers.callConstructor(
                LinkAddress::class.java,
                ClassParameter.from(InetAddress::class.java, InetAddress.getByName(address)),
                ClassParameter.from(Int::class.javaPrimitiveType, 24),
            )
        shadowOf(connections).addNetwork(network, null)
        shadowOf(connections).setNetworkCapabilities(network, can)
        shadowOf(connections).setLinkProperties(network, LinkProperties().apply { setLinkAddresses(listOf(at)) })
        return network
    }

    @Test
    fun aVpnWithOnlyThePlayersInItChangesNothingForKueTv() {
        val wifi = turnOn(2, NetworkCapabilities.TRANSPORT_WIFI, "192.168.1.50")
        turnOn(3, NetworkCapabilities.TRANSPORT_VPN, "10.87.0.2")
        assertEquals("another VPN: the Wi-Fi beside it", wifi, PhoneSetup.besideVpn())
        val told = Triple("192.168.1.60", PhoneLink.PORT, setOf("ie.rte.player.tv"))
        ReflectionHelpers.setStaticField(PhoneLink::class.java, "told", told)
        try {
            assertNull("the players' own: as usual", PhoneSetup.besideVpn())
        } finally {
            ReflectionHelpers.setStaticField(PhoneLink::class.java, "told", null)
        }
        assertEquals("192.168.1.50", PhoneSetup.localAddress())
    }

    @Test
    fun withAVpnOnTheHomeNetworkBesideItIsUsed() {
        val mobile = turnOn(1, NetworkCapabilities.TRANSPORT_CELLULAR, "10.20.30.40")
        val wifi = turnOn(2, NetworkCapabilities.TRANSPORT_WIFI, "192.168.1.50")
        assertEquals("192.168.1.50", PhoneSetup.localAddress())
        assertNull("with no VPN, as usual", PhoneSetup.besideVpn())
        turnOn(3, NetworkCapabilities.TRANSPORT_VPN, "10.8.0.2")
        assertEquals("192.168.1.50", PhoneSetup.localAddress())
        assertEquals(wifi, PhoneSetup.besideVpn())
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                while (!server.isClosed) runCatching {
                    server.accept().use { c ->
                        c.getInputStream().bufferedReader().readLine()
                        c.getOutputStream().write("HTTP/1.1 200 X\r\nContent-Length: 5\r\n\r\nhello".toByteArray())
                    }
                }
            }
            assertEquals(200 to "hello", Neighbours.ask("127.0.0.1", server.localPort, "/hello", 1_000))
        }
        assertEquals("asked over the Wi-Fi", 1, shadowOf(wifi).boundSocketCount())
        assertEquals(0, shadowOf(mobile).boundSocketCount())
    }
}
