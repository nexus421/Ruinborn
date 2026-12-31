package bayern.kickner.ruinborn.shared.siege

import kotlinx.serialization.Serializable

/**
 * Number of these rules. It rises with every change in this package that lets a run come out differently, and `MIN_CLIENT_VERSION` with it:
 * app and server must always play by the same ones. Changed numbers in the balance do not need a new one.
 */
const val SIEGE_RULES = 4

/** Steps per second. Every time in the balance is in seconds, so this is no number of the game. */
const val TICKS = 30

/** The longest run: three hours without pauses. It ends there with the waves that were held. */
const val MAX_STEPS = 3 * 60 * 60 * TICKS

/** Fire, wire and healing work every so many steps. */
const val EFFECT_TICKS = 5

/** Tiles of the field. The gate is in the row below. */
const val FIELD_W = 9
const val FIELD_H = 13

@Serializable
enum class SiegeMode { ENDLESS, ALARM }

/** Order of unlocking, the ladder of the HQ depends on it. */
@Serializable
enum class SiegeTower { MG, WIRE, SNIPER, MORTAR, FLAME, RADIO, TESLA, ROCKET }

@Serializable
enum class SiegeZombie { WALKER, BITER, ARMORED, BASHER, MUTANT, NIGHTMARE, BOSS }

@Serializable
enum class SiegeBoss { CALLER, PLATED, HEALER }

@Serializable
enum class SiegeSpecial { PACK, TANK, GIANTS, FOG, RUSH, SPAWN, TERROR }

@Serializable
enum class SiegeTheme { FOG, PACK, TANK, TWINS }

/** What has to happen before a find turns up. */
@Serializable
enum class SiegeTask { WAVES, CLEAN_BOSS, FEW_TOWERS, KINDS, WITHOUT_MG, SCRAP, KILLS, ALARM }

/** After every fifth wave the player picks one of three. The comments say what `value` and `second` of the balance are. */
@Serializable
enum class SiegeFind {
    /** Hits of machine guns burn with this share of their damage per second. */
    BURN_MG,
    /** Machine guns do at least full damage to everybody, but fire so much slower. */
    HEAVY,
    /** Wire does so many times more damage. */
    BARBS,
    /** Wire slows more, and reaches farther. */
    COILS,
    /** Every [second] shot of a sniper hits [value] times as hard. */
    SCOPE,
    /** A sniper also hits two more within [second] tiles, with [value] of the damage. */
    THROUGH,
    /** Radius of mortars, and how much slower they fire. */
    BORE,
    /** Mortars aim where the zombie is going to be. */
    LEAD,
    /** Fire is stronger, and burns longer. */
    NAPALM,
    /** Radio masts reach so many tiles farther. */
    ANTENNA,
    /** A discharge jumps to so many more. */
    OVERLOAD,
    /** Radius of rockets. */
    CLUSTER,
    AMMO, DRILL, GLASS, SCRAP,
    /** New towers begin so many levels higher. */
    PARTS,
    /** So many more grenades fit into the belt, and so many more per wave. */
    BELT,
    PLOTS, GATE,
    /** The highest tower does more damage. */
    STAR,
    /** Whoever burns explodes with this share of his life, within [second] tiles. */
    CHAIN,
    /** Towers within [second] tiles of the gate do more damage. */
    LAST,
    /** More damage for every free plot. */
    FEW,
    /** More damage for every kind of tower. */
    MIX,
    /** More damage for every further tower of the same kind. */
    SERIAL,
    INTEREST,
    /** Bashers, nightmares and bosses bring so many times the scrap. */
    BOUNTY,
    /** More damage, but whoever gets through costs [second] times as much. */
    RISK,
}

/** Everything that decides how a run goes. Together with the moves of the player it is the whole run. */
@Serializable
data class SiegeConfig(
    val seed: Int,
    val hq: Int,
    val mode: SiegeMode = SiegeMode.ENDLESS,
    /** So many waves count as skipped. */
    val start: Int = 0,
    val theme: SiegeTheme? = null,
    /** Finds with a task the player has discovered. */
    val found: Set<SiegeFind> = emptySet(),
    /** Life of the zombies in percent, for alarms. */
    val strength: Int = 100,
    /** Level of the wall, for alarms. */
    val wall: Int = hq,
    /**
     * Seeds of the sections after the first one, as far as the server has handed them out. A section goes from one find to the next, so nobody can
     * compute a whole run beforehand. `null` = [seed] is enough for everything, like in an alarm: its horde is the same every time.
     */
    val seeds: List<Int>? = null,
)

/** Something the player did. */
sealed interface SiegeMove {
    data class Build(val plot: Int, val tower: SiegeTower) : SiegeMove

    /** Up to [levels] at once, as many as the scrap is enough for. */
    data class Upgrade(val plot: Int, val levels: Int = 1) : SiegeMove
    data class Sell(val plot: Int) : SiegeMove

    /** Calls the next wave right away. */
    data object Call : SiegeMove

    /** At a place in hundredths of a tile, so that it can be written down exactly. */
    data class Grenade(val x: Int, val y: Int) : SiegeMove

    /** One life point for the gate. */
    data object Repair : SiegeMove

    /** Takes one of the finds on offer. */
    data class Pick(val index: Int) : SiegeMove
}

/** [move] was made after step [at]. */
data class TimedMove(val at: Int, val move: SiegeMove)
