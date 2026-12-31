package bayern.kickner.ruinborn.shared.dto

import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.model.Stat
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

// All DTOs: new fields always get a default value (concept section 15, versioning).

@Serializable
data class ErrorDto(val code: ErrorCode, val message: String = "")

@Serializable
data class VersionInfo(val minClientVersion: Int, val latestClientVersion: Int, val apkUrl: String)

@Serializable
data class Pos(val x: Int, val y: Int)

@Serializable
data class ItemCount(val item: ItemId, val count: Int)

// ---------------------------------------------------------------- Login

@Serializable
data class RegisterRequest(
    val username: String,
    val password: String,
    val inviteCode: String,
    /** The player accepted the server rules (E-43). Registration fails without it. */
    val rulesAccepted: Boolean = false,
)

/** Server rules as plain text (E-43). */
@Serializable
data class RulesDto(val text: String)

@Serializable
data class LoginRequest(val username: String, val password: String)

@Serializable
data class TokenResponse(val token: String)

@Serializable
data class PasswordChangeRequest(val oldPassword: String, val newPassword: String)

/** Deletes the own account for good: password and the typed player name (E-70). */
@Serializable
data class DeleteAccountRequest(val password: String, val name: String)

@Serializable
data class OkResponse(val ok: Boolean = true)

// ---------------------------------------------------------------- Game state

@Serializable
data class ResourceDto(
    val resource: Resource,
    val amount: Long,
    val capacity: Long,
    val protectedAmount: Long,
    val perHour: Long,
)

@Serializable
data class BuildingDto(val plot: Plot, val type: BuildingType, val level: Int)

@Serializable
data class TimerDto(
    val id: Long,
    val kind: TimerKind,
    /** BUILD: slot, RESEARCH: technology, TRAIN: training building, HEAL: "HOSPITAL". */
    val target: String,
    val startedAt: Long,
    val endsAt: Long,
    val totalMs: Long,
    val helpRequested: Boolean = false,
    val helpCount: Int = 0,
    val helpMax: Int = 0,
    val plot: Plot? = null,
    val buildingType: BuildingType? = null,
    val level: Int? = null,
    val tech: Tech? = null,
    val unitType: UnitType? = null,
    val tier: Int? = null,
    val count: Int? = null,
    val units: List<TroopCount> = emptyList(),
    val cost: Cost = Cost.ZERO,
    /** Set for an upgrade: the tier the units had before (E-129). */
    val fromTier: Int? = null,
)

@Serializable
data class ResearchDto(val tech: Tech, val level: Int)

@Serializable
data class TroopDto(val type: UnitType, val tier: Int, val home: Int, val wounded: Int)

@Serializable
data class HeroDto(
    val hero: HeroId,
    val level: Int,
    val xp: Long,
    val xpNext: Long,
    val marchId: Long? = null,
    val unlocked: Boolean = true,
    val unlockHq: Int = 1,
)

@Serializable
data class AllianceRef(val id: Long, val name: String, val tag: String, val rank: AllianceRank)

@Serializable
data class DailyDto(val task: DailyTask, val progress: Long, val target: Long, val claimed: Boolean)

@Serializable
data class AchievementDto(
    val id: AchievementId,
    val progress: Long,
    val target: Long,
    val completed: Boolean,
    val claimed: Boolean,
)

@Serializable
data class CosmeticsDto(val unlocked: List<Cosmetic>, val skin: Cosmetic, val frame: Cosmetic)

/** Incoming hostile march (for the red banner, also after a reconnect). */
@Serializable
data class IncomingDto(
    val marchId: Long,
    val attacker: String,
    val kind: MarchKind,
    val arriveAt: Long,
    /** For rallies: departure time while they are still waiting. */
    val launchAt: Long? = null,
    val rallyId: Long? = null,
    /** Name of the outpost under attack, `null` for the own base or a gathering march (E-55). */
    val target: String? = null,
    /** Where the own gathering march under attack stands, `null` for the base or an outpost (E-112). */
    val field: Pos? = null,
)

/** Derived limits so the client does not have to recompute them. */
@Serializable
data class LimitsDto(
    val buildQueues: Int = 2,
    val marchSize: Long = 0,
    val hospitalCapacity: Long = 0,
    val reinforceCapacity: Long = 0,
    val reinforcementsStationed: Long = 0,
    val freeHeroes: Int = 0,
    val maxZombieAttackLevel: Int = 1,
)

@Serializable
data class PlayerState(
    val serverTime: Long,
    val playerId: Long,
    val name: String,
    val role: Role = Role.PLAYER,
    val resources: List<ResourceDto>,
    val buildings: List<BuildingDto>,
    val timers: List<TimerDto>,
    val research: List<ResearchDto>,
    val troops: List<TroopDto>,
    val heroes: List<HeroDto>,
    val items: List<ItemCount>,
    val marches: List<MarchDto>,
    val base: Pos,
    val protectionUntil: Long = 0,
    val shieldUntil: Long = 0,
    /** End of the offline shield (E-37), 0 if none. */
    val offlineUntil: Long = 0,
    /** Donations left today (E-39). */
    val donationsLeft: Int = 0,
    /** Badges for supporting the alliance (E-40). */
    val badges: Long = 0,
    /** Shop purchases of the current week (E-40). */
    val shopBought: Map<ItemId, Int> = emptyMap(),
    val alliance: AllianceRef? = null,
    val daily: List<DailyDto> = emptyList(),
    val nextDailyResetAt: Long = 0,
    val achievements: List<AchievementDto> = emptyList(),
    val cosmetics: CosmeticsDto,
    val maxZombieLevel: Int = 0,
    val zombiesDefeated: Long = 0,
    val unreadReports: Int = 0,
    val power: Long = 0,
    val incoming: List<IncomingDto> = emptyList(),
    val openAllianceHelps: Int = 0,
    val openGifts: Int = 0,
    /** Rallies of the alliance that are still waiting and that the player has not joined (E-113). */
    val openRallies: Int = 0,
    /** Requests to join, only for those who can answer them (E-113). */
    val openRequests: Int = 0,
    val limits: LimitsDto = LimitsDto(),
    val allianceBlockUntil: Long = 0,
    val devMode: Boolean = false,
    /** Game speed of the server. The client computes costs and durations with the same formulas. */
    val gameSpeed: Double = 1.0,
    /** Everything the alliance gives its members: progress (E-39) and outposts (E-55). */
    val allianceBonuses: Map<BonusKind, Double> = emptyMap(),
    /** What the boss trophy gives, empty without it (E-124). */
    val trophyBonuses: Map<BonusKind, Double> = emptyMap(),
    /** The boss of today, from the daily reset until it is gone (E-124). */
    val boss: BossDto? = null,
    /** No relocation before this time because of an attack on a player (E-65). */
    val relocationLockedUntil: Long = 0,
    /** HQ levels whose gifts are in the inventory but whose window was not shown yet (E-67). */
    val newHqGifts: List<Int> = emptyList(),
    /** Only for admins: reported chat messages waiting for a decision (E-71). */
    val openChatReports: Int = 0,
    /** The emergency recall is ready from this time on, `null` before its HQ level (E-98). Older servers do not send it. */
    val emergencyRecallAt: Long? = null,
    /** The lightning attack is ready from this time on, `null` before its HQ level (E-165). Older servers do not send it. */
    val blitzAt: Long? = null,
    /** Record and finds of the minigame. Older servers do not send it, then the app hides the minigame. */
    val siege: SiegeDto? = null,
)

// ---------------------------------------------------------------- Map

/**
 * The boss that is announced or already there (E-124). Before it appears, [objectId] is empty and nobody knows its strength. [atk], [def] and
 * [hp] are the values of one unit, [power] is the combat power of all [unitsAtStart].
 */
@Serializable
data class BossDto(
    val startsAt: Long,
    val endsAt: Long,
    val x: Int,
    val y: Int,
    val objectId: Long? = null,
    val unitsLeft: Int = 0,
    val unitsAtStart: Int = 0,
    val atk: Double = 0.0,
    val def: Double = 0.0,
    val hp: Double = 0.0,
    val power: Long = 0,
    /** The loot is measured by zombie groups of this level. */
    val rewardLevel: Int = 1,
)

@Serializable
data class MapObjectDto(
    val id: Long,
    val kind: MapObjectKind,
    val x: Int,
    val y: Int,
    val level: Int = 0,
    val resType: Resource? = null,
    val amount: Long? = null,
    val playerId: Long? = null,
    val playerName: String? = null,
    val allianceId: Long? = null,
    val allianceTag: String? = null,
    val skin: Cosmetic? = null,
    val shielded: Boolean = false,
    val occupiedByMarchId: Long? = null,
    val power: Long? = null,
    /** The owner has an offline shield (E-37). */
    val offline: Boolean = false,
    /** HQ level of the base owner, for the attack limit in the client (E-36). */
    val hq: Int = 0,
    /** Outposts (E-55): site in the balance file and hordes beaten off. [allianceId] is the holder. */
    val site: Int = 0,
    val hordes: Int = 0,
    /** The owner of this base holds the boss trophy (E-124). */
    val trophy: Boolean = false,
)

@Serializable
data class MarchDto(
    val id: Long,
    val playerId: Long,
    val kind: MarchKind,
    val state: MarchState,
    val fromX: Int,
    val fromY: Int,
    val toX: Int,
    val toY: Int,
    val departAt: Long,
    val arriveAt: Long,
    val troopCount: Int,
    /** Not set for other players' marches. */
    val heroId: HeroId? = null,
    val playerName: String? = null,
    val allianceId: Long? = null,
    val allianceTag: String? = null,
    val targetId: Long? = null,
    val rallyId: Long? = null,
    /** Only for own marches. */
    val troops: List<TroopCount>? = null,
    val cargo: Cost? = null,
    val gatherEndAt: Long? = null,
    val gatherRatePerHour: Double? = null,
    val gatherStartAt: Long? = null,
    val load: Long? = null,
    val hostId: Long? = null,
)

@Serializable
data class MapSnapshot(val width: Int, val height: Int, val objects: List<MapObjectDto>, val marches: List<MarchDto>)

// ---------------------------------------------------------------- Commands

@Serializable
data class BuildRequest(val plot: Plot, val type: BuildingType? = null)

@Serializable
data class DemolishRequest(val plot: Plot)

@Serializable
data class ResearchRequest(val tech: Tech)

@Serializable
data class TrainRequest(val building: BuildingType, val tier: Int, val count: Int, val type: UnitType? = null)

/** Turns [count] units of tier [fromTier] at home into the higher [tier] (E-129). */
@Serializable
data class UpgradeRequest(val building: BuildingType, val fromTier: Int, val tier: Int, val count: Int)

@Serializable
data class HealRequest(val units: List<TroopCount>)

@Serializable
data class SpeedupRequest(val item: ItemId, val count: Int)

@Serializable
data class ItemUseRequest(val item: ItemId, val count: Int = 1, val heroId: HeroId? = null, val x: Int? = null, val y: Int? = null)

/** Opens all supply chests of one resource, without [resource] those of all (E-77). */
@Serializable
data class OpenChestsRequest(val resource: Resource? = null)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class MarchRequest(
    val kind: MarchKind, val heroId: HeroId? = null, val troops: List<TroopCount> = emptyList(), val x: Int, val y: Int,
    /** A lightning attack (E-165). Only sent if it is one. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val blitz: Boolean = false,
)

@Serializable
data class RallyRequest(val x: Int, val y: Int, val waitMinutes: Int, val heroId: HeroId, val troops: List<TroopCount>)

@Serializable
data class RallyJoinRequest(val heroId: HeroId, val troops: List<TroopCount>)

@Serializable
data class CosmeticEquipRequest(val skin: Cosmetic? = null, val frame: Cosmetic? = null)

// ---------------------------------------------------------------- Alliances

@Serializable
data class AllianceCreateRequest(val name: String, val tag: String, val joinMode: JoinMode, val description: String = "")

@Serializable
data class AllianceSettingsRequest(val joinMode: JoinMode, val description: String)

@Serializable
data class AllianceSummaryDto(
    val id: Long,
    val name: String,
    val tag: String,
    val members: Int,
    val power: Long,
    val joinMode: JoinMode,
    val leaderName: String,
    val requested: Boolean = false,
    val memberLimit: Int = 0,
)

@Serializable
data class AllianceMemberDto(
    val playerId: Long,
    val name: String,
    val rank: AllianceRank,
    val power: Long,
    val hqLevel: Int,
    val lastLoginAt: Long,
    val frame: Cosmetic = Cosmetic.FRAME_DEFAULT,
)

@Serializable
data class AllianceDetailDto(
    val summary: AllianceSummaryDto,
    val description: String,
    val createdAt: Long,
    val members: List<AllianceMemberDto>,
    /** Alliance progress per category (E-39). */
    val tech: List<AllianceTechDto> = emptyList(),
    val memberLimit: Int = 0,
)

/** One category of alliance progress. [nextCost] is `null` when the category is maxed. */
@Serializable
data class AllianceTechDto(val tech: AllianceTech, val level: Int, val progress: Int, val needed: Int, val nextCost: Cost? = null)

@Serializable
data class DonateRequest(val tech: AllianceTech)

@Serializable
data class ShopBuyRequest(val item: ItemId, val count: Int = 1)

@Serializable
data class AllianceRequestDto(val playerId: Long, val name: String, val hqLevel: Int, val power: Long, val createdAt: Long)

@Serializable
data class HelpRequestDto(
    val timerId: Long,
    val playerId: Long,
    val playerName: String,
    val kind: TimerKind,
    val target: String,
    val helpCount: Int,
    val helpMax: Int,
    val endsAt: Long,
)

@Serializable
data class RallyParticipantDto(
    val playerId: Long,
    val name: String,
    val marchId: Long,
    val units: Int,
    val state: MarchState,
    val arriveAt: Long,
)

@Serializable
data class RallyDto(
    val id: Long,
    val allianceId: Long,
    val leaderId: Long,
    val leaderName: String,
    val targetId: Long,
    val targetKind: MapObjectKind,
    val targetName: String,
    val targetLevel: Int,
    val x: Int,
    val y: Int,
    val launchAt: Long,
    val state: RallyState,
    val participants: List<RallyParticipantDto>,
    val arriveAt: Long? = null,
)

/** An outpost of the alliance territory (E-55). Name, level and bonus are in the balance file under [site]. */
@Serializable
data class OutpostDto(
    val site: Int,
    val x: Int,
    val y: Int,
    /** Holder, `null` = zombies. */
    val allianceId: Long? = null,
    val allianceTag: String? = null,
    val allianceName: String? = null,
    val heldSince: Long = 0,
    /** Nest level of the guards or of the next horde. */
    val threat: Int = 1,
    val garrisonMarches: Int = 0,
    val garrisonUnits: Long = 0,
    /** Only for members of the holding alliance. */
    val garrison: List<RallyParticipantDto> = emptyList(),
    /** The own alliance lost it to the zombies and cannot attack it before. 0 = no lock. */
    val lockedUntil: Long = 0,
    /** The own alliance has used its attack of this battle time. */
    val attacked: Boolean = false,
)

/** All outposts with the current or next battle time and the next horde. */
@Serializable
data class OutpostsDto(val battleFrom: Long, val battleUntil: Long, val hordeAt: Long, val outposts: List<OutpostDto>)

@Serializable
data class GiftDto(val id: Long, val level: Int, val createdAt: Long, val expiresAt: Long)

// ---------------------------------------------------------------- Chat

@Serializable
data class ChatMessageDto(
    val id: Long,
    val channel: String,
    val senderId: Long?,
    val senderName: String,
    val frame: Cosmetic = Cosmetic.FRAME_DEFAULT,
    val text: String,
    val createdAt: Long,
    val deleted: Boolean = false,
    /** System message (e.g. admin announcement). */
    val system: Boolean = false,
)

@Serializable
data class ChatPostRequest(val text: String)

/** Response to a chat message: either the sent message or the result of an admin command. */
@Serializable
data class ChatPostResponse(val message: ChatMessageDto? = null, val system: String? = null)

@Serializable
data class ChatReportDto(val id: Long, val messageId: Long, val text: String, val senderName: String, val reporterName: String, val createdAt: Long)

// ---------------------------------------------------------------- Rankings and profile

@Serializable
data class RankingEntryDto(
    val rank: Int,
    val id: Long,
    val name: String,
    val value: Long,
    val allianceTag: String? = null,
    val frame: Cosmetic? = null,
    /** Only in the list `siege`: the HQ the record was reached with. */
    val hq: Int? = null,
)

/**
 * [kind]: `player-power`, `alliance-power`, `siege`, a [Stat] in lower case, or `alliance-kills` and `alliance-bosses`. The last two and every
 * statistic also exist for the running week, with `-week` at the end. `siege` is the most waves held in one run of the minigame.
 */
@Serializable
data class RankingDto(val kind: String, val entries: List<RankingEntryDto>, val own: RankingEntryDto? = null)

@Serializable
data class PlayerProfileDto(
    val id: Long,
    val name: String,
    val allianceId: Long? = null,
    val allianceTag: String? = null,
    val allianceName: String? = null,
    val power: Long,
    val hqLevel: Int,
    val skin: Cosmetic,
    val frame: Cosmetic,
    val zombiesDefeated: Long,
    val base: Pos? = null,
    val createdAt: Long = 0,
    /** Everything but [Stat.SUPPORT], which only the own alliance sees in its ranking. */
    val stats: List<StatDto> = emptyList(),
    /** Record in the minigame and the HQ it was reached with, 0 without one. */
    val siegeRecord: Int = 0,
    val siegeHq: Int = 0,
)

@Serializable
data class StatDto(val stat: Stat, val total: Long, val week: Long)

// ---------------------------------------------------------------- Administration (E-71)

/** An invite code created in the app. Without [maxUses] or [expiresAt] there is no limit. */
@Serializable
data class InviteDto(
    val code: String,
    val note: String = "",
    val maxUses: Int? = null,
    val uses: Int = 0,
    val expiresAt: Long? = null,
    val revoked: Boolean = false,
    val createdAt: Long = 0,
    val createdBy: String? = null,
    /** Players who registered with it and still exist. */
    val players: List<String> = emptyList(),
    /** Can still be used right now. */
    val active: Boolean = true,
)

@Serializable
data class InviteCreateRequest(val note: String = "", val maxUses: Int? = null, val days: Int? = null)

/** Switches the code from `config.json` on or off. */
@Serializable
data class ServerCodeRequest(val active: Boolean)

@Serializable
data class AdminPlayerDto(
    val id: Long,
    val name: String,
    val role: Role = Role.PLAYER,
    val hqLevel: Int = 0,
    val power: Long = 0,
    val allianceTag: String? = null,
    val createdAt: Long = 0,
    val lastActiveAt: Long = 0,
    val bannedUntil: Long = 0,
    val banReason: String? = null,
    val mutedUntil: Long = 0,
)

/** Everything the administration panel shows. */
@Serializable
data class AdminDto(
    val serverUrl: String,
    /** The code from `config.json`, valid until an admin switches it off. */
    val serverCode: String,
    val serverCodeActive: Boolean,
    val invites: List<InviteDto> = emptyList(),
    val players: List<AdminPlayerDto> = emptyList(),
    val reports: List<ChatReportDto> = emptyList(),
    val maxPlayers: Int = 0,
)

/** The same commands as in the chat, e.g. `/ban Max 7d`. */
@Serializable
data class AdminCommandRequest(val text: String)

@Serializable
data class AdminCommandResponse(val text: String, val admin: AdminDto)
