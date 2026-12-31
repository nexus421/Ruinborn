package bayern.kickner.ruinborn.client.siege

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.client.KeyValueStore
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * An open run of the minigame on this device: how it began, every move and how far it got. Playing it again gives exactly the same run.
 * [reported] = held waves the server knows about. [recordBefore] and [discovered] are for the window at the end, a report only knows what is new
 * since the one before.
 */
@Serializable
data class SavedRun(
    val id: Long,
    val rules: String,
    val config: SiegeConfig,
    val moves: String = "",
    val until: Int = 0,
    val held: Int = 0,
    /** The one the player comes back to. */
    val wave: Int = 1,
    val reported: Int = 0,
    val recordBefore: Int = 0,
    val discovered: Set<SiegeFind> = emptySet(),
)

/** What the server has not confirmed yet. At most one per run, a newer one contains the older one. */
@Serializable
data class PendingReport(val run: Long, val request: SiegeReportRequest, val mode: SiegeMode = SiegeMode.ENDLESS)

/**
 * Runs and reports on this device. [account] = server address and player, two accounts on one device never mix. What cannot be read is gone, and
 * a full memory does not stop the game: then the run only cannot be continued after the app was closed.
 */
class SiegeStore(private val store: KeyValueStore, private val account: String) {
    fun run(mode: SiegeMode): SavedRun? = read("siege.run.$mode", SavedRun.serializer())
    fun save(mode: SiegeMode, run: SavedRun?) = write("siege.run.$mode", SavedRun.serializer(), run)

    var pending: List<PendingReport>
        get() = read("siege.reports", REPORTS).orEmpty()
        set(value) = write("siege.reports", REPORTS, value.ifEmpty { null })

    private fun <T> read(key: String, type: KSerializer<T>): T? = runCatching { store.get("$key|$account")?.let { ApiJson.decodeFromString(type, it) } }
        .onFailure { KLogger.warn("Siege") { "$key ist nicht lesbar: ${it.message}" } }.getOrNull()

    private fun <T> write(key: String, type: KSerializer<T>, value: T?) {
        runCatching { store.put("$key|$account", value?.let { ApiJson.encodeToString(type, it) }) }.onFailure { KLogger.warn("Siege") { "$key ist nicht gespeichert: ${it.message}" } }
    }

    private companion object {
        val REPORTS = ListSerializer(PendingReport.serializer())
    }
}
