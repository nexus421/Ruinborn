package bayern.kickner.ruinborn.shared.siege

import bayern.kickner.ruinborn.shared.balance.SiegeBalance

/** What an HQ level adds to the minigame. */
sealed interface SiegeStep {
    data object Start : SiegeStep
    data class NewTower(val tower: SiegeTower) : SiegeStep
    data class HigherLevel(val tower: SiegeTower, val level: Int) : SiegeStep
    data object MorePlots : SiegeStep
}

/** What an HQ level allows: [maxLevel] of every tower that is unlocked, and the building plots. */
class SiegeRung(val step: SiegeStep, val maxLevel: Map<SiegeTower, Int>, val plots: Int)

/** Every HQ level brings exactly one thing: a new tower, a building plot, or a higher level for the tower that is lowest. */
class SiegeLadder(b: SiegeBalance, maxHq: Int = 100) {
    private val rungs: List<SiegeRung>

    init {
        val max = LinkedHashMap<SiegeTower, Int>()
        SiegeTower.entries.filter { b.towers.getValue(it).unlockHq == 1 }.forEach { max[it] = b.startMaxLevel }
        var plots = b.plots
        val all = mutableListOf(SiegeRung(SiegeStep.Start, max.toMap(), plots))
        for (hq in 2..maxHq) {
            val new = SiegeTower.entries.firstOrNull { b.towers.getValue(it).unlockHq == hq }
            val step = if (new != null) {
                max[new] = maxOf(b.startMaxLevel, max.values.min() - 1)
                SiegeStep.NewTower(new)
            } else if (hq in b.extraPlotHq) {
                plots++
                SiegeStep.MorePlots
            } else {
                val lowest = SiegeTower.entries.filter { it in max }.minBy { max.getValue(it) }
                max[lowest] = max.getValue(lowest) + 1
                SiegeStep.HigherLevel(lowest, max.getValue(lowest))
            }
            all += SiegeRung(step, max.toMap(), plots)
        }
        rungs = all
    }

    /** The highest HQ level. */
    val top: Int get() = rungs.size

    fun at(hq: Int): SiegeRung = rungs[hq.coerceIn(1, rungs.size) - 1]
}
