package bayern.kickner.ruinborn.shared.balance

import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlinx.serialization.Serializable

/**
 * All game numbers from `balance.json` (concept section 13, "balance file").
 * Each top-level key maps to exactly one data class. Required fields have no default values
 * so an incomplete file fails to decode. [validate] additionally checks value ranges
 * and the completeness of the maps.
 */
@Serializable
data class Balance(
    val version: Int,
    val start: StartBalance,
    val buildings: Map<BuildingType, BuildingBalance>,
    val resourcePlots: Map<Plot, Int>,
    /** The HQ may be at most this many levels above every fixed building (E-46). */
    val hqMaxGap: Int,
    val late: LateBalance,
    val timers: TimersBalance,
    val research: ResearchBalance,
    val units: Map<UnitType, UnitBalance>,
    val tiers: TiersBalance,
    val hospital: HospitalBalance,
    val heroes: HeroesBalance,
    val map: MapBalance,
    val zombies: ZombiesBalance,
    val nests: NestsBalance,
    val fields: FieldsBalance,
    val spawn: SpawnBalance,
    val boss: BossBalance,
    val relocation: RelocationBalance,
    val marches: MarchesBalance,
    val combat: CombatBalance,
    val scouting: ScoutingBalance,
    val protection: ProtectionBalance,
    val alliance: AllianceBalance,
    val rally: RallyBalance,
    val gifts: GiftsBalance,
    val items: ItemsBalance,
    val daily: DailyBalance,
    val hqGifts: HqGiftsBalance,
    val achievements: List<AchievementBalance>,
    val cosmetics: CosmeticsBalance,
    val chat: ChatBalance,
    val reports: ReportsBalance,
    val rankings: RankingsBalance,
    /** Items every account gets at the first daily reset of a calendar year (E-38). */
    val yearStart: List<ItemCount>,
    val allianceTech: AllianceTechBalance,
    val badges: BadgesBalance,
    val shop: List<ShopOffer>,
    val outposts: OutpostsBalance,
    /** Minigame and weekly alarm. */
    val siege: SiegeBalance,
)

/** Amount per resource. A list `[F, W, S]` in `balance.json`, an object in DTOs. */
@Serializable
data class Cost(val food: Long = 0, val wood: Long = 0, val steel: Long = 0) {
    operator fun get(r: Resource): Long = when (r) {
        Resource.FOOD -> food
        Resource.WOOD -> wood
        Resource.STEEL -> steel
    }

    operator fun plus(o: Cost) = Cost(food + o.food, wood + o.wood, steel + o.steel)
    operator fun times(n: Long) = Cost(food * n, wood * n, steel * n)

    /** Multiplied by [factor], rounded down. */
    fun scaled(factor: Double) = Cost((food * factor).toLong(), (wood * factor).toLong(), (steel * factor).toLong())

    val total: Long get() = food + wood + steel
    fun isZero() = food == 0L && wood == 0L && steel == 0L

    companion object {
        val ZERO = Cost()
        fun of(list: List<Long>) = Cost(list[0], list[1], list[2])
        fun of(r: Resource, amount: Long) = when (r) {
            Resource.FOOD -> Cost(food = amount)
            Resource.WOOD -> Cost(wood = amount)
            Resource.STEEL -> Cost(steel = amount)
        }
    }
}

@Serializable
data class StartBalance(
    val buildings: Map<Plot, Int>,
    val resourceBuildings: Map<Plot, BuildingType>,
    val food: Long,
    val wood: Long,
    val steel: Long,
    val troops: List<StartTroop>,
    val heroes: List<HeroId>,
    val items: Map<ItemId, Int>,
    val spawnZone: Int,
    val minBaseDistance: Double,
)

@Serializable
data class StartTroop(val type: UnitType, val tier: Int, val count: Int)

/**
 * A building type. The general values apply to all types, the effect values only to the respective type
 * ([validate] reports missing required effects).
 */
@Serializable
data class BuildingBalance(
    val baseCost: List<Long>,
    val baseTimeSec: Double,
    val costGrowth: Double,
    val timeGrowth: Double,
    /** From this level on values grow linearly ([LateBalance]). */
    val lateFrom: Int,
    val maxLevel: Int,
    val unlockHq: Int,
    /** FARM, SAWMILL, STEEL_MILL: production per hour at level 1 and growth. */
    val prodPerHour: Double? = null,
    val prodGrowth: Double? = null,
    /** WAREHOUSE: capacity per resource, growth and protected share. */
    val capacityBase: Double? = null,
    val capacityGrowth: Double? = null,
    val protectedShare: Double? = null,
    /** WALL: defense bonus per level. */
    val defensePerLevel: Double? = null,
    /** BARRACKS, FACTORY, RANGE: order size = orderBase + orderPerLevel × (L−1). */
    val orderBase: Int? = null,
    val orderPerLevel: Int? = null,
    /** HOSPITAL: capacity = capacityBase × capacityGrowth^(L−1) (uses the capacity fields). */
    /** RALLY_POINT: march size = marchBase + marchPerLevel × (L−1). */
    val marchBase: Int? = null,
    val marchPerLevel: Int? = null,
    /** ALLIANCE_CENTER: helps = helpBase + ⌊L / helpLevelDivisor⌋, reinforcement capacity = reinforceBase + reinforcePerLevel × (L−1). */
    val helpBase: Int? = null,
    val helpLevelDivisor: Int? = null,
    val reinforceBase: Int? = null,
    val reinforcePerLevel: Int? = null,
    /** LAB: research level n requires lab ≥ labPerResearchLevel × n + labOffset. */
    val labPerResearchLevel: Int? = null,
    val labOffset: Int? = null,
)

/** Linear growth per level above `lateFrom`, as a share of the value at `lateFrom` (E-45). */
@Serializable
data class LateBalance(
    /** Building and research costs, warehouse capacity. */
    val costPerLevel: Double,
    /** Building and research time. */
    val timePerLevel: Double,
    /** Production, hospital capacity, hero experience needed. */
    val yieldPerLevel: Double,
    /** Share of a percentage bonus per level (research, heroes, wall). */
    val bonusShare: Double,
)

@Serializable
data class TimersBalance(
    val buildQueues: Int,
    /** One more build queue from each of these HQ levels on (E-66). */
    val extraBuildQueueHq: List<Int>,
    val cancelRefundShare: Double,
)

@Serializable
data class ResearchBalance(
    val baseCost: List<Long>,
    val costGrowth: Double,
    val baseTimeSec: Double,
    val timeGrowth: Double,
    /** From this level on values grow linearly ([LateBalance]). */
    val lateFrom: Int,
    val maxLevel: Int,
    val unlockHq: Int,
    /** Technologies that keep their full effect above [lateFrom] (E-62). */
    val fullLateEffect: List<Tech>,
    /** Effect per research level. */
    val techs: Map<Tech, Map<BonusKind, Double>>,
)

@Serializable
data class UnitBalance(
    val atk: Double,
    val def: Double,
    val hp: Double,
    val load: Double,
    val secPerTile: Double,
    val cost: List<Long>,
    val trainSec: Double,
)

@Serializable
data class TiersBalance(
    val maxTier: Int,
    val statGrowth: Double,
    val loadGrowth: Double,
    val trainGrowth: Double,
    val unlockLevels: List<Int>,
)

@Serializable
data class HospitalBalance(
    /** Healing costs this share of the training costs, research lowers it further (`HEAL_COST`). */
    val healCostShare: Double,
    /** Every unit takes this long, whatever its tier (E-125). */
    val healSecPerUnit: Double,
    /** Every hospital level above the first adds this much healing speed. */
    val healSpeedPerLevel: Double,
)

@Serializable
data class HeroesBalance(
    /** From this level on values grow linearly ([LateBalance]). */
    val lateFrom: Int,
    val maxLevel: Int,
    val xpBase: Double,
    val xpGrowth: Double,
    /** PvP experience = pvpXpFactor × Σ (enemy units lost × their tier). */
    val pvpXpFactor: Double,
    val heroes: Map<HeroId, HeroBalance>,
)

@Serializable
data class HeroBalance(
    val unlockHq: Int,
    val bonusPerLevel: Map<BonusKind, Double>,
)

@Serializable
data class MapBalance(
    val width: Int,
    val height: Int,
    val centerX: Int,
    val centerY: Int,
    /** Zone 3 if r ≤ zone3MaxR, zone 2 if r ≤ zone2MaxR, otherwise zone 1. */
    val zone3MaxR: Double,
    val zone2MaxR: Double,
)

/** Linear growth of monsters per level above [from], as a share of the value at [from] (E-50). */
@Serializable
data class MonsterLateBalance(val from: Int, val countPerLevel: Double, val statPerLevel: Double, val rewardPerLevel: Double, val xpPerLevel: Double)

/** Growth of the zombies per level above [from], instead of the growth up to there (E-122). */
@Serializable
data class ZombieLateBalance(val from: Int, val countGrowth: Double, val statGrowth: Double, val rewardGrowth: Double, val xpGrowth: Double)

@Serializable
data class ZombiesBalance(
    val minLevel: Int,
    val maxLevel: Int,
    val late: ZombieLateBalance,
    val countBase: Double,
    val countGrowth: Double,
    val atkBase: Double,
    val defBase: Double,
    val hpBase: Double,
    val statGrowth: Double,
    val rewardBase: Double,
    val rewardGrowth: Double,
    val steelShare: Double,
    val xpBase: Double,
    val xpGrowth: Double,
    /** Lucky find: with this chance the chests are worth [luckyFactor] times as much (E-47). */
    val luckyChance: Double,
    val luckyFactor: Double,
    /** Each entry is rolled on its own after a win (E-38, E-48). */
    val drops: List<Drop>,
    /** Extra reward for the first win over a level: the first entry with level ≤ maxLevel applies (E-65). */
    val firstWin: List<FirstWinReward>,
)

/** [minHq]: only players with at least this HQ level can get the item. */
@Serializable
data class Drop(val item: ItemId, val chance: Double, val minHq: Int = 1)

@Serializable
data class FirstWinReward(val maxLevel: Int, val items: List<ItemCount>)

@Serializable
data class ItemCount(val item: ItemId, val count: Int = 1)

@Serializable
data class NestsBalance(
    val minLevel: Int,
    val maxLevel: Int,
    val late: MonsterLateBalance,
    val countBase: Double,
    val countGrowth: Double,
    val atkBase: Double,
    val defBase: Double,
    val hpBase: Double,
    val statGrowth: Double,
    val rewardFoodWoodBase: Double,
    val rewardSteelBase: Double,
    val rewardGrowth: Double,
    val speedupItem: ItemId,
    val speedupsPerLevel: Int,
    val xpBase: Double,
    val xpGrowth: Double,
    /** Shares in the common pot: one per participant, at most this many (E-47). */
    val potMaxShares: Int,
    val drops: List<Drop>,
)

@Serializable
data class FieldsBalance(
    val minLevel: Int,
    val maxLevel: Int,
    val stockBase: Double,
    val stockGrowth: Double,
    val steelShare: Double,
    val rateBase: Double,
    val ratePerLevel: Double,
    /** From this level on the rate grows by [lateRatePerLevel] of its value at this level. */
    val lateFrom: Int,
    val lateRatePerLevel: Double,
    /** Level the best own farm, sawmill or steel mill needs per field level (E-49). Levels not listed are free for all. */
    val minProductionLevel: Map<Int, Int>,
)

@Serializable
data class SpawnBalance(
    val intervalSec: Long,
    /** Share of zombies, nests and fields that move to another tile of their zone at the daily reset (E-50). */
    val nightlyMoveShare: Double,
    /** New nests come every so many hours, counted from midnight in the time zone of the server (E-108). Must divide a day evenly. */
    val nestEveryHours: Int,
    /** A field with less than this share of its original supply disappears when nobody uses it (E-119). */
    val remnantShare: Double,
    val zones: List<ZoneSpawn>,
)

@Serializable
data class ZoneSpawn(
    val zone: Int,
    val zombies: SpawnRange,
    val nests: SpawnRange,
    val fields: SpawnRange,
)

@Serializable
data class SpawnRange(val minLevel: Int, val maxLevel: Int, val count: Int)

/** The boss on the map (E-124). Hours and minutes are real time in the time zone of the server. */
@Serializable
data class BossBalance(
    val daysPerWeek: Int,
    /** It appears at a random minute from [fromHour] to [toHour]. */
    val fromHour: Int,
    val toHour: Int,
    val durationMin: Int,
    val zone: Int,
    /** Only players who were active in the last days count for its strength. */
    val activeDays: Double,
    /** Its number of units as a share of the strongest march. */
    val minShare: Double,
    val maxShare: Double,
    /** All of the damage is worth as much as so many zombie groups of the highest level anybody has beaten. */
    val lootGroups: Double,
    /** Speed-ups for all of the damage. */
    val speedupMinutes: Long,
    /** Only for the march or rally that beats it. */
    val lastHit: List<ItemCount>,
    /** Bonuses of the trophy, until the next boss is beaten. */
    val trophy: Map<BonusKind, Double>,
    /** Share of the strongest army in a rally that is needed for the trophy. */
    val trophyMinShare: Double,
)

@Serializable
data class RelocationBalance(
    /** Minimum HQ level per zone (zone 1 is always allowed). */
    val minHqByZone: Map<Int, Int>,
    /** No relocation for this many minutes after attacking a player (E-65). */
    val lockAfterAttackMin: Double,
)

@Serializable
data class MarchesBalance(
    val maxScouts: Int,
    val minUnits: Int,
    /** How long the way back takes, as a share of the way there (E-163). */
    val returnTime: Double,
    val emergencyRecall: EmergencyRecallBalance,
    val blitz: BlitzBalance,
)

/** Brings attack and gathering marches home at once (E-98). Real time, the game speed does not matter. */
@Serializable
data class EmergencyRecallBalance(
    val unlockHq: Int,
    val cooldownHours: Double,
    /** How long the way home takes at most. */
    val returnSec: Double,
)

/** The lightning attack (E-165). Real time, the game speed does not matter. */
@Serializable
data class BlitzBalance(
    val unlockHq: Int,
    val cooldownHours: Double,
    /** How long the way there takes at most. */
    val arriveSec: Double,
)

@Serializable
data class CombatBalance(
    val maxRounds: Int,
    val counterMultiplier: Double,
    val defenseConstant: Double,
    /** Each side rolls a damage factor between 1 − luck and 1 + luck once per battle (E-63). */
    val luck: Double,
    /** Against zombies: from this share of losses on all of them need the hospital, below it proportionally fewer (E-126). */
    val fullWoundsFrom: Double,
    val rating: RatingBalance,
    /** Who counters whom: key beats value. */
    val counters: Map<UnitType, UnitType>,
    /** Order in which losses of the same tier go to the hospital. */
    val hospitalOrder: List<UnitType>,
)

/** Limits of the rating shown before an attack on zombies (E-64). */
@Serializable
data class RatingBalance(
    /** Hopeless if not even this share of the zombies falls. */
    val hopelessKillShare: Double,
    /** Superior if at most this share of the own troops ends up in the hospital with bad luck. */
    val superiorLossShare: Double,
)

@Serializable
data class ScoutingBalance(
    val foodCost: Long,
    /** Always half of what a vehicle needs (E-164). [BalanceCodec] sees to that, the field is here for apps that read it. */
    val secPerTile: Double,
)

@Serializable
data class ProtectionBalance(
    val newbieHours: Double,
    val newbieEndsAtHq: Int,
    val recoveryLosses: Int,
    val recoveryWindowHours: Double,
    val recoveryShieldHours: Double,
    /** Share of the plunderable resources or of all own units a defeat must cost to count (E-102). */
    val recoveryMinLoss: Double,
    /** Days without login until the offline shield starts (E-37). */
    val inactivityDays: Double,
    /** The offline shield ends this many days after the last login. */
    val offlineShieldDays: Double,
    /** Accounts are deleted this many days after the last login (or the end of a ban). */
    val deleteAfterDays: Double,
    val levelGap: LevelGapBalance,
)

/** Attack limit (E-36): below [openFromHq] the actor may be at most [maxAbove] HQ levels higher than the target. */
@Serializable
data class LevelGapBalance(val openFromHq: Int, val maxAbove: Int)

@Serializable
data class AllianceBalance(
    /** Places without alliance progress; the MEMBERS category adds more (E-39). */
    val baseMembers: Int,
    val foundMinHq: Int,
    val joinMinHq: Int,
    val nameMinLength: Int,
    val nameMaxLength: Int,
    val tagLength: Int,
    val descriptionMaxLength: Int,
    val requestExpiryDays: Double,
    val joinBlockHours: Double,
    val leaderInactiveDays: Double,
    val helpsWithoutCenter: Int,
    val helpMinSec: Double,
    val helpShare: Double,
)

@Serializable
data class RallyBalance(
    val waitMinutes: List<Int>,
    val maxJoiners: Int,
)

@Serializable
data class GiftsBalance(
    val foodWoodPerLevel: Long,
    val item: ItemId,
    val itemCount: Int,
    val expiryDays: Double,
)

@Serializable
data class ItemsBalance(
    /** Speed-ups: duration in seconds (divided by gameSpeed). */
    val speedups: Map<ItemId, Long>,
    val chests: Map<ItemId, ChestBalance>,
    /** Peace shields: duration in hours. */
    val shields: Map<ItemId, Double>,
    /** Hero manuals: experience. */
    val heroBooks: Map<ItemId, Long>,
)

@Serializable
data class ChestBalance(val resource: Resource, val amount: Long)

/**
 * A reward: either a fixed item, chests of one resource whose amount depends on the HQ level when claimed
 * (`chest`), or a cosmetic. The fields are optional because this is a union.
 */
@Serializable
data class Reward(
    val item: ItemId? = null,
    val chest: Resource? = null,
    val chestAmount: Long? = null,
    val cosmetic: Cosmetic? = null,
    val count: Int = 1,
)

@Serializable
data class DailyBalance(
    val tasks: Map<DailyTask, DailyTaskBalance>,
    /** Resources in a chest reward by HQ level: the first entry with HQ ≤ maxHq applies. */
    val chestAmounts: List<ChestAmountByHq>,
)

@Serializable
data class DailyTaskBalance(val target: Long, val rewards: List<Reward>)

@Serializable
data class ChestAmountByHq(val maxHq: Int, val amount: Long)

/** Gifts for every new HQ level, straight into the inventory (E-67). */
@Serializable
data class HqGiftsBalance(
    /** The first entry with level ≤ maxHq applies. */
    val byLevel: List<HqGiftStep>,
    /** Extra gifts at certain levels. */
    val milestones: Map<Int, List<Reward>>,
)

/** [chestAmount] of every resource as supply chests plus [items]. */
@Serializable
data class HqGiftStep(val maxHq: Int, val chestAmount: Long, val items: List<ItemCount>)

@Serializable
data class AchievementBalance(
    val id: AchievementId,
    val kind: AchievementKind,
    val target: Long,
    val rewards: List<Reward>,
)

@Serializable
data class CosmeticsBalance(
    val defaultSkin: Cosmetic,
    val defaultFrame: Cosmetic,
)

@Serializable
data class ChatBalance(
    val maxLength: Int,
    val minIntervalMs: Long,
    val historyDays: Double,
    val pageSize: Int,
)

@Serializable
data class ReportsBalance(
    val retentionDays: Double,
    val pageSize: Int,
)

@Serializable
data class RankingsBalance(
    val topN: Int,
    val powerPerBuildingLevel: Long,
    val powerPerResearchLevel: Long,
    val powerPerHeroLevel: Long,
)

/** Alliance progress (concept section 9, E-39). */
@Serializable
data class AllianceTechBalance(
    /** Donations per player and day over all categories. */
    val donationsPerDay: Int,
    val categories: Map<AllianceTech, AllianceTechCategory>,
)

@Serializable
data class AllianceTechCategory(
    val maxLevel: Int,
    /** Donations needed from level L to L + 1, one entry per level. */
    val donationsPerLevel: List<Int>,
    /** Resources of one donation at level 0 as `[F, W, S]`. */
    val cost: List<Long>,
    val costGrowth: Double,
    val bonusPerLevel: Map<BonusKind, Double> = emptyMap(),
    val membersPerLevel: Int = 0,
)

/** Badges for supporting the alliance (E-40). */
@Serializable
data class BadgesBalance(
    val perHelp: Long,
    val perRally: Long,
    val perReinforcement: Long,
    val perDonation: Long,
    /** Cap per player and day for badges from rallies and reinforcements, so tiny fights cannot farm them. */
    val combatPerDay: Long,
    /** Cap per player and day for badges from alliance help. Helping itself has no limit (E-101). */
    val helpPerDay: Long,
    /** A lost attack only counts as a real fight if the attackers had this share of the defenders' combat power (E-105). */
    val minPowerShare: Double,
)

/** One shop offer. [weeklyLimit] `null` means unlimited (E-40). */
@Serializable
data class ShopOffer(val item: ItemId, val price: Long, val weeklyLimit: Int? = null)

/** Places on the map that alliances take, garrison and lose again (E-55). */
@Serializable
data class OutpostsBalance(
    val sites: List<OutpostSite>,
    val levels: Map<Int, OutpostLevel>,
    /** So many outposts one alliance may hold. */
    val maxPerAlliance: Int,
    /** Garrison marches per outpost, one per player. */
    val maxGarrison: Int,
    /** Highest level of guards and hordes anywhere. The levels have lower limits of their own, apps up to 0.2.0 only know this one. */
    val maxThreat: Int,
    /** Whoever loses an outpost to the zombies cannot attack it for this long. */
    val retakeHours: Double,
    /** Daily window for rallies against outposts held by an alliance, in the server's time zone. */
    val battleStartHour: Int,
    val battleHours: Int,
    /** Weekly horde: 1 = Monday to 7 = Sunday, hour in the server's time zone. */
    val hordeDay: Int,
    val hordeHour: Int,
)

@Serializable
data class OutpostSite(val id: Int, val name: String, val x: Int, val y: Int, val level: Int, val bonus: Map<BonusKind, Double>)

@Serializable
data class OutpostLevel(
    /** Territory: all tiles within this distance. */
    val radius: Double,
    /** Extra gather speed for members on fields inside the territory. */
    val gatherBonus: Double,
    /** Defence bonus of the garrison. */
    val defenseBonus: Double,
    /** Nest level of the guards and the first horde. */
    val threat: Int,
    /** Highest level hordes and guards reach here, so an outpost can be held for good (E-94). */
    val maxThreat: Int,
)
