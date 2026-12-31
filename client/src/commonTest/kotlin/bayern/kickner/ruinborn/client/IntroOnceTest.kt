package bayern.kickner.ruinborn.client

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The intro film belongs to the very first start only (E-147). */
class IntroOnceTest {
    private class MapStore(val map: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    @Test
    fun aNewInstallSeesItOnce() {
        val store = MapStore()
        assertTrue(IntroOnce(store).wanted)
        IntroOnce(store).seen()
        assertFalse(IntroOnce(store).wanted)
    }

    @Test
    fun whoeverAlreadyPlaysNeverSeesItAfterAnUpdate() {
        val store = MapStore()
        ServerSelection(store).select("https://a.example")
        assertFalse(IntroOnce(store).wanted)
    }

    @Test
    fun loggingOutDoesNotBringItBack() {
        val store = MapStore()
        IntroOnce(store).seen()
        val selection = ServerSelection(store)
        selection.select("https://a.example")
        selection.save("tok")
        selection.save(null)
        assertFalse(IntroOnce(store).wanted)
    }

    /** Android builds the window anew, sometimes right after the first start. Nobody has seen the film then. */
    @Test
    fun aNewWindowBeginsItAgain() {
        val store = MapStore()
        IntroOnce(store).seen()
        IntroOnce(store).again()
        assertTrue(IntroOnce(store).wanted)
        ServerSelection(store).select("https://ruinborn.example")
        IntroOnce(store).again()
        assertFalse(IntroOnce(store).wanted, "never for somebody who knows the game")
    }
}
