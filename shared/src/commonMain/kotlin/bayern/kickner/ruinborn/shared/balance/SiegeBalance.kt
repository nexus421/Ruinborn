package bayern.kickner.ruinborn.shared.balance

import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeSpecial
import bayern.kickner.ruinborn.shared.siege.SiegeTask
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import kotlinx.serialization.Serializable

/**
 * All numbers of the minigame "Zombie-Säuberung" and of the weekly alarm. Times are in seconds, distances in tiles, amounts of money in scrap.
 *
 * App and server play the same run and must come to the same result. Whatever changes here ends every run that has been started before.
 */
@Serializable
data class SiegeBalance(
    /** Highest level of the first towers at HQ 1. Every HQ level adds one thing, see `SiegeLadder`. */
    val startMaxLevel: Int,
    /** A new tower starts at a share of its highest level: 3 means a third. */
    val newTowerShare: Int,
    /** Every so many levels a tower sees farther, by [rangeStep] of its first range. */
    val rangeEvery: Int,
    val rangeStep: Double,
    val sellShare: Double,
    /** Building plots at HQ 1, one more at each of [extraPlotHq]. */
    val plots: Int,
    val extraPlotHq: List<Int>,
    val towers: Map<SiegeTower, TowerBalance>,
    /** From this factor on a tower counts as strong against a zombie, below [weakBelow] as weak. Only for texts and sparks. */
    val strongFrom: Double,
    val weakBelow: Double,
    /** Full damage up to this share of the area of an explosion, [splashEdge] of it outside. */
    val splashCore: Double,
    val splashEdge: Double,
    val zombies: Map<SiegeZombie, SiegeZombieBalance>,
    /** Life and speed of a zombie differ by at most half of this up or down. */
    val spread: Double,
    /** Share of a slowdown that works on a boss. */
    val bossSlow: Double,
    /** Seconds until a boss uses its skill for the first time. */
    val bossFirstSec: Double,
    val bosses: Map<SiegeBoss, SiegeBossBalance>,
    val waves: SiegeWaveBalance,
    val grenade: GrenadeBalance,
    /** One life point costs so much scrap. */
    val repairCost: Int,
    val lives: Int,
    val scrap: Int,
    /** For wave w: scrapPerWave + scrapPerWaveGrowth · w. */
    val scrapPerWave: Double,
    val scrapPerWaveGrowth: Double,
    /** For every second the player calls the next wave early. */
    val callPerSec: Double,
    /** Share of the scrap of skipped waves that a later start brings. */
    val skipShare: Double,
    /** The next wave comes so long after the last zombie of the previous one, after the field is empty, or after a find. */
    val waveGapSec: Double,
    val clearGapSec: Double,
    val findGapSec: Double,
    val findEvery: Int,
    val findChoices: Int,
    /** How often a find for a tower comes that stands already, or that does not. */
    val ownTowerWeight: Double,
    val otherTowerWeight: Double,
    val finds: Map<SiegeFind, FindBalance>,
    /** Later start: this share of the own record, rounded down to a multiple of [findEvery]. */
    val startShare: Double,
    /** The app plays at most so many times as fast, and the server believes nobody who was faster. */
    val maxSpeed: Int,
    val maps: List<SiegeMapBalance>,
    val alarm: AlarmBalance,
)

/** A tower. Every level adds [damage] or [dps] once more. What a tower does not have is missing. */
@Serializable
data class TowerBalance(
    val unlockHq: Int,
    val cost: Int,
    val upgrade: Int,
    val range: Double,
    val minRange: Double = 0.0,
    val damage: Double = 0.0,
    val every: Double = 0.0,
    val splash: Double = 0.0,
    val flight: Double = 0.0,
    /** Damage per second for towers that work all the time. */
    val dps: Double = 0.0,
    /** Damage per second of what burns, and how long. */
    val burn: Double = 0.0,
    val burnSec: Double = 0.0,
    /** Half opening of the flame as a cosine. */
    val cone: Double = 0.0,
    val slow: Double = 0.0,
    val slowPerLevel: Double = 0.0,
    val slowMax: Double = 0.0,
    val boost: Double = 0.0,
    val boostPerLevel: Double = 0.0,
    /** Number of zombies a discharge hits, how far it jumps and what is left of it each time. */
    val chain: Int = 0,
    val jump: Double = 0.0,
    val falloff: Double = 0.0,
    /** Factor on the damage, 1 for everybody not named. */
    val against: Map<SiegeZombie, Double>,
)

@Serializable
data class SiegeZombieBalance(
    val hp: Double,
    val speed: Double,
    /** Life points it costs to let one through. */
    val leak: Int,
    val scrap: Int,
    val fromWave: Int,
    /** Share of its life per second while it does not burn. */
    val regen: Double = 0.0,
    val slowable: Boolean = true,
)

@Serializable
data class SiegeBossBalance(
    val everySec: Double = 0.0,
    val calls: Int = 0,
    val callHp: Double = 0.0,
    /** Factor for towers that are weak against armored zombies. */
    val weakFactor: Double = 1.0,
    val heal: Double = 0.0,
    val reach: Double = 0.0,
    val fireFactor: Double = 1.0,
)

/** What a wave consists of. Shares are shares of the usual number of zombies of that wave. */
@Serializable
data class SiegeWaveBalance(
    /** Life in wave w: hp · min(1, softFrom + softPerWave · w) · growth, and the growth multiplies by 1 + hpGrowth + hpEarly · hpEarlyFade^(w−1). */
    val hp: Double,
    val hpGrowth: Double,
    val hpEarly: Double,
    val hpEarlyFade: Double,
    val softFrom: Double,
    val softPerWave: Double,
    val count: Double,
    val countPerWave: Double,
    val countMax: Double,
    /** All zombies of a wave appear within this time. */
    val spawnSec: Double,
    val vanguard: Double,
    val vanguardHp: Double,
    val mixed: Double,
    val mixedLate: Double,
    val mixedCount: Double,
    val mass: Double,
    val massHp: Double,
    val massSec: Double,
    val bossEscort: Double,
    val bossGuests: Double,
    val twinHp: Double,
    val specials: Map<SiegeSpecial, SpecialWaveBalance>,
)

/** Either fixed [units] or walkers with a [mixed] share of another kind. */
@Serializable
data class SpecialWaveBalance(
    val fromWave: Int,
    val units: Map<SiegeZombie, Double> = emptyMap(),
    /** At least so many of the first kind. */
    val atLeast: Double = 0.0,
    val mixed: Double = 0.0,
    val hp: Double = 1.0,
    val spawnSec: Double? = null,
    /** Factor on the range of all towers but the wire. */
    val sight: Double = 1.0,
    val speed: Double = 1.0,
)

@Serializable
data class GrenadeBalance(
    val start: Int,
    val perWave: Int,
    val max: Int,
    val damage: Double,
    val radius: Double,
    val flightSec: Double,
    val pauseSec: Double,
)

/** A find. What [value] and [second] mean is up to the find, see `SiegeFind`. With a [task] it has to be discovered first. */
@Serializable
data class FindBalance(
    val tower: SiegeTower? = null,
    val max: Int,
    val value: Double,
    val second: Double = 0.0,
    val task: SiegeTask? = null,
    val target: Int = 0,
)

/** A map: every lane is a list of corners `x,y x,y`, from above the field through the gate. [ease] divides the life of all zombies. */
@Serializable
data class SiegeMapBalance(val name: String, val ease: Double, val lanes: List<String>) {
    /** The corners of each lane as numbers. */
    fun corners(): List<List<Pair<Int, Int>>> = lanes.map { lane -> lane.split(' ').map { p -> p.split(',').let { it[0].toInt() to it[1].toInt() } } }
}

@Serializable
data class AlarmBalance(
    val fromHq: Int,
    val waves: Int,
    val hours: Double,
    /** An attempt that began in time may still be won so long after the end. */
    val graceMin: Double,
    /** Share of all units that is wounded if the alarm is lost. */
    val loss: Double,
    /** Life points that are missing for every level the wall is behind the HQ. */
    val livesPerWallLevel: Int,
    val minLives: Int,
    val map: SiegeMapBalance,
    /** Wave a decent player reaches at an HQ level. The alarm begins a bit below that: typicalWave · (level + levelGrowth · √(hq / levelFullHq)) − levelMinus. */
    val typicalWave: Map<Int, Double>,
    val level: Double,
    val levelGrowth: Double,
    val levelFullHq: Double,
    val levelMinus: Int,
    /** Alarms that were played through beforehand. The server takes them in random order. */
    val list: List<AlarmPlan>,
)

/**
 * [strength] = life of the zombies in percent for HQ [AlarmBalance.fromHq], the next one and so on, separated by spaces: a line per alarm is easier to read
 * than a hundred numbers. Written by `rehearseAlarms`, never by hand.
 */
@Serializable
data class AlarmPlan(val seed: Int, val theme: SiegeTheme, val strength: String) {
    fun strengths(): List<Int> = strength.split(' ').map { it.toInt() }
}
