package bayern.kickner.ruinborn.server.sim

import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegePlot
import bayern.kickner.ruinborn.shared.siege.SiegeRandom
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeWaves
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.Zombie
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Plays the minigame sensibly, but not perfectly. It sets how hard the alarms are and shows what a change of the numbers does. [skill]: 0 builds and
 * picks at random, 1 thinks every decision through. With [only] it builds nothing but these towers.
 */
class SiegeBot(private val b: SiegeBalance, private val run: SiegeRun, private val skill: Double = 1.0, seed: Int = 1, private val only: Set<SiegeTower>? = null) {
    private val r = SiegeRandom(seed)
    private val cover = HashMap<List<Any>, Double>()
    private var seen = -1
    private var mix: Map<SiegeZombie, Double> = emptyMap()

    /** Road tiles a tower on this plot reaches, as an average of the lanes. */
    private fun reach(x: Int, y: Int, range: Double, min: Double = 0.0): Double = cover.getOrPut(listOf(x, y, range, min)) {
        run.map.tiles.count { t -> far(t.x, t.y, x, y).let { it <= range * range && it >= min * min } } / run.map.lanes.size.toDouble()
    }

    /** How well a tower fits what the next three waves bring, with a little of everything in reserve. */
    private fun fits(t: SiegeTower): Double {
        if (seen != run.nextWave) {
            seen = run.nextWave
            val next = RESERVE.toMutableMap()
            var w = seen
            while (w < seen + 3 && run.knows(w) && (run.config.mode == SiegeMode.ENDLESS || w <= b.alarm.waves)) {
                run.waveInfo(w).units.forEach { u -> next[u.zombie] = next.getValue(u.zombie) + u.count * b.zombies.getValue(u.zombie).hp * u.hp / 160 }
                w++
            }
            mix = next
        }
        val against = b.towers.getValue(t).against
        return SiegeZombie.entries.fold(0.0) { a, z -> a + mix.getValue(z) * (against[z] ?: 1.0) } / SiegeZombie.entries.fold(0.0) { a, z -> a + mix.getValue(z) }
    }

    private fun worth(t: SiegeTower, p: SiegePlot, level: Int): Double {
        val c = run.preview(t, p, level)
        val towers = run.towers
        if (t == SiegeTower.RADIO) {
            return towers.filter { it.kind != SiegeTower.RADIO && far(it.x, it.y, p.x, p.y) <= c.range * c.range }
                .fold(0.0) { a, o -> a + o.power.dps * MANY.getValue(o.kind) * reach(o.x, o.y, o.power.range, o.power.minRange) * c.boost }
        }
        var v = c.dps * MANY.getValue(t) * fits(t) * reach(p.x, p.y, c.range, c.minRange)
        if (t == SiegeTower.WIRE) {
            val helped = towers.filter { it.kind != SiegeTower.WIRE && it.kind != SiegeTower.RADIO && far(it.x, it.y, p.x, p.y) <= (it.power.range + 0.8) * (it.power.range + 0.8) }
                .fold(0.0) { a, o -> a + o.power.dps * MANY.getValue(o.kind) * c.slow * reach(p.x, p.y, c.range) * 0.45 }
            v += helped / (1 + towers.count { it.kind == SiegeTower.WIRE && far(it.x, it.y, p.x, p.y) < 2.2 * 2.2 } * 1.5)
        } else {
            v *= 1.15 - 0.5 * towers.count { it.kind == t } / max(1, towers.size)
        }
        return v
    }

    private class Idea(val value: Double, val cost: Int, val move: SiegeMove)

    /** One look at the field, with at most one move. */
    fun think() {
        if (run.end != null) return
        run.offer?.let { offer ->
            var i = r.below(offer.size)
            if (r.next() < skill) i = offer.mapIndexed { k, f -> LIKE.getValue(f) * (0.85 + 0.3 * r.next()) to k }.sortedByDescending { it.first }.first().second
            run.act(SiegeMove.Pick(i))
            return
        }
        val (own, free) = run.plots.partition { it.tower != null }
        val kinds = run.maxLevel.keys.filter { only == null || it in only }
        if (r.next() > skill) return guess(own, free, kinds)

        val ideas = mutableListOf<Idea>()
        for (p in free) for (t in kinds) b.towers.getValue(t).cost.let { cost -> ideas += Idea(worth(t, p, run.startLevel(t)) / cost, cost, SiegeMove.Build(p.index, t)) }
        for (p in own) {
            val t = p.tower!!
            if (t.level >= run.maxLevel.getValue(t.kind)) continue
            val cost = b.towers.getValue(t.kind).upgrade
            ideas += Idea((worth(t.kind, p, t.level + 1) - worth(t.kind, p, t.level)) / cost, cost, SiegeMove.Upgrade(p.index))
        }
        ideas.sortByDescending { it.value }
        val can = ideas.firstOrNull { it.cost <= run.scrap }
        // Saving for something better only works if something stands already and nobody is close to the gate.
        val hurry = own.size < 4 || run.zombies.any { it.left < 5 }
        if (can != null && (hurry || can.value >= ideas.first().value * 0.6)) {
            run.act(can.move)
            return
        }
        if (throwGrenade(hurry)) return
        if (run.wave == 0) {
            run.act(SiegeMove.Call)
            return
        }
        if (run.lives < run.maxLives && run.scrap > b.repairCost * (if (run.lives < 10) 1 else 3) + (ideas.firstOrNull()?.cost ?: 0)) run.act(SiegeMove.Repair)
    }

    private fun guess(own: List<SiegePlot>, free: List<SiegePlot>, kinds: List<SiegeTower>) {
        val p = if (free.isNotEmpty() && (r.next() < 0.6 || own.isEmpty())) free[r.below(free.size)] else null
        val move = if (p != null) SiegeMove.Build(p.index, kinds[r.below(kinds.size)]) else if (own.isNotEmpty()) SiegeMove.Upgrade(own[r.below(own.size)].index) else null
        if (move != null && run.act(move)) return
        if (run.wave == 0 && run.scrap < 50) run.act(SiegeMove.Call)
    }

    /** Grenades are rare: only for a crowd, or if it burns at the gate. */
    private fun throwGrenade(hurry: Boolean): Boolean {
        if (run.grenadeReady.not() || run.zombies.isEmpty()) return false
        fun near(z: Zombie) = run.zombies.count { far(it.x, it.y, z.x, z.y) < 1.5 }
        val z = run.zombies.filter { it.left < if (run.grenades >= run.maxGrenades) 18 else 9 }.map { near(it) - it.left * 0.15 to it }.sortedByDescending { it.first }.firstOrNull()?.second ?: return false
        return near(z) >= (if (hurry) 2 else 5) && run.act(SiegeMove.Grenade((z.x * 100).roundToInt(), ((z.y + z.dy * 0.4) * 100).roundToInt()))
    }

    private companion object {
        /** How many zombies a shot of this tower usually hits. */
        val MANY = mapOf(
            SiegeTower.MG to 0.85, SiegeTower.WIRE to 1.6, SiegeTower.SNIPER to 1.0, SiegeTower.MORTAR to 2.3, SiegeTower.FLAME to 2.6, SiegeTower.TESLA to 2.7, SiegeTower.ROCKET to 3.2, SiegeTower.RADIO to 0.0,
        )
        val RESERVE = mapOf(
            SiegeZombie.WALKER to 2.0, SiegeZombie.BITER to 1.0, SiegeZombie.ARMORED to 1.0, SiegeZombie.BASHER to 1.0, SiegeZombie.MUTANT to 1.0, SiegeZombie.NIGHTMARE to 0.5, SiegeZombie.BOSS to 1.0,
        )
        val LIKE = mapOf(
            SiegeFind.BURN_MG to 1.0, SiegeFind.HEAVY to 1.0, SiegeFind.BARBS to 0.8, SiegeFind.COILS to 0.9, SiegeFind.SCOPE to 1.1, SiegeFind.THROUGH to 1.1, SiegeFind.BORE to 1.2, SiegeFind.LEAD to 0.9,
            SiegeFind.NAPALM to 1.1, SiegeFind.ANTENNA to 0.7, SiegeFind.OVERLOAD to 1.2, SiegeFind.CLUSTER to 1.2, SiegeFind.AMMO to 1.3, SiegeFind.DRILL to 1.2, SiegeFind.GLASS to 1.0, SiegeFind.SCRAP to 1.0,
            SiegeFind.PARTS to 1.0, SiegeFind.BELT to 0.8, SiegeFind.PLOTS to 1.2, SiegeFind.GATE to 0.5, SiegeFind.STAR to 1.1, SiegeFind.CHAIN to 0.9, SiegeFind.LAST to 1.0, SiegeFind.FEW to 0.2,
            SiegeFind.MIX to 1.2, SiegeFind.SERIAL to 0.8, SiegeFind.INTEREST to 0.9, SiegeFind.BOUNTY to 0.7, SiegeFind.RISK to 0.8,
        )

        fun far(x: Int, y: Int, px: Int, py: Int): Double = far(x.toDouble(), y.toDouble(), px.toDouble(), py.toDouble())
        fun far(x: Double, y: Double, px: Double, py: Double): Double = (x - px) * (x - px) + (y - py) * (y - py)
    }
}

/** A whole run as fast as possible, or as far as its sections are known. The bot does something every [pause] steps: 110 is a decent player, 220 a slow one. */
fun playSiege(b: SiegeBalance, config: SiegeConfig, skill: Double, pause: Int, attempt: Int = 0, waves: SiegeWaves = SiegeWaves(b), ladder: SiegeLadder = SiegeLadder(b), only: Set<SiegeTower>? = null): SiegeRun {
    val run = SiegeRun(b, config, waves, ladder)
    val bot = SiegeBot(b, run, skill, (config.seed xor 77) + attempt * 1013, only)
    while (run.end == null && run.step < 90 * 60 * TICKS) {
        if (run.offer != null) {
            if (run.waitsForSeed) break
            bot.think()
            continue
        }
        run.step()
        if (run.step % pause == 0) bot.think()
    }
    return run
}
