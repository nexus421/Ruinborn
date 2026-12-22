package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.net.ServerAddress
import bayern.kickner.ruinborn.client.net.parseServerAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Server address entered on the login screen and the token bound to it (E-29). */
class ServerSelectionTest {
    private class MapStore(val map: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    @Test
    fun normalizesAddress() {
        assertEquals(ServerAddress.Ok("https://ruinborn.example.de"), parseServerAddress("  HTTPS://Ruinborn.Example.de/ "))
        assertEquals(ServerAddress.Ok("https://ruinborn.example.de"), parseServerAddress("ruinborn.example.de"))
        assertEquals(ServerAddress.Ok("https://example.de:8443/game"), parseServerAddress("https://example.de:8443/game/"))
    }

    @Test
    fun rejectsBadAddresses() {
        assertEquals(ServerAddress.Error.EMPTY, parseServerAddress("   "))
        assertEquals(ServerAddress.Error.NOT_HTTPS, parseServerAddress("http://ruinborn.example.de"))
        assertEquals(ServerAddress.Error.INVALID, parseServerAddress("https://"))
        assertEquals(ServerAddress.Error.INVALID, parseServerAddress("https://exa mple.de"))
        assertEquals(ServerAddress.Error.INVALID, parseServerAddress("ftp://example.de"))
        assertEquals(ServerAddress.Error.INVALID, parseServerAddress("https://example.de:99999"))
        assertEquals(ServerAddress.Error.INVALID, parseServerAddress("https://user@example.de"))
    }

    @Test
    fun allowsHttpForLocalTesting() {
        listOf("http://localhost:8080", "http://127.0.0.1:8080", "http://10.0.2.2:8080").forEach {
            assertEquals(ServerAddress.Ok(it), parseServerAddress(it))
        }
    }

    @Test
    fun switchingServerDropsToken() {
        val s = ServerSelection(MapStore())
        s.select("https://a.example")
        s.save("tok-a")
        s.select("https://a.example")
        assertEquals("tok-a", s.load())
        s.select("https://b.example")
        assertNull(s.load())
        assertEquals("https://b.example", s.server)
    }

    @Test
    fun tokenWithoutServerIsDropped() {
        // Installs from before E-29 have a token but no server: they must log in again.
        val s = ServerSelection(MapStore(mutableMapOf("token" to "old")))
        assertNull(s.load())
        assertNull(s.server)
    }
}
