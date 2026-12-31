package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.siege.SiegeServer
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.siege.SiegeStore
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTower

val SIEGE = BalanceCodec.default.siege

/** The memory of a device. */
class Memory : KeyValueStore {
    val values = HashMap<String, String?>()
    var broken = false
    override fun get(key: String) = values[key]
    override fun put(key: String, value: String?) {
        check(broken.not()) { "Speicher voll" }
        values[key] = value
    }
}

fun siegeSession(store: SiegeStore, id: Long = 1, config: SiegeConfig = SiegeConfig(7, 100, seeds = listOf(11))) = SiegeSession(SiegeRun(SIEGE, config), id, "4-test", store)

/** Builds whatever there is scrap for, takes the first find and calls the first wave. The clock runs like in the app. */
fun SiegeSession.playUntil(seconds: Int = 4_000, done: SiegeSession.() -> Boolean): SiegeSession {
    var pictures = 0
    while (done().not() && isOver.not()) {
        if (run.offer != null && act(SiegeMove.Pick(0)).not()) return this
        if (run.wave == 0) act(SiegeMove.Call)
        update(1f / 30)
        check(++pictures < seconds * 30) { "Welle ${run.wave}, gehalten ${run.held}" }
        if (pictures % 30 != 0) continue
        val free = run.plots.firstOrNull { it.tower == null }
        if (free != null) act(SiegeMove.Build(free.index, if (free.index % 2 == 0) SiegeTower.MG else SiegeTower.SNIPER))
        else act(SiegeMove.Upgrade(pictures / 30 % run.plots.size, 3))
    }
    return this
}

fun SiegeSession.hold(waves: Int) = playUntil { run.held >= waves }

/** Answers when the test wants it to. */
class FakeServer : SiegeServer {
    class Sent(val run: Long, val request: SiegeReportRequest, val answer: (ApiResult<SiegeResultDto>) -> Unit)

    val reports = ArrayList<Sent>()
    val starts = ArrayList<Pair<SiegeStartRequest, (ApiResult<SiegeRunDto>) -> Unit>>()
    var reloads = 0
    var onReload: () -> Unit = {}

    override fun start(r: SiegeStartRequest, onDone: (ApiResult<SiegeRunDto>) -> Unit) { starts += r to onDone }
    override fun report(run: Long, r: SiegeReportRequest, onDone: (ApiResult<SiegeResultDto>) -> Unit) { reports += Sent(run, r, onDone) }
    override fun reload(onDone: () -> Unit) {
        reloads++
        onReload()
        onDone()
    }

    val last: Sent get() = reports.last()

    companion object {
        val OFFLINE = ApiResult.Fail(null, "Keine Verbindung zum Server.")
        fun refused(code: ErrorCode, text: String = "Nein.") = ApiResult.Fail(code, text, code.httpStatus)
        fun ok(held: Int, over: Boolean = false, record: Int = held, seeds: List<Int> = emptyList(), newRecord: Boolean = false) = ApiResult.Ok(SiegeResultDto(held, over, record, newRecord, seeds = seeds))
    }
}

val SiegeRun.isLost: Boolean get() = end == SiegeEnd.LOST
