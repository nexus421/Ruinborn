package bayern.kickner.ruinborn.client.net

import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.Log
import bayern.kickner.ruinborn.shared.dto.WsEvent
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * WebSocket connection for server notifications (concept section 15). Reconnects with [Backoff] after a disconnect, or at once after
 * [wake]. Only [start] and [stop] change whether there should be a connection, [sleeping] interrupts it (app in the background).
 *
 * [onConnected] reports every successful (re)connect, `first` = without any failed attempt before. [onDisconnected] reports the end of a
 * connection and every failed attempt with the number of attempts since the last connection.
 */
class GameSocket(
    private val api: ApiClient,
    private val scope: CoroutineScope,
    private val onEvent: (WsEvent) -> Unit,
    private val onConnected: (first: Boolean) -> Unit,
    private val onDisconnected: (attempt: Int) -> Unit,
) {
    private var job: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val renew = Channel<Unit>(Channel.CONFLATED)
    private val sleeping = MutableStateFlow(false)

    /** One early attempt per lost connection. In a network without WebSocket every answer would otherwise start the next attempt. */
    @kotlin.concurrent.Volatile
    private var mayWake = true

    val running: Boolean get() = job?.isActive == true

    fun start() {
        if (running) return
        job = scope.launch {
            var attempt = 0
            var first = true
            while (isActive) {
                sleeping.first { it.not() }
                while (renew.tryReceive().isSuccess) Unit
                // In a job of its own, so that ending the connection from here does not end this loop.
                val line = launch {
                    connect {
                        attempt = 0
                        mayWake = true
                        while (wake.tryReceive().isSuccess) Unit
                        onConnected(first)
                    }
                }
                val cutter = launch {
                    select {
                        renew.onReceive { }
                        launch { sleeping.first { it } }.onJoin { }
                    }
                    line.cancel()
                }
                line.join()
                cutter.cancel()
                first = false
                onDisconnected(attempt)
                withTimeoutOrNull(Backoff.delayFor(attempt++)) { wake.receive() }
            }
        }
    }

    /** Returns when the connection ends. */
    private suspend fun connect(onOpen: () -> Unit) = coroutineScope {
        // Ktor limits only the time to reach the server, not the time until it answers.
        val patience = launch {
            delay(api.timeoutMs)
            this@coroutineScope.cancel()
        }
        val url = api.baseUrl.trimEnd('/').replaceFirst("http", "ws") + "/ws"
        runCatching {
            api.http.webSocket(url, request = { api.token?.let { header(HttpHeaders.Authorization, "Bearer $it") } }) {
                patience.cancel()
                onOpen()
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val event = runCatching { ApiJson.decodeFromString(WsEvent.serializer(), frame.readText()) }.getOrNull()
                        if (event != null) onEvent(event)
                    }
                }
            }
        }.onFailure { Log.debug("GameSocket") { "Verbindung beendet: ${it.message}" } }
        patience.cancel()
    }

    /** The server can be reached again: do not wait for the next attempt. No effect while connected. */
    fun wake() {
        if (mayWake.not()) return
        mayWake = false
        wake.trySend(Unit)
    }

    /** Replaces the connection, it may be dead without anyone having noticed. */
    fun renew() {
        renew.trySend(Unit)
        wake.trySend(Unit)
    }

    /** Pauses the connection until [awaken]. */
    fun sleep() {
        sleeping.value = true
    }

    fun awaken() {
        sleeping.value = false
        wake.trySend(Unit)
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
