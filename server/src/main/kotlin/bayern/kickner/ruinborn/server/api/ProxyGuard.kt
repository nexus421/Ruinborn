package bayern.kickner.ruinborn.server.api

import java.net.Inet6Address
import java.net.InetAddress

/**
 * Reverse proxy rule (concept section 16, E-30). Only the configured proxy gets in. If the proxy is a loopback
 * address, every loopback address counts. With a remote proxy, loopback peers only reach [HEALTH_PATH], so the
 * install script can check the service. The client IP is the last `X-Forwarded-For` entry, the one the proxy
 * appended: earlier entries come from the client and can be faked.
 *
 * A `null` proxy turns both rules off (local development only).
 */
object ProxyGuard {
    const val HEALTH_PATH = "/api/health"

    private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    private val IPV6 = Regex("""^[0-9a-fA-F:.]+$""")

    /**
     * Parses an IP literal without any DNS lookup, `null` for anything else. `localhost` maps to the loopback
     * address because Ktor's test engine reports it as the peer. Real engines report IP literals.
     */
    fun parseIp(text: String): InetAddress? {
        val t = text.trim().removePrefix("[").removeSuffix("]")
        if (t == "localhost") return InetAddress.getLoopbackAddress()
        val v4 = IPV4.matchEntire(t)
        val literal = when {
            v4 != null -> v4.groupValues.drop(1).all { it.toInt() <= 255 }
            t.contains(':') -> IPV6.matches(t)
            else -> false
        }
        return if (literal) runCatching { InetAddress.getByName(t) }.getOrNull() else null
    }

    private fun isProxy(peer: InetAddress, proxy: InetAddress): Boolean =
        if (proxy.isLoopbackAddress) peer.isLoopbackAddress else peer == proxy

    /** Whether a request from [peer] to [path] may be answered. */
    fun allowed(peer: String, path: String, proxy: String?): Boolean {
        if (proxy == null) return true
        val p = parseIp(proxy) ?: return false
        val a = parseIp(peer) ?: return false
        return isProxy(a, p) || (a.isLoopbackAddress && path == HEALTH_PATH)
    }

    /** All `X-Forwarded-For` header lines as one comma list, in order. Some proxies add a line instead of appending. */
    fun joinForwarded(lines: List<String>?): String? = lines?.takeIf { it.isNotEmpty() }?.joinToString(",")

    /** Client IP for rate limits: the last `X-Forwarded-For` entry if [peer] is the proxy, otherwise [peer]. */
    fun clientIp(peer: String, forwardedFor: String?, proxy: String?): String {
        val p = proxy?.let(::parseIp) ?: return peer
        val a = parseIp(peer) ?: return peer
        if (isProxy(a, p).not()) return peer
        return forwardedFor?.split(',')?.lastOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: peer
    }

    /** What counts as one caller for rate limits: an IPv4 address, or the /64 network one IPv6 line gets with all its addresses (E-88). */
    fun limitKey(ip: String): String = when (val a = parseIp(ip)) {
        null -> ip
        is Inet6Address -> a.address.take(NETWORK_BYTES).joinToString("") { "%02x".format(it) } + "/64"
        else -> a.hostAddress
    }

    private const val NETWORK_BYTES = 8
}
