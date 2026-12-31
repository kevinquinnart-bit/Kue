// v2026.12.31
package android.net.nsd

import java.net.InetAddress
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kue.base.Phone
import platform.Foundation.NSData
import platform.Foundation.NSNetService
import platform.Foundation.NSNetServiceBrowser
import platform.Foundation.NSNetServiceBrowserDelegateProtocol
import platform.Foundation.NSNetServiceDelegateProtocol
import platform.darwin.NSObject
import platform.posix.AF_INET
import platform.posix.sockaddr
import platform.posix.sockaddr_in

/** Something on the home network that says what it is. */
class NsdServiceInfo internal constructor(internal val from: NSNetService?) {
    constructor() : this(null)

    var serviceName: String = from?.name.orEmpty()
    var serviceType: String = from?.type?.trimEnd('.').orEmpty()

    /** Where it is, once that has been looked up. */
    var host: InetAddress? = null
    var port: Int = 0
}

/** Finds what says on the home network who it is. The app's Info.plist names each kind it looks for. */
class NsdManager internal constructor() {
    interface DiscoveryListener {
        fun onServiceFound(s: NsdServiceInfo)

        fun onServiceLost(s: NsdServiceInfo)

        fun onDiscoveryStarted(t: String)

        fun onDiscoveryStopped(t: String)

        fun onStartDiscoveryFailed(t: String, e: Int)

        fun onStopDiscoveryFailed(t: String, e: Int)
    }

    interface ResolveListener {
        fun onResolveFailed(i: NsdServiceInfo, e: Int)

        fun onServiceResolved(i: NsdServiceInfo)
    }

    private class Look(val kind: String, val told: DiscoveryListener) : NSObject(), NSNetServiceBrowserDelegateProtocol {
        val by = NSNetServiceBrowser()

        override fun netServiceBrowserWillSearch(browser: NSNetServiceBrowser) = told.onDiscoveryStarted(kind)

        override fun netServiceBrowserDidStopSearch(browser: NSNetServiceBrowser) = told.onDiscoveryStopped(kind)

        override fun netServiceBrowser(browser: NSNetServiceBrowser, didNotSearch: Map<Any?, *>) =
            told.onStartDiscoveryFailed(kind, FAILURE_INTERNAL_ERROR)

        override fun netServiceBrowser(browser: NSNetServiceBrowser, didFindService: NSNetService, moreComing: Boolean) =
            told.onServiceFound(NsdServiceInfo(didFindService))
    }

    private inner class Find(val what: NsdServiceInfo, val told: ResolveListener) : NSObject(), NSNetServiceDelegateProtocol {
        override fun netServiceDidResolveAddress(sender: NSNetService) {
            finding -= this
            val at =
                sender.addresses.orEmpty().firstNotNullOfOrNull { d ->
                    val bytes = (d as? NSData)?.bytes ?: return@firstNotNullOfOrNull null
                    if (bytes.reinterpret<sockaddr>().pointed.sa_family.toInt() != AF_INET) null
                    else bytes.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr
                } ?: return told.onResolveFailed(what, FAILURE_INTERNAL_ERROR)
            what.host = InetAddress.getByAddress(ByteArray(4) { (at shr (8 * it)).toByte() })
            what.port = sender.port.toInt()
            sender.stop()
            told.onServiceResolved(what)
        }

        override fun netService(sender: NSNetService, didNotResolve: Map<Any?, *>) {
            finding -= this
            told.onResolveFailed(what, FAILURE_INTERNAL_ERROR)
        }
    }

    private val looking = ArrayList<Look>()
    private val finding = ArrayList<Find>()

    fun discoverServices(type: String, how: Int, told: DiscoveryListener) = Phone.onMain {
        val l = Look(type, told)
        looking += l
        l.by.delegate = l
        l.by.searchForServicesOfType(type.trimEnd('.') + ".", "local.")
    }

    fun stopServiceDiscovery(told: DiscoveryListener) = Phone.onMain {
        for (l in looking.filter { it.told === told }) {
            looking -= l
            l.by.stop()
        }
    }

    fun resolveService(what: NsdServiceInfo, told: ResolveListener) = Phone.onMain {
        val one = what.from
        if (one == null) told.onResolveFailed(what, FAILURE_INTERNAL_ERROR)
        else {
            val f = Find(what, told)
            finding += f
            one.delegate = f
            one.resolveWithTimeout(2.5)
        }
    }

    companion object {
        const val PROTOCOL_DNS_SD = 1
        const val FAILURE_INTERNAL_ERROR = 0
    }
}
