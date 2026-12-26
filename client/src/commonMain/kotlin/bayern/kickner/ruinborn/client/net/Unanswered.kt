package bayern.kickner.ruinborn.client.net

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Request IDs of commands that got no answer (E-76). Nobody knows whether the server ran them. If the player taps again, the command
 * goes out with the same ID, so it cannot run twice. As soon as the player has seen the current state, the next tap is a new wish and
 * gets a new ID.
 */
class Unanswered {
    private val lock = Mutex()
    private val ids = mutableMapOf<String, String>()

    /** ID for the command [key], [fresh] makes a new one if there is no open one. */
    suspend fun idFor(key: String, fresh: () -> String): String = lock.withLock { ids[key] ?: fresh() }

    suspend fun keep(key: String, id: String) = lock.withLock { ids[key] = id }

    suspend fun answered(key: String) = lock.withLock { ids.remove(key); Unit }

    suspend fun open(): Set<String> = lock.withLock { ids.keys.toSet() }

    /** The player sees the result of these commands now. */
    suspend fun seen(keys: Set<String>) = lock.withLock { ids -= keys }
}
