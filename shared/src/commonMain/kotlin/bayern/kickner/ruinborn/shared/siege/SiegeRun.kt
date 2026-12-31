package bayern.kickner.ruinborn.shared.siege

import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.balance.TowerBalance
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One zombie on the field. [x] and [y] are where it is, [way] how far it has walked. */
class Zombie(val id: Int, val kind: SiegeZombie, val boss: SiegeBoss?, val wave: Int, val lane: Int, val maxHp: Double, val speed: Double, val sideX: Double, val sideY: Double, var way: Double) {
    var hp = maxHp
    var x = 0.0
    var y = 0.0
    var dx = 0
    var dy = 1

    /** Where it was one step earlier. Pictures between two steps need both. */
    var lastX = 0.0
    var lastY = 0.0

    /** Tiles that are left up to the gate. */
    var left = 0.0
    var slow = 0.0
    var slowUntil = 0
    var burn = 0.0
    var burnUntil = 0.0
    var skillAt = 0.0
    internal var segment = 0
    val alive: Boolean get() = hp > 0
}

/** What a tower can do right now, with everything that helps it. */
class TowerPower(
    val range: Double,
    val minRange: Double,
    val damage: Double,
    val every: Double,
    val dps: Double,
    val splash: Double,
    val burn: Double,
    val slow: Double,
    val boost: Double,
    val chain: Int,
    /** Road tiles with wire on them. */
    val wire: Set<SiegeTile>,
)

class Tower(val kind: SiegeTower, val plot: Int, val x: Int, val y: Int, var level: Int, var paid: Int, var readyAt: Double) {
    var shots = 0
    lateinit var power: TowerPower
        internal set

    /** Where it aims, only for the picture. */
    var aimX = 0.0
    var aimY = 1.0
}

class SiegePlot(val index: Int, val x: Int, val y: Int) {
    var tower: Tower? = null
}

/** A shell or rocket on its way to ([x], [y]). */
class Shell(val from: Int, val at: Int, val fromX: Double, val fromY: Double, val x: Double, val y: Double, val radius: Double, val damage: Double, val source: SiegeTower?)

private class Coming(val at: Int, val kind: SiegeZombie, val hp: Double, val lane: Int, val wave: Int, val strength: Int, val boss: SiegeBoss?)

/** What happens during a step, for pictures and texts. The server does not need it. */
interface SiegeListener {
    fun onShot(tower: Tower, target: Zombie, strong: Boolean, weak: Boolean) {}
    fun onDischarge(tower: Tower, hit: List<Zombie>) {}
    fun onBlast(x: Double, y: Double, radius: Double, source: SiegeTower?) {}
    fun onDeath(zombie: Zombie, burning: Boolean) {}
    fun onLeak(zombie: Zombie, lives: Int) {}
    fun onBossSkill(zombie: Zombie) {}
    fun onWave(wave: Int) {}
    fun onHeld(wave: Int) {}
}

/** Numbers that decide about new finds, and what the simulation shows. */
class SiegeStats {
    var kills = 0
    var leaks = 0
    var mostTowers = 0
    var mostScrap = 0.0
    var cleanBoss = false
    val built = mutableSetOf<SiegeTower>()
    val damage = DoubleArray(SiegeTower.entries.size)
    var grenadeDamage = 0.0
    internal val leaksByWave = mutableMapOf<Int, Int>()
}

enum class SiegeEnd { WON, LOST }

/**
 * One run of the minigame. The same config and the same moves always give the same run, on every device (see `SiegeGoldenTest`). Therefore the
 * phone plays it, and the server plays it again to know the result.
 *
 * Only + − × ÷ and square roots are allowed in here, and their order is part of the rules. No `pow`, `exp` or angles, no hash tables that are
 * walked through, no other random numbers than [SiegeRandom].
 */
class SiegeRun(val b: SiegeBalance, config: SiegeConfig, private val waves: SiegeWaves = SiegeWaves(b), ladder: SiegeLadder = SiegeLadder(b)) {
    /** Everything the run is made of, with the seeds of all sections known so far. This is what is saved. */
    var config: SiegeConfig = config
        private set
    private var r = randomOf(config.seed)
    private val rung = ladder.at(config.hq)
    val maxLevel: Map<SiegeTower, Int> = rung.maxLevel
    val map = SiegeMap.of(b, config.seed, config.mode, rung.plots)
    private val spare = map.spots.drop(rung.plots).toMutableList()
    val plots: MutableList<SiegePlot> = map.spots.take(rung.plots).mapIndexed { i, s -> SiegePlot(i, s.x, s.y) }.toMutableList()
    var listener: SiegeListener? = null

    /** Waves that were skipped. In an alarm the strength begins that far up, but the player counts from one. */
    private val skip = if (config.mode == SiegeMode.ALARM) alarmStart(config.hq) else config.start
    private val shownSkip = if (config.mode == SiegeMode.ALARM) 0 else skip
    private val lastWave = if (config.mode == SiegeMode.ALARM) b.alarm.waves else Int.MAX_VALUE
    private val startLives = if (config.mode == SiegeMode.ALARM) alarmLives(b, config.hq, config.wall) else b.lives
    private val soft = config.strength / 100.0

    var step = 0
        private set
    var wave = 0
        private set

    /** Waves that are done. This is what counts. */
    var held = 0
        private set
    var lives = startLives
        private set
    var scrap: Double = (b.scrap + skippedScrap(skip)).toDouble()
        private set
    var grenades = b.grenade.start
        private set
    private var grenadeAt = 0.0
    val finds = mutableListOf<SiegeFind>()

    /** The player has to pick one of these before it goes on. */
    var offer: List<SiegeFind>? = null
        private set
    var end: SiegeEnd? = null
        private set
    var zombies: MutableList<Zombie> = mutableListOf()
        private set
    var shells: List<Shell> = emptyList()
        private set

    /** Towers in the order of their plots. */
    var towers: List<Tower> = emptyList()
        private set
    var fog = false
        private set
    val stats = SiegeStats()

    /** Everything that worked, in order. This is what is saved and sent. */
    val moves = mutableListOf<TimedMove>()

    private val pool = SiegeFind.entries.filter { f ->
        val n = b.finds.getValue(f)
        (n.task == null || f in config.found) && (n.tower == null || n.tower in maxLevel)
    }
    private var queue: List<Coming> = emptyList()
    private val open = mutableMapOf<Int, Int>()
    private var speed = 1.0

    /** Step at which the next wave comes, `null` before the first one: there is no hurry to build. */
    private var nextAt: Int? = null
    private var lastSpawn = 0
    private var nextId = 1
    private var star: Tower? = null
    private var owed = skip / b.findEvery

    /** Finds the player chooses before the first wave, for the waves that were skipped. */
    val startFinds: Int get() = skip / b.findEvery

    /** Step at which each section began. */
    val sectionSteps: List<Int> get() = begun
    private val begun = mutableListOf(0)

    init {
        stats.mostScrap = scrap
        if (owed > 0) makeOffer()
    }

    // ---------------------------------------------------------------- What the screen shows

    val nextWave: Int get() = wave + 1 + if (wave < shownSkip) shownSkip - wave else 0
    val isLastWave: Boolean get() = nextWave > lastWave
    val maxLives: Int get() = startLives + sum(SiegeFind.GATE).toInt()
    val maxGrenades: Int get() = b.grenade.max + sum(SiegeFind.BELT).toInt()

    /** Only for a wave of a section that is known, see [knows]. */
    fun waveInfo(wave: Int): SiegeWave = waves.wave(seedOf(wave), strengthOf(wave), (wave - 1) % 10 + 1, config.theme, seedOf((wave - 1) / 10 * 10 + 1))

    /** `false` = nobody can say yet what this wave is going to be. */
    fun knows(wave: Int): Boolean = config.seeds?.let { sectionOf(wave) <= it.size } ?: true

    /** The next section is not known yet, so the find has to wait for the server. */
    val waitsForSeed: Boolean get() = offer != null && wave > 0 && knows(wave + 1).not()

    /** The server has handed out more [seeds]. An older answer that arrives late changes nothing. */
    fun learn(seeds: List<Int>) {
        if (seeds.size > (config.seeds ?: return).size) config = config.copy(seeds = seeds)
    }

    /** Zombies of the current wave are still on their way to the field. */
    val spawning: Boolean get() = queue.isNotEmpty()

    /** Before the next find everybody has to be gone. */
    val waiting: Boolean get() = wave > shownSkip && wave % b.findEvery == 0 && held < wave

    /** Steps until the next wave comes by itself, `null` while nobody knows. */
    val stepsToNext: Int? get() = nextAt?.let { max(0, it - step) }
    val callBonus: Int get() = nextAt?.let { max(0, ((it - step) / TICKS.toDouble() * b.callPerSec).roundToInt()) } ?: 0
    val grenadeReady: Boolean get() = grenades > 0 && step >= grenadeAt && wave > 0
    val canCall: Boolean get() = end == null && queue.isEmpty() && offer == null && isLastWave.not() && waiting.not()

    fun startLevel(t: SiegeTower): Int = maxLevel.getValue(t).let { min(it, max(1, it / b.newTowerShare) + sum(SiegeFind.PARTS).toInt()) }

    /** Whether [t] is the one the find [SiegeFind.STAR] means. */
    fun isStar(t: Tower): Boolean = t === star
    fun sellValue(t: Tower): Int = (t.paid * b.sellShare).roundToInt()

    /** What a tower of this kind could do on a plot, for the choice before building. */
    fun preview(kind: SiegeTower, plot: SiegePlot, level: Int = startLevel(kind)): TowerPower = power(Tower(kind, plot.index, plot.x, plot.y, level, 0, 0.0))

    // ---------------------------------------------------------------- Moves

    /** Makes a move and remembers it. `false` = it is not possible right now and nothing has happened. */
    fun act(m: SiegeMove): Boolean {
        if (end != null || apply(m).not()) return false
        moves += TimedMove(step, m)
        if (moves.size >= SiegeMoves.MAX) end = SiegeEnd.LOST
        return true
    }

    private fun apply(m: SiegeMove): Boolean {
        when (m) {
            is SiegeMove.Build -> {
                val p = plots.getOrNull(m.plot) ?: return false
                val cost = b.towers.getValue(m.tower).cost
                if (p.tower != null || m.tower !in maxLevel || scrap < cost) return false
                scrap -= cost
                p.tower = Tower(m.tower, p.index, p.x, p.y, startLevel(m.tower), cost, (step + BUILD_STEPS).toDouble())
                stats.built += m.tower
                stats.mostTowers = max(stats.mostTowers, plots.count { it.tower != null })
                refresh()
            }
            is SiegeMove.Upgrade -> {
                val t = plots.getOrNull(m.plot)?.tower ?: return false
                val cost = b.towers.getValue(t.kind).upgrade
                if (m.levels < 1 || t.level >= maxLevel.getValue(t.kind) || scrap < cost) return false
                var n = m.levels
                while (n > 0 && t.level < maxLevel.getValue(t.kind) && scrap >= cost) {
                    scrap -= cost
                    t.paid += cost
                    t.level++
                    n--
                }
                refresh()
            }
            is SiegeMove.Sell -> {
                val p = plots.getOrNull(m.plot) ?: return false
                scrap += sellValue(p.tower ?: return false)
                p.tower = null
                refresh()
            }
            SiegeMove.Call -> {
                if (canCall.not()) return false
                scrap += callBonus
                nextAt = step
            }
            is SiegeMove.Grenade -> {
                if (grenadeReady.not()) return false
                val g = b.grenade
                grenades--
                grenadeAt = step + g.pauseSec * TICKS
                shells = shells + Shell(step, step + (g.flightSec * TICKS).roundToInt(), map.gateX.toDouble(), GATE_Y, m.x / 100.0, m.y / 100.0, g.radius, g.damage * waves.life(max(1, strengthOf(wave))), null)
            }
            SiegeMove.Repair -> {
                if (scrap < b.repairCost || lives >= maxLives) return false
                scrap -= b.repairCost
                lives++
            }
            is SiegeMove.Pick -> {
                val f = offer?.getOrNull(m.index) ?: return false
                if (waitsForSeed) return false
                finds += f
                offer = null
                if (f == SiegeFind.GATE) lives += b.finds.getValue(f).value.toInt()
                if (f == SiegeFind.PLOTS) repeat(b.finds.getValue(f).value.toInt()) { spare.removeFirstOrNull()?.let { plots += SiegePlot(plots.size, it.x, it.y) } }
                refresh()
                if (owed > 0) owed--
                if (owed > 0) makeOffer() else if (wave > 0) {
                    nextAt = max(nextAt ?: 0, step + steps(b.findGapSec))
                    if (config.seeds != null) {
                        r = randomOf(seedOf(wave + 1))
                        begun += step
                    }
                }
            }
        }
        return true
    }

    // ---------------------------------------------------------------- Course

    fun step() {
        if (end != null || offer != null) return
        step++
        val now = step
        while (queue.isNotEmpty() && queue.first().at <= now) {
            val c = queue.first()
            queue = queue.drop(1)
            spawn(c)
        }
        val effects = now % EFFECT_TICKS == 0
        // By number: whoever a boss calls joins the list and walks in the same step.
        var i = 0
        while (i < zombies.size) {
            val z = zombies[i++]
            if (z.alive.not()) continue
            val n = b.zombies.getValue(z.kind)
            val slow = if (z.slowUntil > now && n.slowable) z.slow * (if (z.boss != null) b.bossSlow else 1.0) else 0.0
            z.way = z.way + z.speed * (1 - slow) * STEP
            z.lastX = z.x
            z.lastY = z.y
            place(z)
            if (effects) {
                if (z.burnUntil > now) hurt(z, z.burn * EFFECT_TICKS * STEP, SiegeTower.FLAME)
                else if (n.regen > 0 && z.alive) z.hp = min(z.maxHp, z.hp + z.maxHp * n.regen * EFFECT_TICKS * STEP)
            }
            if (z.boss != null && now >= z.skillAt && z.alive) useSkill(z, z.boss)
            if (z.alive && z.left <= AT_THE_GATE) {
                val cost = n.leak * (if (has(SiegeFind.RISK) > 0) b.finds.getValue(SiegeFind.RISK).second.toInt() else 1)
                lives -= cost
                stats.leaks++
                stats.leaksByWave[z.wave] = stats.leaksByWave.getValue(z.wave) + 1
                z.hp = -1.0
                gone(z)
                listener?.onLeak(z, cost)
            }
        }
        for (t in towers) fire(t, now, effects)
        if (shells.isNotEmpty()) {
            val (landing, flying) = shells.partition { it.at <= now }
            shells = flying
            landing.forEach { blast(it.x, it.y, it.radius, it.damage, it.source) }
        }
        if (zombies.any { it.alive.not() }) zombies = zombies.filterTo(mutableListOf()) { it.alive }
        if (lives <= 0) {
            lives = 0
            end = SiegeEnd.LOST
            return
        }
        advance(now)
        if (step >= MAX_STEPS && end == null) end = SiegeEnd.LOST
    }

    private fun advance(now: Int) {
        while (held < wave && (held < shownSkip || (open[held + 1] == 0 && queue.none { it.wave == held + 1 }))) {
            held++
            if (held <= shownSkip) continue
            val w = held
            scrap += (b.scrapPerWave + b.scrapPerWaveGrowth * strengthOf(w)) * (1 + sum(SiegeFind.SCRAP))
            grenades = max(grenades, min(maxGrenades, grenades + b.grenade.perWave + b.finds.getValue(SiegeFind.BELT).second.toInt() * has(SiegeFind.BELT)))
            if (has(SiegeFind.INTEREST) > 0) scrap = scrap * (1 + b.finds.getValue(SiegeFind.INTEREST).value)
            if (w % 10 == 0 && stats.leaksByWave[w] == 0) stats.cleanBoss = true
            listener?.onHeld(w)
            if (w >= lastWave) {
                end = SiegeEnd.WON
                return
            }
            if (w % b.findEvery == 0) {
                makeOffer()
                nextAt = now + steps(b.findGapSec)
            }
        }
        stats.mostScrap = max(stats.mostScrap, scrap)
        if (queue.isNotEmpty() || offer != null || wave >= lastWave || waiting) return
        if (zombies.isEmpty() && wave > 0) nextAt = min(nextAt ?: Int.MAX_VALUE, now + steps(b.clearGapSec))
        if (now >= (nextAt ?: Int.MAX_VALUE)) startWave()
    }

    private fun startWave() {
        wave = nextWave
        val info = waveInfo(wave)
        fog = info.fog
        speed = info.speed
        refresh()
        val all = info.units.flatMap { u -> List(u.count) { u } }
        val (boss, others) = all.partition { it.zombie == SiegeZombie.BOSS }
        val mixed = r.shuffled(others)
        val order = if (boss.isEmpty()) mixed else mixed.take(mixed.size / 2) + boss + mixed.drop(mixed.size / 2)
        val gap = info.spawnSec * TICKS / max(1, order.size)
        val strength = strengthOf(wave)
        queue = order.mapIndexed { i, u -> Coming(step + (i * gap + r.next() * gap * 0.5).roundToInt(), u.zombie, u.hp, r.below(map.lanes.size), wave, strength, info.boss) }.sortedBy { it.at }
        open[wave] = order.size
        stats.leaksByWave[wave] = 0
        lastSpawn = queue.last().at
        nextAt = lastSpawn + steps(b.waveGapSec)
        listener?.onWave(wave)
    }

    private fun spawn(c: Coming, way: Double = 0.0) {
        val n = b.zombies.getValue(c.kind)
        val life = waves.life(c.strength)
        val hp = n.hp * life * c.hp * soft / map.ease * (1 - b.spread / 2 + r.next() * b.spread)
        val sideX = (r.next() - 0.5) * SIDE
        val sideY = (r.next() - 0.5) * SIDE
        val pace = n.speed * (1 - b.spread / 2 + r.next() * b.spread) * speed
        val boss = c.boss.takeIf { c.kind == SiegeZombie.BOSS }
        val z = Zombie(nextId++, c.kind, boss, c.wave, c.lane, hp, pace, if (boss == null) sideX else 0.0, if (boss == null) sideY else 0.0, way)
        z.skillAt = step + b.bossFirstSec * TICKS
        place(z)
        z.lastX = z.x
        z.lastY = z.y
        zombies += z
    }

    private fun place(z: Zombie) {
        val lane = map.lanes[z.lane]
        while (z.segment < lane.segments.size - 1 && z.way >= lane.segments[z.segment].let { it.from + it.length }) z.segment++
        val s = lane.segments[z.segment]
        val t = z.way - s.from
        z.x = s.x + s.dx * t + z.sideX
        z.y = s.y + s.dy * t + z.sideY
        z.dx = s.dx
        z.dy = s.dy
        z.left = lane.length - z.way
    }

    private fun useSkill(z: Zombie, boss: SiegeBoss) {
        val n = b.bosses.getValue(boss)
        when (boss) {
            SiegeBoss.CALLER -> {
                z.skillAt = step + n.everySec * TICKS
                repeat(n.calls) { i ->
                    spawn(Coming(step, SiegeZombie.BITER, n.callHp, z.lane, z.wave, strengthOf(z.wave), null), max(0.0, z.way - CALL_GAP * i))
                    open[z.wave] = open.getValue(z.wave) + 1
                }
            }
            SiegeBoss.HEALER -> {
                z.skillAt = step + n.everySec * TICKS
                // No bosses, otherwise two of them would make each other unbeatable.
                for (o in zombies) if (o.boss == null && o.alive && sq(o.x - z.x) + sq(o.y - z.y) < sq(n.reach)) o.hp = min(o.maxHp, o.hp + o.maxHp * n.heal)
            }
            SiegeBoss.PLATED -> z.skillAt = Double.POSITIVE_INFINITY
        }
        if (boss != SiegeBoss.PLATED) listener?.onBossSkill(z)
    }

    // ---------------------------------------------------------------- Damage

    /** How well [source] works against this zombie. Grenades (`null`) work the same against everybody. */
    private fun effect(z: Zombie, source: SiegeTower?): Double {
        val against = b.towers[source ?: return 1.0]!!.against
        var v = against[z.kind] ?: 1.0
        if (z.boss == SiegeBoss.PLATED && (against[SiegeZombie.ARMORED] ?: 1.0) < 1) v = v * b.bosses.getValue(SiegeBoss.PLATED).weakFactor
        if (z.boss == SiegeBoss.HEALER && source == SiegeTower.FLAME) v = b.bosses.getValue(SiegeBoss.HEALER).fireFactor
        return if (source == SiegeTower.MG && has(SiegeFind.HEAVY) > 0) max(1.0, v) else v
    }

    private fun hurt(z: Zombie, damage: Double, source: SiegeTower?) {
        if (z.alive.not()) return
        val d = damage * effect(z, source)
        if (source != null) stats.damage[source.ordinal] += min(z.hp, d) else stats.grenadeDamage += min(z.hp, d)
        z.hp -= d
        if (z.alive.not()) kill(z)
    }

    private fun kill(z: Zombie) {
        val big = z.kind == SiegeZombie.BASHER || z.kind == SiegeZombie.NIGHTMARE || z.kind == SiegeZombie.BOSS
        scrap += b.zombies.getValue(z.kind).scrap * (1 + sum(SiegeFind.SCRAP)) * (if (big && has(SiegeFind.BOUNTY) > 0) b.finds.getValue(SiegeFind.BOUNTY).value else 1.0)
        stats.kills++
        val burning = z.burnUntil > step
        listener?.onDeath(z, burning)
        if (burning && has(SiegeFind.CHAIN) > 0) b.finds.getValue(SiegeFind.CHAIN).let { blast(z.x, z.y, it.second, z.maxHp * it.value, SiegeTower.FLAME) }
        gone(z)
    }

    private fun gone(z: Zombie) {
        open[z.wave] = open.getValue(z.wave) - 1
    }

    private fun ignite(z: Zombie, dps: Double, sec: Double) {
        val napalm = has(SiegeFind.NAPALM) > 0
        val n = b.finds.getValue(SiegeFind.NAPALM)
        z.burn = max(if (z.burnUntil > step) z.burn else 0.0, dps * (if (napalm) n.value else 1.0))
        z.burnUntil = max(z.burnUntil, step + sec * (if (napalm) n.second else 1.0) * TICKS)
    }

    private fun blast(x: Double, y: Double, radius: Double, damage: Double, source: SiegeTower?) {
        listener?.onBlast(x, y, radius, source)
        for (z in zombies) {
            val d = sq(z.x - x) + sq(z.y - y)
            if (z.alive && d <= sq(radius)) hurt(z, damage * (if (d > sq(radius) * b.splashCore) b.splashEdge else 1.0), source)
        }
    }

    // ---------------------------------------------------------------- Towers

    /** The one that is farthest, for a sniper the toughest one. */
    private fun target(t: Tower): Zombie? {
        val far = sq(t.power.range)
        val near = sq(t.power.minRange)
        var best: Zombie? = null
        var value = Double.NEGATIVE_INFINITY
        for (z in zombies) {
            if (z.alive.not()) continue
            val d = sq(z.x - t.x) + sq(z.y - t.y)
            if (d > far || d < near || z.y < FIRST_ROW) continue
            val v = if (t.kind == SiegeTower.SNIPER) z.hp - z.left * 0.01 else -z.left
            if (v > value) {
                value = v
                best = z
            }
        }
        return best
    }

    private fun fire(t: Tower, now: Int, effects: Boolean) {
        val n = b.towers.getValue(t.kind)
        when (t.kind) {
            SiegeTower.RADIO -> return
            SiegeTower.WIRE -> return if (effects) hold(t, now) else Unit
            SiegeTower.FLAME -> return if (effects) burn(t, n) else Unit
            else -> Unit
        }
        val p = t.power
        if (now < t.readyAt) return
        val z = target(t) ?: return
        val pause = p.every * TICKS
        t.readyAt = max(t.readyAt + pause, now + pause * 0.5)
        if (t.readyAt < now) t.readyAt = now + pause
        t.aimX = z.x - t.x
        t.aimY = z.y - t.y
        t.shots++
        when (t.kind) {
            SiegeTower.MG -> {
                listener?.onShot(t, z, false, effect(z, t.kind) < b.weakBelow)
                if (p.burn > 0) ignite(z, p.burn, n.burnSec)
                hurt(z, p.damage, t.kind)
            }
            SiegeTower.SNIPER -> {
                val scope = b.finds.getValue(SiegeFind.SCOPE)
                val strong = has(SiegeFind.SCOPE) > 0 && t.shots % scope.second.toInt() == 0
                listener?.onShot(t, z, strong, effect(z, t.kind) < b.weakBelow)
                if (has(SiegeFind.THROUGH) > 0) {
                    val through = b.finds.getValue(SiegeFind.THROUGH)
                    zombies.filter { it !== z && it.alive }.map { (sq(it.x - z.x) + sq(it.y - z.y)) to it }.filter { it.first < sq(through.second) }
                        .sortedWith(compareBy({ it.first }, { it.second.id })).take(2).forEach { hurt(it.second, p.damage * through.value, t.kind) }
                }
                hurt(z, p.damage * (if (strong) scope.value else 1.0), t.kind)
            }
            SiegeTower.MORTAR, SiegeTower.ROCKET -> {
                val ahead = t.kind == SiegeTower.ROCKET || has(SiegeFind.LEAD) > 0
                val lead = if (ahead) n.flight * z.speed * (if (z.slowUntil > now && b.zombies.getValue(z.kind).slowable) 1 - z.slow else 1.0) else 0.0
                val spot = Zombie(0, z.kind, null, z.wave, z.lane, 1.0, 0.0, z.sideX, z.sideY, z.way + lead).also { place(it) }
                shells = shells + Shell(now, now + (n.flight * TICKS).roundToInt(), t.x.toDouble(), t.y.toDouble(), spot.x, spot.y, p.splash, p.damage, t.kind)
            }
            SiegeTower.TESLA -> {
                val hit = mutableListOf(z)
                while (hit.size < p.chain) {
                    val from = hit.last()
                    var best: Zombie? = null
                    var closest = sq(n.jump)
                    for (o in zombies) {
                        if (o.alive.not() || o in hit) continue
                        val d = sq(o.x - from.x) + sq(o.y - from.y)
                        if (d < closest) {
                            closest = d
                            best = o
                        }
                    }
                    hit += best ?: break
                }
                listener?.onDischarge(t, hit)
                var part = 1.0
                hit.forEach {
                    hurt(it, p.damage * part, t.kind)
                    part = part * n.falloff
                }
            }
            SiegeTower.WIRE, SiegeTower.FLAME, SiegeTower.RADIO -> Unit
        }
    }

    private fun hold(t: Tower, now: Int) {
        for (z in zombies) {
            if (z.alive.not() || SiegeTile(z.x.roundToInt(), z.y.roundToInt()) !in t.power.wire) continue
            if (z.slowUntil <= now || t.power.slow > z.slow) z.slow = t.power.slow
            z.slowUntil = now + EFFECT_TICKS + 2
            hurt(z, t.power.dps * EFFECT_TICKS * STEP, t.kind)
        }
    }

    private fun burn(t: Tower, n: TowerBalance) {
        val z = target(t)
        if (z == null) {
            t.shots = 0
            return
        }
        // Counts up while it burns, so that the screen knows it is on.
        t.shots++
        val ax = z.x - t.x
        val ay = z.y - t.y
        val length = sqrt(sq(ax) + sq(ay))
        val cx = ax / length
        val cy = ay / length
        t.aimX = ax
        t.aimY = ay
        for (o in zombies) {
            if (o.alive.not()) continue
            val dx = o.x - t.x
            val dy = o.y - t.y
            val d = sq(dx) + sq(dy)
            if (d > sq(t.power.range) || dx * cx + dy * cy < n.cone * sqrt(d)) continue
            hurt(o, t.power.dps * EFFECT_TICKS * STEP, t.kind)
            ignite(o, t.power.burn, n.burnSec)
        }
    }

    /** After everything that changes a tower, a find or the fog. */
    private fun refresh() {
        towers = plots.mapNotNull { it.tower }
        star = towers.filter { it.kind != SiegeTower.RADIO && it.kind != SiegeTower.WIRE }.maxWithOrNull(compareBy<Tower> { it.level }.thenBy { it.paid }.thenByDescending { it.plot })
        towers.forEach { it.power = power(it) }
    }

    /** Bonuses of the same kind are added, like in the main game. */
    private fun power(t: Tower): TowerPower {
        val n = b.towers.getValue(t.kind)
        val farther = b.rangeStep * (t.level / b.rangeEvery)
        var damage = 1 + sum(SiegeFind.AMMO) + sum(SiegeFind.RISK)
        var rate = 1 + sum(SiegeFind.DRILL)
        val range = 1 + sum(SiegeFind.GLASS) + farther
        if (has(SiegeFind.FEW) > 0) damage += b.finds.getValue(SiegeFind.FEW).value * plots.count { it.tower == null }
        if (has(SiegeFind.MIX) > 0) damage += sum(SiegeFind.MIX) * plots.mapNotNull { it.tower?.kind }.distinct().size
        if (has(SiegeFind.SERIAL) > 0) damage += sum(SiegeFind.SERIAL) * (plots.count { it.tower?.kind == t.kind } - 1)
        if (has(SiegeFind.LAST) > 0 && sq((t.x - map.gateX).toDouble()) + sq(t.y - (FIELD_H - 0.5)) <= sq(b.finds.getValue(SiegeFind.LAST).second)) damage += sum(SiegeFind.LAST)
        if (has(SiegeFind.STAR) > 0 && t === star) damage += sum(SiegeFind.STAR)
        for (o in plots.mapNotNull { it.tower }) {
            if (o.kind != SiegeTower.RADIO || o === t) continue
            val reach = b.towers.getValue(SiegeTower.RADIO).range * (1 + b.rangeStep * (o.level / b.rangeEvery)) + sum(SiegeFind.ANTENNA)
            if (sq((o.x - t.x).toDouble()) + sq((o.y - t.y).toDouble()) <= sq(reach)) { if (n.dps > 0) damage += boost(o.level) else rate += boost(o.level) }
        }
        if (t.kind == SiegeTower.MG && has(SiegeFind.HEAVY) > 0) rate -= b.finds.getValue(SiegeFind.HEAVY).value
        if (t.kind == SiegeTower.MORTAR && has(SiegeFind.BORE) > 0) rate -= b.finds.getValue(SiegeFind.BORE).second
        val sight = if (fog) b.waves.specials.getValue(SiegeSpecial.FOG).sight else 1.0
        val hit = n.damage * t.level * damage
        val every = if (n.damage > 0) n.every / rate else 0.0
        val dps = if (n.dps > 0) n.dps * t.level * damage else if (n.damage > 0) hit / every else 0.0
        val wire = t.kind == SiegeTower.WIRE
        val reach = when (t.kind) {
            SiegeTower.WIRE -> n.range * (1 + b.finds.getValue(SiegeFind.COILS).second * has(SiegeFind.COILS) + farther)
            SiegeTower.RADIO -> n.range * (1 + farther) + sum(SiegeFind.ANTENNA)
            else -> n.range * range * sight
        }
        return TowerPower(
            range = reach,
            minRange = n.minRange,
            damage = hit,
            every = every,
            dps = if (wire) dps * (1 + sum(SiegeFind.BARBS)) else dps,
            splash = n.splash * (if (t.kind == SiegeTower.MORTAR && has(SiegeFind.BORE) > 0) b.finds.getValue(SiegeFind.BORE).value else 1.0) *
                (if (t.kind == SiegeTower.ROCKET && has(SiegeFind.CLUSTER) > 0) b.finds.getValue(SiegeFind.CLUSTER).value else 1.0),
            burn = if (t.kind == SiegeTower.FLAME) n.burn * t.level * damage else if (t.kind == SiegeTower.MG && has(SiegeFind.BURN_MG) > 0) dps * sum(SiegeFind.BURN_MG) else 0.0,
            slow = if (wire) min(n.slowMax, n.slow + n.slowPerLevel * (t.level - 1) + sum(SiegeFind.COILS)) else 0.0,
            boost = if (t.kind == SiegeTower.RADIO) boost(t.level) else 0.0,
            chain = if (t.kind == SiegeTower.TESLA) n.chain + sum(SiegeFind.OVERLOAD).toInt() else 0,
            wire = if (wire) map.tiles.filter { sq((it.x - t.x).toDouble()) + sq((it.y - t.y).toDouble()) <= sq(reach) }.toSet() else emptySet(),
        )
    }

    private fun boost(level: Int): Double = b.towers.getValue(SiegeTower.RADIO).let { it.boost + it.boostPerLevel * (level - 1) }

    // ---------------------------------------------------------------- Finds

    private fun has(f: SiegeFind): Int = finds.count { it == f }
    private fun sum(f: SiegeFind): Double = b.finds.getValue(f).value * has(f)

    private fun makeOffer() {
        val choice = pool.filter { has(it) < b.finds.getValue(it).max && (it != SiegeFind.PLOTS || spare.isNotEmpty()) }.toMutableList()
        val out = mutableListOf<SiegeFind>()
        while (out.size < b.findChoices && choice.isNotEmpty()) {
            val weights = choice.map { f -> b.finds.getValue(f).tower?.let { t -> if (towers.any { it.kind == t }) b.ownTowerWeight else b.otherTowerWeight } ?: 1.0 }
            var x = r.next() * weights.sum()
            var i = 0
            while (i < choice.size - 1) {
                x -= weights[i]
                if (x <= 0) break
                i++
            }
            out += choice.removeAt(i)
        }
        offer = out
    }

    /** Finds with a task that this run has earned. [kills] = beaten zombies of all runs together. */
    fun discovered(kills: Long): Set<SiegeFind> = SiegeFind.entries.filterTo(mutableSetOf()) { f ->
        val n = b.finds.getValue(f)
        val own = held - shownSkip
        val endless = config.mode == SiegeMode.ENDLESS
        when (n.task) {
            null -> false
            SiegeTask.WAVES -> endless && own >= n.target
            SiegeTask.CLEAN_BOSS -> stats.cleanBoss
            SiegeTask.FEW_TOWERS -> endless && own >= b.finds.getValue(SiegeFind.CHAIN).target && stats.mostTowers <= n.target
            SiegeTask.KINDS -> stats.built.size >= n.target
            SiegeTask.WITHOUT_MG -> endless && own >= n.target && SiegeTower.MG !in stats.built
            SiegeTask.SCRAP -> stats.mostScrap - (if (skip > 0) skippedScrap(skip) else 0) >= n.target
            SiegeTask.KILLS -> kills >= n.target
            SiegeTask.ALARM -> config.mode == SiegeMode.ALARM && end == SiegeEnd.WON
        }
    }

    // ---------------------------------------------------------------- Helpers

    private fun randomOf(seed: Int) = SiegeRandom(seed xor 0x1234567)

    /** 0 = the first one. Skipped waves belong to it as well. */
    private fun sectionOf(wave: Int): Int = max(0, wave - 1 - config.start) / b.findEvery

    private fun seedOf(wave: Int): Int = config.seeds?.let { s -> sectionOf(wave).let { if (it == 0) config.seed else s[it - 1] } } ?: config.seed

    private fun strengthOf(wave: Int): Int = if (config.mode == SiegeMode.ALARM) skip + wave else wave
    private fun steps(sec: Double): Int = (sec * TICKS).roundToInt()

    /** Roughly what the skipped waves would have brought. */
    private fun skippedScrap(n: Int): Int {
        var sum = 0.0
        for (w in 1..n) sum += waves.wave(config.seed, w, (w - 1) % 10 + 1, null).units.sumOf { it.count * b.zombies.getValue(it.zombie).scrap } + b.scrapPerWave + b.scrapPerWaveGrowth * w
        return (sum * b.skipShare).roundToInt()
    }

    private fun alarmStart(hq: Int): Int = max(0, (typicalWave(b, hq) * (b.alarm.level + b.alarm.levelGrowth * min(1.0, sqrt(hq / b.alarm.levelFullHq)))).roundToInt() - b.alarm.levelMinus)

    /** Changes with everything that belongs to the run. Two devices with the same number have played the same up to here. */
    fun digest(): Int {
        var h = -2128831035 // FNV-1a
        fun mix(v: Double) {
            val bits = v.toRawBits()
            h = (h xor bits.toInt()) * 16777619
            h = (h xor (bits ushr 32).toInt()) * 16777619
        }
        listOf(step, wave, held, lives, grenades, stats.kills, zombies.size, towers.size).forEach { mix(it.toDouble()) }
        mix(scrap)
        zombies.forEach { z ->
            mix(z.id.toDouble()); mix(z.hp); mix(z.way); mix(z.slow); mix(z.burn)
        }
        towers.forEach { t ->
            mix(t.plot.toDouble()); mix(t.level.toDouble()); mix(t.readyAt)
        }
        return h
    }

    private companion object {
        const val STEP = 1.0 / TICKS

        /** A tower starts working after so many steps. */
        const val BUILD_STEPS = 8

        /** Zombies walk up to half of this beside the middle of the road. */
        const val SIDE = 0.44

        /** Whoever has less way left is through the gate. */
        const val AT_THE_GATE = 0.55
        const val GATE_Y = 12.6

        /** Nobody shoots at zombies above the field, the player cannot see them. */
        const val FIRST_ROW = -0.4

        /** Biters a boss calls appear in a row behind it. */
        const val CALL_GAP = 0.3

        fun sq(v: Double): Double = v * v
    }
}

/** Life points at the own gate: all of them if the wall is as high as the HQ. */
fun alarmLives(b: SiegeBalance, hq: Int, wall: Int): Int = max(b.alarm.minLives, b.lives - b.alarm.livesPerWallLevel * max(0, hq - wall))

/** Wave a decent player reaches at this HQ level, in between the levels of the balance on a straight line. */
fun typicalWave(b: SiegeBalance, hq: Int): Double {
    val points = b.alarm.typicalWave.entries.sortedBy { it.key }
    for (i in 1 until points.size) {
        val (a, x) = points[i - 1]
        val (c, y) = points[i]
        if (hq <= c) return x + (y - x) * (hq - a) / (c - a)
    }
    return points.last().value
}

/** First wave of a later start, for a player with this record. */
fun laterStart(b: SiegeBalance, best: Int): Int = (best * b.startShare / b.findEvery).toInt() * b.findEvery
