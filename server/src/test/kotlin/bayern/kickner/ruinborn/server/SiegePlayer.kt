package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.reportSiege
import bayern.kickner.ruinborn.server.engine.siegeRun
import bayern.kickner.ruinborn.server.sim.SiegeBot
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.replay
import kotlin.test.assertIs
import kotnexlib.ResultOf2

/**
 * Plays a run like the app does: at triple speed on the clock of the test world, with a report after every section, which brings the seed of
 * another one.
 */
class SiegePlayer(private val w: TestWorld, private val pid: Long, val run: SiegeRunDto) {
    private val numbers = BalanceCodec.default.siege
    val game = SiegeRun(numbers, run.config)
    private val bot = SiegeBot(numbers, game, 1.0, run.config.seed xor 77)
    private var reported = 0

    /** Plays on until [waves] are held. Does not report the last of them. */
    fun hold(waves: Int): SiegePlayer = play { game.held >= waves }

    /** Plays until the run is lost. */
    fun lose(): SiegePlayer = play { game.end != null }

    private fun play(done: () -> Boolean): SiegePlayer {
        while (done().not()) {
            check(game.end == null) { "verloren nach ${game.held} Wellen" }
            if (game.offer != null) {
                if (game.wave > 0 && reported != game.step) report()
                bot.think()
                continue
            }
            step()
        }
        return this
    }

    private fun step() {
        game.step()
        // Three steps in 100 ms at normal speed, nine at triple speed.
        if (game.step % 9 == 0) w.clock.advance(3 * 1_000L / TICKS)
        if (game.step % 110 == 0) bot.think()
    }

    fun request(over: Boolean = false) = SiegeReportRequest(SiegeMoves.encode(game.moves), game.step, game.held, over)

    /** Reports [r] the way the route does it, with the seeds the server knows. */
    fun send(r: SiegeReportRequest, by: Long = pid): Res<SiegeResultDto> {
        val rules = w.app.game.siegeRules
        val config = w.exec { ok(listOfNotNull(siegeRun(pid, run.id)).filter { it.rules == rules }.map { it.config }) }.firstOrNull() ?: run.config
        val played = replay(w.balance.siege, config, SiegeMoves.decode(r.moves)!!, r.until)
        return w.tryExec { reportSiege(by, run.id, played, r) }
    }

    fun report(over: Boolean = false): SiegeResultDto {
        val r = assertIs<ResultOf2.Success<SiegeResultDto>>(send(request(over)), "${game.held} Wellen").value
        answered(r)
        return r
    }

    /** The server has answered to a report of everything up to here. */
    fun answered(r: SiegeResultDto) {
        game.learn(r.seeds)
        reported = game.step
    }
}

/** What the app reports as soon as a decent player has held [waves] waves of a run, at most as many as the sections in [run] allow. */
fun TestWorld.reportAfter(run: SiegeRunDto, waves: Int, over: Boolean = false): SiegeReportRequest {
    val numbers = balance.siege
    val game = SiegeRun(numbers, run.config)
    val bot = SiegeBot(numbers, game, 1.0, run.config.seed xor 77)
    while (game.held < waves) {
        check(game.waitsForSeed.not() && game.end == null) { "nur ${game.held} Wellen" }
        if (game.offer != null) {
            bot.think()
            continue
        }
        game.step()
        if (game.step % 110 == 0) bot.think()
    }
    return SiegeReportRequest(SiegeMoves.encode(game.moves), game.step, game.held, over)
}
