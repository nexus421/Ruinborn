package bayern.kickner.ruinborn.shared.dto

import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import kotlinx.serialization.Serializable

// The minigame "Zombie-Säuberung". The phone plays, the server hands out how a run begins and plays the moves again to know what it is worth.

/** What a player has reached in the minigame. [recordHq] is the HQ the record was reached with, [kills] are the beaten zombies of all runs. */
@Serializable
data class SiegeDto(
    val record: Int = 0,
    val recordHq: Int = 0,
    val kills: Long = 0,
    /** Finds with a task the player has discovered. */
    val found: Set<SiegeFind> = emptySet(),
    /** Runs that were begun with other rules are over. */
    val rules: String = "",
    /** The weekly alarm, `null` = nothing right now. */
    val alarm: AlarmDto? = null,
)

/**
 * The horde before the gate (concept section 8). [waiting] = it begins with the first tap of the player (`POST /api/siege/alarm`), everything else is
 * unknown until then. [lives] = life points of the gate with the HQ and the wall of now.
 */
@Serializable
data class AlarmDto(
    val waiting: Boolean = false,
    val theme: SiegeTheme? = null,
    /** The horde always looks and plays the same. */
    val seed: Int = 0,
    val endsAt: Long = 0,
    val lives: Int = 0,
    val attempts: Int = 0,
    val outcome: SiegeEnd? = null,
    val wounded: Long = 0,
)

/** [later] = begin at half of the own record. */
@Serializable
data class SiegeStartRequest(val mode: SiegeMode = SiegeMode.ENDLESS, val later: Boolean = false)

@Serializable
data class SiegeRunDto(val id: Long, val rules: String, val config: SiegeConfig)

/**
 * All [moves] of a run (see `SiegeMoves`) up to step [until]. [held] is what the app has counted, the server only compares it. [over] = the
 * player will not go on.
 */
@Serializable
data class SiegeReportRequest(val moves: String = "", val until: Int = 0, val held: Int = 0, val over: Boolean = false)

/**
 * What the server found out. [discovered] only has the finds that are new with this report, [seeds] all seeds after the first one that the player
 * may know by now (see `SiegeConfig.seeds`).
 */
@Serializable
data class SiegeResultDto(
    val held: Int,
    val over: Boolean,
    val record: Int,
    val newRecord: Boolean,
    val discovered: Set<SiegeFind> = emptySet(),
    val seeds: List<Int> = emptyList(),
    /** How the alarm has ended with this report, `null` = it goes on, or the run was none. */
    val alarm: SiegeEnd? = null,
)
