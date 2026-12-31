package bayern.kickner.ruinborn.shared.siege

import bayern.kickner.ruinborn.shared.balance.SiegeBalance

/** [run] as far as it could be played. [clean] = every move worked at its step, like it did for the player. */
class SiegeReplay(val run: SiegeRun, val clean: Boolean)

/**
 * Plays a run again from its [moves] up to step [until], or up to its end. The app continues a saved run this way, and the server finds out what
 * a run is worth. It always comes to an end, whatever the moves are: a move that does not work, comes too early or is missing stops it there.
 */
fun replay(b: SiegeBalance, config: SiegeConfig, moves: List<TimedMove>, until: Int): SiegeReplay {
    val run = SiegeRun(b, config)
    var next = 0

    /** `false` = a move did not work. */
    fun movesOfThisStep(): Boolean {
        while (next < moves.size && moves[next].at <= run.step) {
            if (moves[next].at < run.step || run.act(moves[next].move).not()) return false
            next++
        }
        return true
    }
    if (movesOfThisStep().not()) return SiegeReplay(run, false)
    while (run.step < until && run.end == null && run.offer == null) {
        run.step()
        if (movesOfThisStep().not()) return SiegeReplay(run, false)
    }
    return SiegeReplay(run, next == moves.size)
}
