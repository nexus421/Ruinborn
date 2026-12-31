package bayern.kickner.ruinborn.shared.siege

import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import kotlin.math.abs
import kotlin.math.sign

data class SiegeTile(val x: Int, val y: Int)

/** A straight piece of a road. It begins [from] tiles behind the start of its lane. */
class SiegeSegment(val x: Int, val y: Int, val dx: Int, val dy: Int, val from: Int, val length: Int)

class SiegeLane(corners: List<SiegeTile>) {
    val segments: List<SiegeSegment>
    val length: Int

    /** Every tile of the lane in the order it is walked. */
    val tiles: List<SiegeTile>

    init {
        val parts = mutableListOf<SiegeSegment>()
        val walked = mutableListOf(corners.first())
        var way = 0
        corners.zipWithNext { a, b ->
            val n = abs(b.x - a.x) + abs(b.y - a.y)
            val s = SiegeSegment(a.x, a.y, (b.x - a.x).sign, (b.y - a.y).sign, way, n)
            parts += s
            for (k in 1..n) walked += SiegeTile(a.x + s.dx * k, a.y + s.dy * k)
            way += n
        }
        segments = parts
        length = way
        tiles = walked
    }
}

/** The field of a run: roads and the plots beside them, best ones first. */
class SiegeMap private constructor(val name: String, val lanes: List<SiegeLane>, val spots: List<SiegeTile>, val ease: Double) {
    /** Road tiles of all lanes one after the other. Where lanes meet, a tile is in here several times. */
    val tiles: List<SiegeTile> = lanes.flatMap { it.tiles }
    val gateX: Int = lanes.first().tiles.last().x

    companion object {
        /** A plot touches a road, also over a corner. The more road is within this distance (squared), the better it is. */
        private const val NEAR = 2
        private const val GOOD = 5.3

        /** Luck counts as much as so many road tiles, so that not always the same plots are chosen. */
        private const val LUCK = 7

        /** Plots that a find can add later. */
        private const val SPARE = 8

        /** [plots] = number of plots at the start. The endless mode takes one of the maps, the alarm always the own gate. Half of them are mirrored. */
        fun of(b: SiegeBalance, seed: Int, mode: SiegeMode, plots: Int): SiegeMap {
            val r = SiegeRandom(seed xor 0x5bd1e995)
            val roll = r.below(b.maps.size)
            val plan = if (mode == SiegeMode.ALARM) b.alarm.map else b.maps[roll]
            val mirrored = r.next() < 0.5
            val lanes = plan.corners().map { lane -> SiegeLane(lane.map { (x, y) -> SiegeTile(if (mirrored) FIELD_W - 1 - x else x, y) }) }
            val road = lanes.flatMap { it.tiles }
            val taken = road.toSet()
            val candidates = mutableListOf<Pair<SiegeTile, Double>>()
            for (y in 0..FIELD_H - 2) for (x in 0 until FIELD_W) {
                val spot = SiegeTile(x, y)
                if (spot in taken) continue
                var near = false
                var score = 0
                for (t in road) {
                    val d = (t.x - x) * (t.x - x) + (t.y - y) * (t.y - y)
                    if (d <= NEAR) near = true
                    if (d <= GOOD) score++
                }
                if (near) candidates += spot to score + r.next() * LUCK
            }
            // Never right beside each other, only over a corner. That keeps the field open.
            val chosen = mutableListOf<SiegeTile>()
            for ((s, _) in candidates.sortedByDescending { it.second }) {
                if (chosen.none { abs(it.x - s.x) + abs(it.y - s.y) == 1 }) chosen += s
                if (chosen.size >= plots + SPARE) break
            }
            return SiegeMap(plan.name, lanes, chosen, plan.ease)
        }
    }
}
