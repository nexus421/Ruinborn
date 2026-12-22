package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.api.ProxyGuard
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Proxy rules of E-30: only the proxy gets in, the client IP is the last `X-Forwarded-For` entry. */
class ProxyGuardTest {
    private fun baseConfig() = testConfig(File("build/proxy-guard-test"))

    @Test
    fun loopbackProxyAllowsLoopbackOnly() {
        assertTrue(ProxyGuard.allowed("127.0.0.1", "/api/state", "127.0.0.1"))
        assertTrue(ProxyGuard.allowed("0:0:0:0:0:0:0:1", "/api/state", "127.0.0.1"))
        assertTrue(ProxyGuard.allowed("127.0.0.1", "/api/state", "::1"))
        assertFalse(ProxyGuard.allowed("192.168.1.20", "/api/state", "127.0.0.1"))
    }

    @Test
    fun remoteProxyAllowsOnlyItAndHealthFromLoopback() {
        assertTrue(ProxyGuard.allowed("10.0.0.5", "/ws", "10.0.0.5"))
        assertTrue(ProxyGuard.allowed("127.0.0.1", "/api/health", "10.0.0.5"))
        assertFalse(ProxyGuard.allowed("127.0.0.1", "/api/state", "10.0.0.5"))
        assertFalse(ProxyGuard.allowed("127.0.0.1", "/api/healthz", "10.0.0.5"))
        assertFalse(ProxyGuard.allowed("10.0.0.6", "/download/ruinborn.apk", "10.0.0.5"))
    }

    @Test
    fun unparsablePeerIsRejected() = assertFalse(ProxyGuard.allowed("not-an-ip", "/api/state", "127.0.0.1"))

    @Test
    fun nullProxyAllowsEverything() = assertTrue(ProxyGuard.allowed("203.0.113.9", "/api/state", null))

    @Test
    fun clientIpUsesLastForwardedEntryFromProxyOnly() {
        assertEquals("203.0.113.9", ProxyGuard.clientIp("127.0.0.1", "1.2.3.4, 203.0.113.9", "127.0.0.1"))
        assertEquals("203.0.113.9", ProxyGuard.clientIp("10.0.0.5", "203.0.113.9", "10.0.0.5"))
        assertEquals("192.168.1.20", ProxyGuard.clientIp("192.168.1.20", "1.2.3.4", "10.0.0.5"))
        assertEquals("127.0.0.1", ProxyGuard.clientIp("127.0.0.1", "  ", "127.0.0.1"))
        assertEquals("::1", ProxyGuard.clientIp("::1", null, "::1"))
    }

    @Test
    fun severalForwardedHeaderLinesCountAsOneList() {
        // A proxy may add its own header line instead of appending (HAProxy). The client's forged line comes first.
        val joined = ProxyGuard.joinForwarded(listOf("6.6.6.6", "203.0.113.9"))
        assertEquals("203.0.113.9", ProxyGuard.clientIp("127.0.0.1", joined, "127.0.0.1"))
        assertEquals(null, ProxyGuard.joinForwarded(null))
    }

    @Test
    fun nullProxyIgnoresForwardedHeader() =
        assertEquals("192.168.1.20", ProxyGuard.clientIp("192.168.1.20", "1.2.3.4", null))

    @Test
    fun configRejectsNonIpProxy() =
        assertTrue(baseConfig().copy(proxy = "proxy.example.com").problems().any { "proxy" in it })

    @Test
    fun configAcceptsIpProxies() {
        assertTrue(baseConfig().copy(proxy = "10.0.0.5").problems().isEmpty())
        assertTrue(baseConfig().copy(proxy = "::1").problems().isEmpty())
        assertTrue(baseConfig().copy(proxy = null).problems().isEmpty())
    }

    @Test
    fun latestClientVersionDefaultsToServerBuild() =
        assertEquals(ServerBuildInfo.VERSION_CODE, baseConfig().effectiveLatestClientVersion)

    @Test
    fun minClientVersionAboveServerBuildIsRejected() =
        assertTrue(baseConfig().copy(minClientVersion = ServerBuildInfo.VERSION_CODE + 1).problems().isNotEmpty())

    @Test
    fun rulesFromFileOrDefault() {
        val f = File.createTempFile("rules", ".txt").apply { writeText("Eigene Regeln\nNur Fairplay."); deleteOnExit() }
        assertEquals("Eigene Regeln\nNur Fairplay.", ServerRules.load(f.path))
        assertTrue(ServerRules.load(null).startsWith("Serverregeln"))
        assertTrue(ServerRules.load("/nicht/da.txt").startsWith("Serverregeln"))
    }

    @Test
    fun installScriptRulesMatchBuiltInDefault() {
        val script = File("../deploy/install.sh").readText()
        val embedded = script.substringAfter("<<'RULES'\n").substringBefore("\nRULES\n")
        assertEquals(ServerRules.load(null), embedded.trim())
    }
}
