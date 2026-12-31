package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.replay

/**
 * A [run] while it is played on this device. It turns the time of the screen into the steps of the rules, and saves after every move and every
 * held wave, so that the app may be closed at any moment.
 */
class SiegeSession(
    val run: SiegeRun,
    val id: Long,
    val rules: String,
    private val store: SiegeStore,
    /** Record of the player before this run. */
    val recordBefore: Int = 0,
    discovered: Set<SiegeFind> = emptySet(),
    reported: Int = 0,
) {
    val mode: SiegeMode get() = run.config.mode

    /** 1 to `siege.maxSpeed`, the server does not believe anything faster. */
    var speed = 1
        set(value) {
            field = value.coerceIn(1, run.b.maxSpeed)
        }
    var paused = false

    /** The next window for building begins with this one. */
    var lastBuilt = SiegeTower.MG

    /** Time that is not a whole step yet. */
    private var rest = 0f

    /** Finds with a task that were discovered in this run. */
    var discovered: Set<SiegeFind> = discovered
        private set

    /** Held waves that are on their way to the server or have arrived. */
    private var reported = reported
    private var gaveUp = false
    private var lastReportMade = false

    /** What the server says about the end. It may have counted differently. */
    private var result: SiegeResultDto? = null

    /** The server knows how the run ended. */
    var isReported = false
        private set

    /** Why the server did not accept this run. */
    var refused: String? = null
        private set

    /** How the alarm has ended with this run, `null` = it goes on, or it was none. */
    val outcome: SiegeEnd? get() = result?.alarm
    val isOver: Boolean get() = run.end != null || gaveUp || result != null || refused != null
    val held: Int get() = result?.held ?: run.held

    /** The wave that is on, or the first one as long as none was called. */
    val shownWave: Int get() = if (run.wave == 0) run.nextWave else run.wave

    /** The clock stands until the first wave is called, and while a find is on offer. */
    val isRunning: Boolean get() = paused.not() && isOver.not() && run.offer == null && (run.wave > 0 || run.stepsToNext != null)

    /** How far the picture is between the last two steps, 0 to 1. */
    val between: Float get() = if (isRunning) rest.coerceIn(0f, 1f) else 1f

    fun update(delta: Float) {
        if (isRunning.not()) {
            rest = 0f
            return
        }
        val before = run.held
        rest += delta.coerceAtMost(LONGEST_FRAME_SEC) * TICKS * speed
        while (rest >= 1f && isRunning) {
            run.step()
            rest -= 1f
        }
        if (run.held != before) save()
    }

    /** `false` = it is not possible right now. */
    fun act(m: SiegeMove): Boolean {
        if (isOver || run.act(m).not()) return false
        save()
        return true
    }

    /** The player leaves the field, or the app goes to the background. */
    fun leave() = save()

    fun giveUp() {
        gaveUp = true
    }

    fun save() {
        // The end is no place to go on from. The run goes when its last report is written down.
        if (isOver.not()) store.save(mode, SavedRun(id, rules, run.config, SiegeMoves.encode(run.moves), run.step, run.held, shownWave, reported, recordBefore, discovered))
    }

    // ---------------------------------------------------------------- For the reporter

    /** A section is complete, or the run is over, and nothing was written down about it. */
    internal val hasNews: Boolean get() = refused == null && result == null && lastReportMade.not() && (isOver || run.offer != null && run.wave > 0 && run.held > reported)

    /** Everything up to now. The run is saved with it: whoever goes on from an older save would not fit to what the server knows. */
    internal fun report(): SiegeReportRequest {
        reported = run.held
        lastReportMade = isOver
        save()
        return SiegeReportRequest(SiegeMoves.encode(run.moves), run.step, run.held, isOver)
    }

    /** The answer to [r]. */
    internal fun accept(r: SiegeReportRequest, answer: SiegeResultDto) {
        discovered = discovered + answer.discovered
        run.learn(answer.seeds)
        // Without a new seed for the newest state it would never go on: phone and server have counted differently.
        val stuck = r.until == run.step && run.waitsForSeed
        if (answer.over || stuck) {
            result = answer
            isReported = true
        }
        save()
    }

    /** The run counts for nothing any more, [reason] tells the player why. */
    internal fun close(reason: String) {
        refused = reason
        store.save(mode, null)
    }

    companion object {
        /** After a longer frame the game goes on a little later instead of jumping. */
        private const val LONGEST_FRAME_SEC = 0.25f

        /** `null` if the run cannot be played again exactly as it was, for example because the numbers have changed. Takes a moment for a long run. */
        fun resume(b: SiegeBalance, saved: SavedRun, store: SiegeStore): SiegeSession? = runCatching {
            val moves = SiegeMoves.decode(saved.moves) ?: return null
            val again = replay(b, saved.config, moves, saved.until)
            if (again.clean.not() || again.run.step != saved.until || again.run.end != null) return null
            SiegeSession(again.run, saved.id, saved.rules, store, saved.recordBefore, saved.discovered, saved.reported)
        }.getOrNull()
    }
}
