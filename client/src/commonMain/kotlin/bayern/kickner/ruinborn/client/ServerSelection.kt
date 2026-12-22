package bayern.kickner.ruinborn.client

/** Minimal key-value storage, on the device the libGDX preferences. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

/**
 * Remembers the chosen server and keeps the session token bound to it (E-29). Selecting another server drops the
 * token first, so a token never reaches a server it does not belong to. A token without a stored server (installs
 * from before E-29) is dropped as well.
 */
class ServerSelection(private val store: KeyValueStore) : TokenStorage {
    val server: String? get() = store.get(SERVER)

    fun select(url: String) {
        if (url == server) return
        store.put(TOKEN, null)
        store.put(SERVER, url)
    }

    override fun load(): String? {
        if (server == null) {
            store.put(TOKEN, null)
            return null
        }
        return store.get(TOKEN)?.takeIf { it.isNotBlank() }
    }

    override fun save(token: String?) = store.put(TOKEN, token)

    private companion object {
        const val SERVER = "server"
        const val TOKEN = "token"
    }
}
