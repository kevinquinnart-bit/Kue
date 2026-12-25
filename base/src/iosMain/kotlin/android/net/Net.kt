// v2026.12.25
package android.net

import android.os.Parcelable
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kue.base.percent
import kue.base.unpercent
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_t
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create

private val shape =
    Regex(
        "^(?:([a-zA-Z][a-zA-Z0-9+.-]*):)?(?://([^/?#]*))?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?",
        RegexOption.DOT_MATCHES_ALL,
    )

/** An address: of a page, a file or anything else that has one. */
class Uri private constructor(private val text: String) : Parcelable, Comparable<Uri> {
    private val m = shape.find(text)!!
    val scheme: String? = m.groups[1]?.value
    val encodedAuthority: String? = m.groups[2]?.value
    val encodedPath: String? = m.groupValues[3].ifEmpty { if (encodedAuthority != null) "" else null }
    val encodedQuery: String? = m.groups[4]?.value
    val encodedFragment: String? = m.groups[5]?.value

    val authority: String?
        get() = encodedAuthority?.let { decode(it) }

    val userInfo: String?
        get() = encodedAuthority?.let { if ('@' in it) decode(it.substringBeforeLast('@')) else null }

    val host: String?
        get() = encodedAuthority?.substringAfterLast('@')?.replace(Regex(":\\d+$"), "")?.let { decode(it) }

    val port: Int
        get() = encodedAuthority?.let { Regex(":(\\d+)$").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: -1

    val path: String?
        get() = if (isOpaque) null else encodedPath?.let { decode(it) }

    val query: String?
        get() = if (isOpaque) null else encodedQuery?.let { decode(it) }

    val fragment: String?
        get() = encodedFragment?.let { decode(it) }

    val isOpaque: Boolean
        get() = scheme != null && encodedAuthority == null && !m.groupValues[3].startsWith("/")

    val isHierarchical: Boolean
        get() = !isOpaque

    val isAbsolute: Boolean
        get() = scheme != null

    val isRelative: Boolean
        get() = scheme == null

    val encodedSchemeSpecificPart: String
        get() = text.substringBefore('#').removePrefix((scheme ?: "") + if (scheme != null) ":" else "")

    val schemeSpecificPart: String
        get() = decode(encodedSchemeSpecificPart)

    val pathSegments: List<String>
        get() =
            if (isOpaque) emptyList() else (encodedPath ?: "").split('/').filter { it.isNotEmpty() }.map { decode(it) }

    val lastPathSegment: String?
        get() = pathSegments.lastOrNull()

    val queryParameterNames: Set<String>
        get() = pairs().map { it.first }.toSet()

    private fun pairs(): List<Pair<String, String>> =
        (encodedQuery ?: "")
            .split('&')
            .filter { it.isNotEmpty() }
            .map {
                unpercent(it.substringBefore('='), true) to unpercent(it.substringAfter('=', ""), true)
            }

    fun getQueryParameter(name: String): String? = pairs().firstOrNull { it.first == name }?.second

    fun getQueryParameters(name: String): List<String> = pairs().filter { it.first == name }.map { it.second }

    fun getBooleanQueryParameter(name: String, other: Boolean): Boolean =
        getQueryParameter(name)?.let { it != "false" && it != "0" } ?: other

    fun buildUpon(): Builder =
        Builder().also { b ->
            b.scheme(scheme)
            b.encodedAuthority(encodedAuthority)
            b.encodedPath(encodedPath)
            b.encodedQuery(encodedQuery)
            b.encodedFragment(encodedFragment)
        }

    override fun compareTo(other: Uri): Int = text.compareTo(other.text)

    override fun equals(other: Any?): Boolean = other is Uri && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = text

    class Builder {
        private var scheme: String? = null
        private var authority: String? = null
        private var path: String? = null
        private var query: String? = null
        private var fragment: String? = null

        fun scheme(to: String?): Builder = apply { scheme = to }

        fun authority(to: String?): Builder = apply { authority = to?.let { encode(it, ":@") } }

        fun encodedAuthority(to: String?): Builder = apply { authority = to }

        fun path(to: String?): Builder = apply { path = to?.let { encode(it, "/") } }

        fun encodedPath(to: String?): Builder = apply { path = to }

        fun appendPath(more: String): Builder = apply { path = (path ?: "").trimEnd('/') + "/" + encode(more) }

        fun appendEncodedPath(more: String): Builder = apply { path = (path ?: "").trimEnd('/') + "/" + more }

        fun query(to: String?): Builder = apply { query = to?.let { encode(it, "=&") } }

        fun encodedQuery(to: String?): Builder = apply { query = to }

        fun clearQuery(): Builder = apply { query = null }

        fun appendQueryParameter(name: String, value: String?): Builder = apply {
            val more = encode(name) + "=" + encode(value ?: "null")
            query = if (query.isNullOrEmpty()) more else "$query&$more"
        }

        fun fragment(to: String?): Builder = apply { fragment = to?.let { encode(it) } }

        fun encodedFragment(to: String?): Builder = apply { fragment = to }

        fun build(): Uri {
            val p = path ?: ""
            return Uri(
                (scheme?.let { "$it:" } ?: "") +
                    (authority?.let { "//$it" } ?: "") +
                    (if (authority != null && p.isNotEmpty() && !p.startsWith("/")) "/$p" else p) +
                    (query?.let { "?$it" } ?: "") +
                    (fragment?.let { "#$it" } ?: "")
            )
        }

        override fun toString(): String = build().toString()
    }

    companion object {
        val EMPTY = Uri("")

        fun parse(text: String): Uri = Uri(text)

        fun fromFile(file: File): Uri = Uri("file://" + kue.base.escapePath(file.absolutePath))

        fun fromParts(scheme: String, part: String, fragment: String?): Uri =
            Uri(scheme + ":" + encode(part) + (fragment?.let { "#" + encode(it) } ?: ""))

        fun withAppendedPath(uri: Uri, path: String): Uri = uri.buildUpon().appendEncodedPath(path).build()

        fun encode(text: String?): String = encode(text, "")

        fun encode(text: String?, keep: String?): String = percent(text ?: "", "!*'()" + (keep ?: ""))

        fun decode(text: String): String = unpercent(text, false)
    }
}

/** The way to the internet the phone has now, kept up to date by the phone. */
class ConnectivityManager internal constructor() {
    val activeNetwork: Network?
        get() = Way.now?.let { Network }

    fun getNetworkCapabilities(network: Network?): NetworkCapabilities? = Way.now

    val isActiveNetworkMetered: Boolean
        get() = Way.now?.metered ?: false

    val activeNetworkInfo: NetworkInfo?
        get() = Way.now?.let { NetworkInfo(true) }

    fun registerDefaultNetworkCallback(told: NetworkCallback) = Way.tell(told)

    fun registerNetworkCallback(which: NetworkRequest, told: NetworkCallback) = Way.tell(told)

    fun unregisterNetworkCallback(told: NetworkCallback) = Way.hush(told)

    open class NetworkCallback {
        open fun onAvailable(network: Network) {}

        open fun onLost(network: Network) {}

        open fun onUnavailable() {}

        open fun onCapabilitiesChanged(network: Network, now: NetworkCapabilities) {}
    }
}

object Network

class NetworkInfo internal constructor(val isConnected: Boolean) {
    val isConnectedOrConnecting: Boolean
        get() = isConnected
}

class NetworkRequest {
    class Builder {
        fun addCapability(which: Int): Builder = this

        fun addTransportType(which: Int): Builder = this

        fun build(): NetworkRequest = NetworkRequest()
    }
}

class NetworkCapabilities internal constructor(private val kinds: Set<Int>, internal val metered: Boolean) {
    fun hasTransport(kind: Int): Boolean = kind in kinds

    val signalStrength: Int
        get() = Int.MIN_VALUE

    fun hasCapability(which: Int): Boolean = which != NET_CAPABILITY_NOT_METERED || !metered

    companion object {
        const val TRANSPORT_CELLULAR = 0
        const val TRANSPORT_WIFI = 1
        const val TRANSPORT_ETHERNET = 3
        const val TRANSPORT_VPN = 4
        const val NET_CAPABILITY_INTERNET = 12
        const val NET_CAPABILITY_NOT_METERED = 11
        const val NET_CAPABILITY_VALIDATED = 16
    }
}

internal object Way {
    var now: NetworkCapabilities? = NetworkCapabilities(setOf(NetworkCapabilities.TRANSPORT_WIFI), false)
        private set

    private val told = CopyOnWriteArrayList<ConnectivityManager.NetworkCallback>()

    fun start() {
        val watch = nw_path_monitor_create()
        nw_path_monitor_set_queue(watch, dispatch_queue_create("kue.way", null))
        nw_path_monitor_set_update_handler(watch) { path -> changed(path) }
        nw_path_monitor_start(watch)
    }

    private fun changed(path: nw_path_t) {
        val was = now
        now =
            if (nw_path_get_status(path) != nw_path_status_satisfied) null
            else {
                val kinds = HashSet<Int>()
                if (nw_path_uses_interface_type(path, nw_interface_type_wifi))
                    kinds += NetworkCapabilities.TRANSPORT_WIFI
                if (nw_path_uses_interface_type(path, nw_interface_type_cellular))
                    kinds += NetworkCapabilities.TRANSPORT_CELLULAR
                if (nw_path_uses_interface_type(path, nw_interface_type_wired))
                    kinds += NetworkCapabilities.TRANSPORT_ETHERNET
                NetworkCapabilities(kinds, nw_path_is_expensive(path))
            }
        val here = now
        for (t in told) {
            if (here == null) {
                if (was != null) t.onLost(Network)
            } else {
                if (was == null) t.onAvailable(Network)
                t.onCapabilitiesChanged(Network, here)
            }
        }
    }

    fun tell(whom: ConnectivityManager.NetworkCallback) {
        told += whom
        now?.let {
            whom.onAvailable(Network)
            whom.onCapabilitiesChanged(Network, it)
        }
    }

    fun hush(whom: ConnectivityManager.NetworkCallback) {
        told -= whom
    }
}
