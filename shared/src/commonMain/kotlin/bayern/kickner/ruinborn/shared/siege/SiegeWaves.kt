package bayern.kickner.ruinborn.shared.siege

import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What kind of wave it is, for its name. */
enum class WaveKind { VANGUARD, MIXED, MASS, SPECIAL, BOSS }

/** [hp] = factor on the life of these zombies. */
data class WaveUnit(val zombie: SiegeZombie, val count: Int, val hp: Double)

class SiegeWave(
    val kind: WaveKind,
    val special: SiegeSpecial?,
    val boss: SiegeBoss?,
    val units: List<WaveUnit>,
    val fog: Boolean,
    val speed: Double,
    val spawnSec: Double,
)

/** Puts the waves together. A wave is known beforehand, so that it can be announced. */
class SiegeWaves(private val b: SiegeBalance) {
    private val w = b.waves

    /** Growth of the life up to each wave, multiplied step by step: `exp` and `pow` are not the same everywhere down to the last digit. */
    private val growth = mutableListOf(1.0, 1.0)
    private var early = w.hpEarly

    fun life(wave: Int): Double {
        while (growth.size <= wave) {
            growth += growth.last() * (1 + w.hpGrowth + early)
            early = early * w.hpEarlyFade
        }
        return w.hp * min(1.0, w.softFrom + w.softPerWave * wave) * growth[wave]
    }

    /**
     * [wave] = strength, [place] = 1 to 10 within its block of ten. [block] = seed that decides which special waves the block has: its waves may
     * belong to two sections, and no special wave comes twice.
     */
    fun wave(seed: Int, wave: Int, place: Int, theme: SiegeTheme?, block: Int = seed): SiegeWave {
        val r = SiegeRandom(seed xor wave * WAVE_SALT)
        val n = min(w.countMax, w.count + w.countPerWave * wave)
        val open = SiegeZombie.entries.filter { it != SiegeZombie.BOSS && it != SiegeZombie.WALKER && b.zombies.getValue(it).fromWave <= wave }
        val other = if (open.isEmpty()) SiegeZombie.WALKER else open[r.below(open.size)]
        val units = mutableListOf<WaveUnit>()
        var kind = WaveKind.SPECIAL
        var special: SiegeSpecial? = null
        var boss: SiegeBoss? = null
        var fog = theme == SiegeTheme.FOG
        var speed = 1.0
        var spawnSec = w.spawnSec

        fun add(z: SiegeZombie, count: Double, hp: Double = 1.0) {
            units += WaveUnit(z, max(1, count.roundToInt()), hp)
        }

        fun mix(share: Double, hp: Double = 1.0) {
            add(SiegeZombie.WALKER, n * (1 - share), hp)
            val walker = b.zombies.getValue(SiegeZombie.WALKER).hp
            if (other != SiegeZombie.WALKER) add(other, n * share * walker / max(walker, b.zombies.getValue(other).hp) * w.mixedCount, hp)
        }
        when (place) {
            10 -> {
                kind = WaveKind.BOSS
                boss = SiegeBoss.entries[r.below(SiegeBoss.entries.size)]
                add(SiegeZombie.WALKER, n * w.bossEscort)
                if (theme == SiegeTheme.TWINS) add(SiegeZombie.BOSS, 2.0, w.twinHp) else add(SiegeZombie.BOSS, 1.0)
                if (other != SiegeZombie.WALKER) add(other, n * w.bossGuests)
            }
            3, 5, 7 -> {
                val bag = SiegeRandom(block xor ((wave - 1) / 10 + 1) * BAG_SALT).shuffled(w.specials.filterValues { it.fromWave <= wave }.keys.toList())
                val forced = theme?.special?.takeIf { place == 5 && w.specials.getValue(it).fromWave <= wave }
                val chosen = forced ?: if (bag.isEmpty()) SiegeSpecial.PACK else bag[(place - 3) / 2 % bag.size]
                special = chosen
                val s = w.specials.getValue(chosen)
                if (s.mixed > 0) mix(s.mixed, s.hp)
                else s.units.entries.forEachIndexed { i, (z, share) -> add(z, if (i == 0) max(s.atLeast, n * share) else n * share) }
                s.spawnSec?.let { spawnSec = it }
                if (s.sight < 1) fog = true
                speed = s.speed
            }
            8 -> {
                kind = WaveKind.MASS
                add(SiegeZombie.WALKER, n * w.mass, w.massHp)
                spawnSec = w.massSec
            }
            1, 6 -> {
                kind = WaveKind.VANGUARD
                add(SiegeZombie.WALKER, n * w.vanguard, w.vanguardHp)
            }
            else -> {
                kind = WaveKind.MIXED
                mix(if (place == 9) w.mixedLate else w.mixed)
            }
        }
        return SiegeWave(kind, special, boss, units, fog, speed, spawnSec)
    }

    /** An alarm called after a special wave has it for sure. */
    private val SiegeTheme.special: SiegeSpecial?
        get() = when (this) {
            SiegeTheme.PACK -> SiegeSpecial.PACK
            SiegeTheme.TANK -> SiegeSpecial.TANK
            SiegeTheme.FOG, SiegeTheme.TWINS -> null
        }

    private companion object {
        const val WAVE_SALT = -0x61c8864f // 0x9E3779B1
        const val BAG_SALT = -0x7a143595 // 0x85EBCA6B
    }
}
