package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeReplay
import bayern.kickner.ruinborn.shared.siege.TimedMove
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/**
 * Plays runs of the minigame again to find out what they are worth, one after the other and never in the engine: everybody else plays on while a
 * replay takes its time. [replay] plays the moves of a run up to a step.
 */
class SiegeReferee(private val scope: CoroutineScope, private val clock: Clock, private val replay: (SiegeConfig, List<TimedMove>, Int) -> SiegeReplay) {
    /** The latest report of a player. */
    private class Case(val run: Long, val moves: List<TimedMove>, val until: Int) {
        lateinit var result: Deferred<SiegeReplay>

        /** Set before [result] is there. */
        @Volatile
        var doneAt = 0L

        fun isAbout(run: Long, moves: List<TimedMove>, until: Int) = this.run == run && this.until == until && this.moves == moves
    }

    private val oneAtATime = Dispatchers.Default.limitedParallelism(1)
    private val cases = HashMap<Long, Case>()

    /**
     * The result for [moves] up to step [until], `null` while a different report of this player is still being played: nobody can queue up more
     * than one. The app sends a request again when no answer comes, so the same report gets the replay that is running or has just finished.
     */
    suspend fun play(pid: Long, run: SiegeRunRow, moves: List<TimedMove>, until: Int): SiegeReplay? = caseOf(pid, run, moves, until)?.result?.await()

    @Synchronized
    private fun caseOf(pid: Long, run: SiegeRunRow, moves: List<TimedMove>, until: Int): Case? {
        val now = clock.now()
        cases.values.removeIf { it.result.isCompleted && (it.result.isCancelled || now - it.doneAt > KEEP_MS) }
        cases[pid]?.let { last ->
            if (last.isAbout(run.id, moves, until)) return last
            if (last.result.isCompleted.not()) return null
        }
        val case = Case(run.id, moves, until)
        // Not in the scope of the request: if the connection breaks, the repeated one finds the result.
        case.result = scope.async(oneAtATime) { replay(run.config, moves, until).also { case.doneAt = clock.now() } }
        cases[pid] = case
        return case
    }

    private companion object {
        const val KEEP_MS = 2 * 60_000L
    }
}
