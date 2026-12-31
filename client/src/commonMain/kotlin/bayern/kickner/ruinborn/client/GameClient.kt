package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.net.ApiClient
import bayern.kickner.ruinborn.client.net.ApiListener
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.net.Backoff
import bayern.kickner.ruinborn.client.net.GameSocket
import bayern.kickner.ruinborn.client.state.BATTLE_SHOW_MS
import bayern.kickner.ruinborn.client.state.BattleFlash
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.GameStore
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.client.state.lasting
import bayern.kickner.ruinborn.client.state.latestChat
import bayern.kickner.ruinborn.client.state.mergeChat
import bayern.kickner.ruinborn.shared.Log
import bayern.kickner.ruinborn.shared.dto.DeleteAccountRequest
import bayern.kickner.ruinborn.shared.dto.LoginRequest
import bayern.kickner.ruinborn.shared.dto.OkResponse
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.RegisterRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Storage location of the session token (libGDX preferences `ruinborn`). */
interface TokenStorage {
    fun load(): String?
    fun save(token: String?)
}

/**
 * Drives the client: login, loading state/map/balance/chat, WebSocket events and commands.
 * Network calls run on [io], state changes always on [ui] (render thread).
 */
class GameClient(
    val api: ApiClient,
    private val io: CoroutineScope,
    private val ui: CoroutineDispatcher,
    private val tokens: TokenStorage,
    /** So long after [pause] the connection stays, a quick look at another app does not cut it. */
    private val restAfterMs: Long = 30_000,
) {
    val store = GameStore()
    val state: GameState get() = store.state

    /** Short toasts (errors, hints) for the UI. */
    var onToast: (String) -> Unit = {}

    /** The server ended the session (logout, ban) or the token is invalid. */
    var onLoggedOut: (reason: String?) -> Unit = {}

    private var balanceEtag: String? = null
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private val reloadRequests = Channel<Unit>(Channel.CONFLATED)

    /** Events are handled one after the other in the order of the server. */
    private val events = Channel<WsEvent>(Channel.UNLIMITED)

    private val mapLock = Mutex()

    /** Changes that arrive while the map is on its way. Only used on the UI thread. */
    private var changesDuringLoad: MutableList<WsEvent.MapChanged>? = null

    /** The map of the current reload has not been requested yet, so it will contain everything up to now. */
    @kotlin.concurrent.Volatile
    private var mapAhead = false

    @kotlin.concurrent.Volatile
    private var online = false

    /** While logging out other requests may already be refused. That is no session that ran out (E-89). */
    @kotlin.concurrent.Volatile
    private var leaving = false
    private var rest: Job? = null
    private var pausedAt = 0L
    private val socket = GameSocket(api, io, { events.trySend(it) }, ::onSocketConnected, ::onSocketDisconnected)

    init {
        io.launch {
            for (r in refreshRequests) {
                delay(250)
                if (refreshStateNow().not()) reload()
            }
        }
        io.launch {
            for (r in reloadRequests) {
                var attempt = 0
                // Without a complete answer it tries again on its own, so the app never stays empty or outdated.
                while (api.token != null && reloadAll().not()) withTimeoutOrNull(Backoff.delayFor(attempt++)) { reloadRequests.receive() }
            }
        }
        io.launch { for (e in events) if (api.token != null) handle(e) }
        api.listener = object : ApiListener {
            override fun onUnauthorized() {
                if (leaving) return
                io.launch { withContext(ui) { endSession("Bitte erneut anmelden.") } }
            }

            override fun onOutdated() {
                io.launch { withContext(ui) { store.update { it.copy(outdated = true) } } }
            }
        }
    }

    private suspend fun onUi(block: () -> Unit) = withContext(ui) { block() }

    // ---------------------------------------------------------------- Session

    suspend fun checkVersion() {
        val v = api.version().valueOrNull ?: return
        onUi { store.update { it.copy(version = v) } }
    }

    fun hasStoredSession(): Boolean = tokens.load() != null

    /**
     * Points the client at another server (login screen, E-29). Only valid while logged out. The token and
     * everything cached from the previous server are dropped, so nothing of it reaches the new one.
     */
    fun useServer(url: String) {
        if (api.baseUrl == url) return
        api.baseUrl = url
        api.token = null
        balanceEtag = null
        store.update { GameState() }
    }

    fun resumeSession() {
        api.token = tokens.load() ?: return
        start()
    }

    suspend fun login(name: String, password: String): ApiResult<Unit> = authenticate { api.login(LoginRequest(name, password)) }

    suspend fun register(name: String, password: String, invite: String, rulesAccepted: Boolean): ApiResult<Unit> =
        authenticate { api.register(RegisterRequest(name, password, invite, rulesAccepted)) }

    private suspend fun authenticate(call: suspend () -> ApiResult<bayern.kickner.ruinborn.shared.dto.TokenResponse>): ApiResult<Unit> =
        when (val r = call()) {
            is ApiResult.Ok -> {
                api.token = r.value.token
                tokens.save(r.value.token)
                onUi { start() }
                ApiResult.Ok(Unit)
            }
            is ApiResult.Fail -> r
        }

    /** Works without a network as well, the session on the server then runs out by itself. */
    fun logout() {
        leaving = true
        io.launch {
            withTimeoutOrNull(LOGOUT_WAIT_MS) { api.logout() }
            withContext(ui) {
                endSession(null)
                leaving = false
            }
        }
    }

    /** The way out if app and server do not fit together: another server can still work (E-114). */
    fun leaveServer() {
        store.update { it.copy(outdated = false, serverOutdated = false) }
        if (state.loggedIn) logout()
    }

    /** Deletes the own account for good (E-70). After that there is nothing left to log out from. */
    fun deleteAccount(password: String, name: String, onDone: (ApiResult<OkResponse>) -> Unit) = command({ deleteAccount(DeleteAccountRequest(password, name)) }) { r ->
        if (r is ApiResult.Ok) endSession(null)
        onDone(r)
    }

    private fun endSession(reason: String?) {
        if (state.loggedIn.not() && api.token == null) return
        socket.stop()
        api.token = null
        tokens.save(null)
        // Whether app and server fit together is a matter of this server, the next one is asked again.
        store.update { GameState(version = it.version, balance = it.balance, rules = it.rules) }
        onLoggedOut(reason)
    }

    /** After login: load everything and connect the WebSocket. */
    fun start() {
        store.update { it.copy(loggedIn = true) }
        mapAhead = true
        reload()
        socket.start()
    }

    /** Requests [reloadAll] and repeats it until everything has arrived. */
    fun reload() {
        reloadRequests.trySend(Unit)
    }

    /**
     * Reloads balance (via ETag), state, map and chat. Runs after login and after every reconnect. `false` = no answer, it is worth
     * trying again.
     */
    suspend fun reloadAll(): Boolean {
        mapAhead = true
        if (state.version == null) checkVersion()
        if (reloadBalance().not() || refreshStateNow().not()) return false
        mapAhead = false
        return reloadMap() && reloadChat("world") && (state.player?.alliance == null || reloadChat("alliance"))
    }

    /** Loads numbers and state once and calls [onDone] on the UI thread, also without an answer. */
    fun reloadThen(onDone: () -> Unit) {
        io.launch {
            if (reloadBalance()) refreshStateNow()
            onUi(onDone)
        }
    }

    private suspend fun reloadBalance(): Boolean =
        api.balance(balanceEtag).let { r ->
            // The server answered, but with rules from before this version.
            val unreadable = r is ApiResult.Fail && r.status == 200
            if (unreadable != state.serverOutdated) onUi { store.update { it.copy(serverOutdated = unreadable) } }
            if (r is ApiResult.Ok && r.value != null) {
                val (b, etag) = r.value
                balanceEtag = etag
                onUi { store.update { it.copy(balance = b, rules = Rules(b, it.player?.gameSpeed ?: 1.0)) } }
            }
            r.worthRetrying.not()
        }

    /** `false` = no answer. */
    suspend fun refreshStateNow(): Boolean {
        val r = api.state()
        r.valueOrNull?.let {
            applyState(it)
            // The server is there again, so do not wait for the next planned attempt.
            if (online.not()) socket.wake()
        }
        return r.worthRetrying.not()
    }

    suspend fun applyState(s: PlayerState) = onUi {
        // Two answers can overtake each other. A big step back is a corrected server clock.
        val newest = state.player?.takeIf { it.playerId == s.playerId }?.serverTime ?: 0
        if (newest - s.serverTime in 1..OVERTAKEN_MS) return@onUi
        val hadAlliance = state.player?.alliance?.id
        store.update { st ->
            val rules = st.balance?.let { b -> if (st.rules?.gameSpeed == s.gameSpeed) st.rules else Rules(b, s.gameSpeed) }
            st.copy(player = s, rules = rules)
        }
        if (hadAlliance != s.alliance?.id) {
            store.update { it.copy(chat = it.chat - "alliance", allianceVersion = it.allianceVersion + 1) }
            if (s.alliance != null) io.launch { reloadChat("alliance") }
        }
    }

    /**
     * Reloads the state. Several triggers in quick succession are merged. If a trigger arrives while a request is
     * running, exactly one more request follows (otherwise a change could be lost until the next event).
     */
    fun refreshState() {
        refreshRequests.trySend(Unit)
    }

    /** `false` = no answer. Whatever changes while the map is on its way is applied to it afterwards. */
    suspend fun reloadMap(): Boolean = mapLock.withLock {
        onUi { changesDuringLoad = mutableListOf() }
        val r = api.map()
        onUi {
            r.valueOrNull?.let { m -> store.update { it.copy(map = changesDuringLoad.orEmpty().fold(MapData.of(m), MapData::apply)) } }
            changesDuringLoad = null
        }
        r.worthRetrying.not()
    }

    /** `false` = no answer. */
    suspend fun reloadChat(channel: String): Boolean {
        val r = api.chat(channel)
        r.valueOrNull?.let { list -> onUi { store.update { it.copy(chat = it.chat + (channel to latestChat(it.chat[channel].orEmpty(), list))) } } }
        return r.worthRetrying.not()
    }

    suspend fun loadOlderChat(channel: String) {
        val oldest = state.chat[channel]?.firstOrNull()?.id ?: return
        val list = api.chat(channel, oldest).valueOrNull ?: return
        onUi { store.update { it.copy(chat = it.chat + (channel to mergeChat(it.chat[channel].orEmpty(), list, keep = 1000))) } }
    }

    // ---------------------------------------------------------------- Commands

    /**
     * Runs a command. A response containing the game state replaces the state. Errors are shown as a toast
     * and passed to [onDone].
     */
    fun <T> command(call: suspend ApiClient.() -> ApiResult<T>, onDone: (ApiResult<T>) -> Unit = {}) {
        io.launch {
            val r = api.call()
            if (r is ApiResult.Ok && r.value is PlayerState) applyState(r.value as PlayerState)
            if (r is ApiResult.Fail && r.status == 0) {
                // The command may have run. A fresh connection brings the truth.
                socket.renew()
                refreshState()
            } else if (online.not()) {
                socket.wake()
            }
            onUi {
                if (r is ApiResult.Fail && r.status != 401 && r.status != 426) onToast(r.message)
                onDone(r)
            }
        }
    }

    private var opening = false

    /**
     * The player touches the app. An alarm that waits begins with that (E-160), not with loading the state: an app that is left open does that by
     * itself. Without an answer the next touch tries again, nobody has to know. Only on the UI thread.
     */
    fun playerIsHere() {
        if (opening || state.player?.siege?.alarm?.waiting != true) return
        opening = true
        io.launch {
            api.openAlarm().valueOrNull?.let { applyState(it) }
            onUi { opening = false }
        }
    }

    /** Like [command], but without a toast on errors (e.g. for lists that the dialog displays itself). */
    fun <T> load(call: suspend ApiClient.() -> ApiResult<T>, onDone: (ApiResult<T>) -> Unit) {
        io.launch {
            val r = api.call()
            onUi { onDone(r) }
        }
    }

    /**
     * Like [load], but without an answer it tries again with growing pauses until there is one or nobody needs it any more ([wanted],
     * asked on the UI thread). For what a dialog shows (E-76).
     */
    fun <T> loadUntilAnswered(wanted: () -> Boolean, call: suspend ApiClient.() -> ApiResult<T>, onDone: (ApiResult<T>) -> Unit) {
        io.launch {
            var attempt = 0
            while (true) {
                val r = api.call()
                if (r.worthRetrying.not()) return@launch onUi { onDone(r) }
                delay(Backoff.delayFor(attempt++).coerceAtMost(LOAD_PAUSE_MS))
                if (withContext(ui) { wanted() }.not()) return@launch
            }
        }
    }

    // ---------------------------------------------------------------- Events

    private suspend fun handle(e: WsEvent) {
        when (e) {
            WsEvent.StateChanged -> refreshState()
            is WsEvent.MapChanged -> onUi {
                changesDuringLoad?.add(e)
                store.update { it.copy(map = it.map.apply(e)) }
            }
            is WsEvent.Chat -> {
                val channel = e.message.channel
                onUi { store.update { it.copy(chat = it.chat + (channel to mergeChat(it.chat[channel].orEmpty(), listOf(e.message)))) } }
            }
            is WsEvent.Report -> {
                onUi { store.update { it.copy(reportVersion = it.reportVersion + 1) } }
                refreshState()
            }
            is WsEvent.Incoming -> refreshState()
            is WsEvent.Battle -> {
                val now = api.serverTime.now()
                onUi { store.update { it.copy(battles = (it.battles + BattleFlash(e, now, now + BATTLE_SHOW_MS)).lasting(now)) } }
            }
            WsEvent.AllianceChanged -> onUi { store.update { it.copy(allianceVersion = it.allianceVersion + 1) } }
            is WsEvent.Notice -> onUi { store.update { it.copy(notices = (it.notices + e.text).takeLast(5)) } }
            is WsEvent.SessionEnded -> onUi { endSession(e.reason) }
        }
    }

    // ---------------------------------------------------------------- Connection

    private fun setConnected(value: Boolean) {
        online = value
        // Always the latest value, two changes in quick succession may run in any order.
        io.launch { onUi { store.update { it.copy(connected = online) } } }
    }

    private fun onSocketConnected(first: Boolean) {
        setConnected(true)
        // At the start everything is loading anyway, only the state could already be from before the connection.
        if (first && mapAhead) refreshState() else reload()
        Log.info("GameClient") { "WebSocket verbunden" }
    }

    private fun onSocketDisconnected(attempt: Int) {
        setConnected(false)
        // Some networks let requests through but no WebSocket. Then the app at least looks for changes itself.
        if (attempt >= POLL_FROM_ATTEMPT) reload()
    }

    /** The app is no longer visible: after a while without connection, it saves battery and nobody misses anything (E-76). */
    fun pause() {
        pausedAt = api.serverTime.now()
        rest?.cancel()
        rest = io.launch {
            delay(restAfterMs)
            socket.sleep()
        }
    }

    /** The app is visible again. Everything that happened meanwhile is loaded. */
    fun resume() {
        val resting = rest ?: return
        rest = null
        val long = api.serverTime.now() - pausedAt >= restAfterMs
        io.launch {
            resting.cancelAndJoin()
            // The phone may have stopped the app before it could close the connection itself.
            if (long) socket.renew()
            socket.awaken()
            if (state.loggedIn) reload()
        }
    }

    fun dispose() {
        socket.stop()
        api.close()
    }

    private companion object {
        const val LOGOUT_WAIT_MS = 2_000L

        /** Somebody looks at an open dialog and waits, so it asks more often than the connection itself. */
        const val LOAD_PAUSE_MS = 5_000L

        /** From this failed attempt on without a WebSocket the app reloads by itself. */
        const val POLL_FROM_ATTEMPT = 2

        /** An answer up to this much older than the known state was overtaken by a newer one. */
        const val OVERTAKEN_MS = 60_000L
    }
}
