package bayern.kickner.ruinborn.shared.siege

/**
 * The moves of a run as a short text, for the server and for saving. Each move is the number of steps since the one before, a letter and its numbers:
 * `240b3,0 35u3,1 0c 610g412,350 90f2`. As JSON, long runs would be larger than a request may be.
 */
object SiegeMoves {
    /** More than anybody needs, test players make 100 to 250. */
    const val MAX = 2_000

    fun encode(moves: List<TimedMove>): String {
        var before = 0
        return moves.joinToString(" ") { (at, m) ->
            val steps = at - before
            before = at
            steps.toString() + when (m) {
                is SiegeMove.Build -> "b${m.plot},${m.tower.ordinal}"
                is SiegeMove.Upgrade -> "u${m.plot},${m.levels}"
                is SiegeMove.Sell -> "s${m.plot}"
                SiegeMove.Call -> "c"
                is SiegeMove.Grenade -> "g${m.x},${m.y}"
                SiegeMove.Repair -> "r"
                is SiegeMove.Pick -> "f${m.index}"
            }
        }
    }

    /** `null` if the text is not the moves of a run, or there are more than [MAX]. */
    fun decode(text: String): List<TimedMove>? {
        if (text.isEmpty()) return emptyList()
        val parts = text.split(' ', limit = MAX + 1)
        if (parts.size > MAX) return null
        var at = 0L
        return parts.map { p ->
            val hit = FORMAT.matchEntire(p) ?: return null
            at += hit.groupValues[1].toLong()
            if (at > Int.MAX_VALUE) return null
            val numbers = hit.groupValues[3].split(',').filter { it.isNotEmpty() }.map { it.toInt() }
            TimedMove(at.toInt(), move(hit.groupValues[2], numbers) ?: return null)
        }
    }

    private fun move(letter: String, n: List<Int>): SiegeMove? = when {
        letter == "b" && n.size == 2 -> SiegeTower.entries.getOrNull(n[1])?.let { SiegeMove.Build(n[0], it) }
        letter == "u" && n.size == 2 -> SiegeMove.Upgrade(n[0], n[1])
        letter == "s" && n.size == 1 -> SiegeMove.Sell(n[0])
        letter == "c" && n.isEmpty() -> SiegeMove.Call
        letter == "g" && n.size == 2 -> SiegeMove.Grenade(n[0], n[1])
        letter == "r" && n.isEmpty() -> SiegeMove.Repair
        letter == "f" && n.size == 1 -> SiegeMove.Pick(n[0])
        else -> null
    }

    private val FORMAT = Regex("([0-9]{1,8})([a-z])((?:-?[0-9]{1,5})?(?:,-?[0-9]{1,5})?)")
}
