package bayern.kickner.ruinborn.server.api

import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.WsEvent
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Manages the WebSocket connections. The engine calls [send]/[broadcast] only after the commit. Each
 * connection has its own outgoing buffer so the engine never waits for the network.
 */
class WsHub : Notifier {
    class Conn(val playerId: Long, val tokenHash: String, val session: DefaultWebSocketSession) {
        private val out = Channel<String>(capacity = 512)

        /**
         * Queues a message. A client that has not taken anything for so long gets cut off: it reconnects and reloads. Leaving out
         * messages instead would leave it with a wrong map (E-76).
         */
        fun offer(text: String) {
            if (out.trySend(text).isFailure) session.cancel()
        }

        /** Forwards the messages to the connection until it ends. */
        suspend fun pump() {
            for (text in out) {
                if (text === CLOSE) {
                    runCatching { session.close(CloseReason(CloseReason.Codes.NORMAL, "Sitzung beendet")) }
                    return
                }
                runCatching { session.send(Frame.Text(text)) }.onFailure { return }
            }
        }
    }

    private val conns = ConcurrentHashMap<Long, CopyOnWriteArraySet<Conn>>()

    fun register(c: Conn) {
        conns.computeIfAbsent(c.playerId) { CopyOnWriteArraySet() }.add(c)
    }

    fun unregister(c: Conn) {
        conns[c.playerId]?.remove(c)
    }

    val connectedPlayers: Set<Long> get() = conns.filterValues { it.isNotEmpty() }.keys

    override fun send(playerId: Long, event: WsEvent) {
        val set = conns[playerId] ?: return
        if (set.isEmpty()) return
        val text = ApiJson.encodeToString(WsEvent.serializer(), event)
        set.forEach { it.offer(text) }
    }

    override fun broadcast(event: WsEvent) {
        val text = ApiJson.encodeToString(WsEvent.serializer(), event)
        conns.values.forEach { set -> set.forEach { it.offer(text) } }
    }

    override fun endSessions(playerId: Long, reason: String) {
        end(playerId, reason) { true }
    }

    override fun endOtherSessions(playerId: Long, keepTokenHash: String, reason: String) = end(playerId, reason) { it.tokenHash != keepTokenHash }

    override fun endSession(playerId: Long, tokenHash: String) = end(playerId, reason = null) { it.tokenHash == tokenHash }

    private fun end(playerId: Long, reason: String?, which: (Conn) -> Boolean) {
        val text = reason?.let { ApiJson.encodeToString(WsEvent.serializer(), WsEvent.SessionEnded(it)) }
        conns[playerId]?.filter(which)?.forEach { c ->
            text?.let(c::offer)
            c.offer(CLOSE)
        }
    }

    private companion object {
        /** Marker in the outgoing buffer: close the connection after all previous messages (compared by identity). */
        val CLOSE = String(charArrayOf('\u0000'))
    }
}
