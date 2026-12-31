package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.client.GameClient
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeRun

/** What the minigame needs from the server. All answers arrive on the UI thread. */
interface SiegeServer {
    fun start(r: SiegeStartRequest, onDone: (ApiResult<SiegeRunDto>) -> Unit)
    fun report(run: Long, r: SiegeReportRequest, onDone: (ApiResult<SiegeResultDto>) -> Unit)

    /** Loads the numbers of the game and the player again. */
    fun reload(onDone: () -> Unit)
}

/** Shows no messages by itself, a run goes on without a connection. */
class OnlineSiegeServer(private val client: GameClient) : SiegeServer {
    override fun start(r: SiegeStartRequest, onDone: (ApiResult<SiegeRunDto>) -> Unit) = client.load({ startSiege(r) }, onDone)
    override fun report(run: Long, r: SiegeReportRequest, onDone: (ApiResult<SiegeResultDto>) -> Unit) = client.load({ reportSiege(run, r) }, onDone)
    override fun reload(onDone: () -> Unit) = client.reloadThen(onDone)
}

/**
 * Tells the server how a run goes, whatever the connection does. A report is written down before it is sent and stays until there is an answer to
 * it. Everything runs on the UI thread. [numbers] = rules and numbers the app plays by right now, `null` while they are not loaded.
 */
class SiegeReporter(private val server: SiegeServer, private val store: SiegeStore, private val numbers: () -> Pair<String, SiegeBalance>?) {
    /** The run on the screen. */
    var session: SiegeSession? = null

    /** The server did not accept a run that is not on the screen. */
    var onMessage: (String) -> Unit = {}

    private var inFlight: PendingReport? = null

    /** Whoever waits for the answer to a report. */
    private var waiting: ((ApiResult<SiegeResultDto>) -> Unit)? = null

    /** Whoever asked for a new run last. Another tap while it is on its way does not ask the server for a second one. */
    private class Asker(val mode: SiegeMode, val onFail: (String?) -> Unit, val onDecided: (SiegeEnd) -> Unit, val onReady: (SiegeSession) -> Unit)

    private var asker: Asker? = null

    /** Record in the newest answer. The state of the player may arrive later. */
    private var record = 0

    /** Seconds until the next attempt. */
    private var pause = 0f

    /** With every picture, [delta] seconds after the one before. */
    fun act(delta: Float) {
        session?.takeIf { it.hasNews }?.let(::write)
        if (inFlight != null) return
        pause -= delta
        if (pause <= 0f) sendPending()
    }

    /** Sends the oldest report that waits, for example after a new connection. */
    fun sendPending() {
        if (inFlight == null) store.pending.firstOrNull()?.let(::send)
    }

    /**
     * Begins a new run. Everything about an older one arrives first, because the server ends it with the new one. If that does not work, nothing
     * changes and [onFail] gets the reason of the server, `null` without an answer. If the older one has just decided an alarm there is nothing left
     * to play for, and [onDecided] is called instead.
     */
    fun begin(r: SiegeStartRequest, recordBefore: Int, onFail: (String?) -> Unit, onDecided: (SiegeEnd) -> Unit = {}, onReady: (SiegeSession) -> Unit) {
        val underway = asker
        if (underway != null && underway.mode != r.mode) return onFail(tr("siege.loading"))
        asker = Asker(r.mode, onFail, onDecided, onReady)
        if (underway != null) return
        fun answer(tell: (Asker) -> Unit) {
            val last = asker ?: return
            asker = null
            tell(last)
        }
        fun fail(reason: String?) = answer { it.onFail(reason) }
        settle(r.mode, ::fail, { end -> answer { it.onDecided(end) } }) {
            server.start(r) { answer ->
                when (answer) {
                    is ApiResult.Fail -> fail(answer.reason)
                    is ApiResult.Ok -> withNumbersOf(answer.value, ::fail) { b ->
                        val run = answer.value
                        val session = SiegeSession(SiegeRun(b, run.config), run.id, run.rules, store, maxOf(recordBefore, record)).also { it.save() }
                        answer { it.onReady(session) }
                    }
                }
            }
        }
    }

    /** App and server have to play by the same numbers. */
    private fun withNumbersOf(run: SiegeRunDto, onFail: (String?) -> Unit, then: (SiegeBalance) -> Unit) {
        fun fitting() = numbers()?.takeIf { it.first == run.rules }?.second
        fitting()?.let { return then(it) }
        server.reload { fitting()?.let(then) ?: onFail(null) }
    }

    /** Delivers whatever the server does not know yet about runs of this [mode], and calls [then] after it has answered. */
    private fun settle(mode: SiegeMode, onFail: (String?) -> Unit, onDecided: (SiegeEnd) -> Unit, then: () -> Unit) {
        store.run(mode)?.let { open ->
            if (store.pending.none { it.run == open.id && it.request.over }) keep(PendingReport(open.id, SiegeReportRequest(open.moves, open.until, open.held), mode))
        }
        deliver(mode, onFail, onDecided, then)
    }

    private fun deliver(mode: SiegeMode, onFail: (String?) -> Unit, onDecided: (SiegeEnd) -> Unit, then: () -> Unit) {
        if (store.pending.none { it.mode == mode }) return then()
        waiting = { r ->
            val end = (r as? ApiResult.Ok)?.value?.alarm
            when {
                end != null -> onDecided(end)
                r is ApiResult.Ok || r.isFinal -> deliver(mode, onFail, onDecided, then)
                else -> onFail((r as ApiResult.Fail).reason)
            }
        }
        if (inFlight == null) store.pending.firstOrNull { it.mode == mode }?.let(::send)
    }

    private fun write(s: SiegeSession) {
        keep(PendingReport(s.id, s.report(), s.mode))
        if (s.isOver) store.save(s.mode, null)
        pause = 0f
    }

    private fun keep(p: PendingReport) {
        store.pending = store.pending.filter { it.run != p.run } + p
    }

    private fun send(p: PendingReport) {
        inFlight = p
        server.report(p.run, p.request) { r ->
            inFlight = null
            answered(p, r)
            val next = waiting
            waiting = null
            next?.invoke(r)
            if (r is ApiResult.Ok || r.isFinal) sendPending() else pause = RETRY_SEC
        }
    }

    private fun answered(p: PendingReport, r: ApiResult<SiegeResultDto>) {
        if (r is ApiResult.Fail && r.isFinal.not()) return
        // A newer report of the same run may be waiting by now, it stays.
        store.pending = store.pending - p
        val live = session?.takeIf { it.id == p.run }
        val saved = store.run(p.mode)?.takeIf { it.id == p.run }
        when (r) {
            is ApiResult.Ok -> {
                record = maxOf(record, r.value.record)
                live?.accept(p.request, r.value)
                if (r.value.over || live?.isOver == true) { if (saved != null) store.save(p.mode, null) }
                else if (live == null && saved != null) store.save(p.mode, saved.learned(r.value))
            }
            is ApiResult.Fail -> {
                store.pending = store.pending.filter { it.run != p.run }
                if (saved != null) store.save(p.mode, null)
                live?.close(r.message)
                // What is left of an old alarm only has to go.
                if (live == null && p.mode == SiegeMode.ENDLESS) onMessage(r.message)
            }
        }
    }

    private fun SavedRun.learned(r: SiegeResultDto): SavedRun = copy(
        config = if (r.seeds.size > (config.seeds ?: r.seeds).size) config.copy(seeds = r.seeds) else config, reported = maxOf(reported, r.held), discovered = discovered + r.discovered,
    )

    private companion object {
        const val RETRY_SEC = 5f

        /** Only these say something about the run itself. After all others the same report can work later, also after a login or an update. */
        val FINAL = setOf(ErrorCode.NOT_FOUND, ErrorCode.REQUIREMENT_NOT_MET, ErrorCode.VALIDATION)

        val ApiResult<*>.isFinal: Boolean get() = this is ApiResult.Fail && code in FINAL

        /** `null` if there was no answer. */
        val ApiResult.Fail.reason: String? get() = message.takeIf { status != 0 }
    }
}
