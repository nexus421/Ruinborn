package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.client.GameClient
import bayern.kickner.ruinborn.client.KeyValueStore

/** The minigame of one player on one server: what is saved about it on this device, and who reports it. */
class SiegeDesk(val account: String, prefs: KeyValueStore, private val client: GameClient) {
    val store = SiegeStore(prefs, account)
    var reporter: SiegeReporter = reporter(OnlineSiegeServer(client))
        private set

    /** Another server than the real one, for tests. */
    internal fun useServer(server: SiegeServer) {
        reporter = reporter(server)
    }

    private fun reporter(server: SiegeServer) = SiegeReporter(server, store) {
        client.state.let { s -> s.player?.siege?.rules?.let { rules -> s.balance?.siege?.let { rules to it } } }
    }.also { r -> r.onMessage = { client.onToast(it) } }
}
