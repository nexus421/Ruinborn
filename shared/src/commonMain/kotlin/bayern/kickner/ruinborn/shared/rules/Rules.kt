package bayern.kickner.ruinborn.shared.rules

import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BuildingBalance
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.ItemCount
import bayern.kickner.ruinborn.shared.balance.OutpostLevel
import bayern.kickner.ruinborn.shared.balance.OutpostSite
import bayern.kickner.ruinborn.shared.balance.Reward
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Rounds down with protection against floating point artifacts (e.g. 6599.9999999 instead of 6600). */
fun floorSafe(x: Double): Long = floor(x + 1e-9).toLong()

/** Rounds up with protection against floating point artifacts (e.g. 60.0000001 instead of 60). */
fun ceilSafe(x: Double): Long = ceil(x - 1e-9).toLong()

/** X(L) = X₀ · w^(L−1) */
fun growth(x0: Double, w: Double, level: Int): Double = x0 * w.pow(level - 1)

/** X(L) for long progress (E-45): exponential up to level [from], then linear: X(from) · (1 + [perLevel] · (L − from)). */
fun lateGrowth(x0: Double, w: Double, level: Int, from: Int, perLevel: Double): Double =
    growth(x0, w, min(level, from)) * (1.0 + perLevel * max(0, level - from))

/** X(L) with a second growth: [w] per level up to [from], [later] per level above it (E-122). */
fun laterGrowth(x0: Double, w: Double, level: Int, from: Int, later: Double): Double =
    growth(x0, w, min(level, from)) * later.pow(max(0, level - from))

/** Levels that count for a percentage bonus: every level above [from] only with [share] (E-45). */
fun bonusLevels(level: Int, from: Int, share: Double): Double = min(level, from) + share * max(0, level - from)

const val MS_PER_SEC = 1000L
const val MS_PER_HOUR = 3_600_000L
const val MS_PER_DAY = 86_400_000L

/** Stats of a troop (type and tier) without bonuses. */
data class UnitStats(
    val atk: Double,
    val def: Double,
    val hp: Double,
    val load: Double,
    val secPerTile: Double,
    val cost: Cost,
    val trainSec: Double,
) {
    /** Combat power = attack + defense + HP ÷ 10, with base values without bonuses. */
    val power: Double get() = atk + def + hp / 10.0
}

data class MonsterStats(val count: Int, val atk: Double, val def: Double, val hp: Double) {
    /** Combat power of the whole group, the same formula as for troops. */
    val power: Long get() = floorSafe((atk + def + hp / 10.0) * count)
}

/** What a share of the damage to the boss is worth. [value] is handed out as supply chests ([Rules.packChests]). */
data class BossLoot(val value: Cost, val speedupMinutes: Long, val heroXp: Long)

/** [value] is handed out as supply chests ([Rules.packChests]). */
data class ZombieReward(val value: Cost, val heroXp: Long)

/** [value] is a full share of the common pot ([Rules.nestPot]), the rest goes to every participant. */
data class NestReward(val value: Cost, val speedups: Int, val speedupItem: ItemId, val heroXp: Long)

/**
 * All formulas of the concept in one place. Server and client use the same class so displayed
 * costs and durations match the server exactly.
 *
 * Durations are returned in milliseconds (whole seconds, at least 1 s). `gameSpeed` divides all
 * durations and multiplies production and gathering rates.
 */
class Rules(val balance: Balance, val gameSpeed: Double = 1.0) {
    init {
        require(gameSpeed > 0.0) { "gameSpeed muss > 0 sein" }
    }

    // ---------------------------------------------------------------- General

    /** T = ⌈T₀ / ((1 + B) · g)⌉ seconds, at least 1 s, as ms. */
    fun durationMs(baseSec: Double, speedBonus: Double = 0.0): Long =
        max(1L, ceilSafe(baseSec / ((1.0 + speedBonus) * gameSpeed))) * MS_PER_SEC

    /** W = ⌊W₀ · (1 + B)⌋ */
    fun value(w0: Double, bonus: Double = 0.0): Long = floorSafe(w0 * (1.0 + bonus))

    // ---------------------------------------------------------------- Buildings

    fun building(type: BuildingType): BuildingBalance = balance.buildings.getValue(type)

    fun buildingCost(type: BuildingType, level: Int): Cost {
        val b = building(type)
        val f = lateGrowth(1.0, b.costGrowth, level, b.lateFrom, balance.late.costPerLevel)
        return Cost(floorSafe(b.baseCost[0] * f), floorSafe(b.baseCost[1] * f), floorSafe(b.baseCost[2] * f))
    }

    fun buildingTimeMs(type: BuildingType, level: Int, buildSpeedBonus: Double = 0.0): Long {
        val b = building(type)
        return durationMs(lateGrowth(b.baseTimeSec, b.timeGrowth, level, b.lateFrom, balance.late.timePerLevel), buildSpeedBonus)
    }

    /** Production per hour of a resource building (with production bonus, without gameSpeed). */
    fun productionPerHour(type: BuildingType, level: Int, bonus: Double = 0.0): Long {
        if (level <= 0) return 0
        val b = building(type)
        return value(lateGrowth(b.prodPerHour!!, b.prodGrowth!!, level, b.lateFrom, balance.late.yieldPerLevel), bonus)
    }

    fun producedResource(type: BuildingType): Resource? = when (type) {
        BuildingType.FARM -> Resource.FOOD
        BuildingType.SAWMILL -> Resource.WOOD
        BuildingType.STEEL_MILL -> Resource.STEEL
        else -> null
    }

    fun producerOf(resource: Resource): BuildingType = BuildingType.RESOURCE_TYPES.first { producedResource(it) == resource }

    /** Warehouse capacity K per resource. Grows late like the costs so every next level stays affordable. */
    fun storageCapacity(warehouseLevel: Int, storageBonus: Double = 0.0): Long {
        if (warehouseLevel <= 0) return 0
        val b = building(BuildingType.WAREHOUSE)
        return value(lateGrowth(b.capacityBase!!, b.capacityGrowth!!, warehouseLevel, b.lateFrom, balance.late.costPerLevel), storageBonus)
    }

    /** Protected share of K (rounded down). */
    fun protectedAmount(capacity: Long): Long = floorSafe(capacity * building(BuildingType.WAREHOUSE).protectedShare!!)

    fun orderSize(trainingBuilding: BuildingType, level: Int): Int {
        if (level <= 0) return 0
        val b = building(trainingBuilding)
        return b.orderBase!! + b.orderPerLevel!! * (level - 1)
    }

    fun hospitalCapacity(level: Int, bonus: Double = 0.0): Long {
        if (level <= 0) return 0
        val b = building(BuildingType.HOSPITAL)
        return value(lateGrowth(b.capacityBase!!, b.capacityGrowth!!, level, b.lateFrom, balance.late.yieldPerLevel), bonus)
    }

    fun marchSize(rallyPointLevel: Int, bonus: Double = 0.0): Long {
        if (rallyPointLevel <= 0) return 0
        val b = building(BuildingType.RALLY_POINT)
        return value((b.marchBase!! + b.marchPerLevel!! * (rallyPointLevel - 1)).toDouble(), bonus)
    }

    /** Maximum number of alliance helps per timer: a fixed value without alliance center, otherwise base + ⌊L / divisor⌋. */
    fun helpMax(allianceCenterLevel: Int): Int {
        if (allianceCenterLevel <= 0) return balance.alliance.helpsWithoutCenter
        val b = building(BuildingType.ALLIANCE_CENTER)
        return b.helpBase!! + allianceCenterLevel / b.helpLevelDivisor!!
    }

    /** Reinforcement capacity. None without an alliance center. */
    fun reinforceCapacity(allianceCenterLevel: Int): Long {
        if (allianceCenterLevel <= 0) return 0
        val b = building(BuildingType.ALLIANCE_CENTER)
        return (b.reinforceBase!! + b.reinforcePerLevel!! * (allianceCenterLevel - 1)).toLong()
    }

    /**
     * Attack limit (E-36, E-104): `true` if an actor with [actorHq] may not act against a target with [targetHq]. While one of them is
     * below `openFromHq` they may be at most `maxAbove` levels apart, so whoever may attack can also be attacked.
     */
    fun levelGapBlocks(actorHq: Int, targetHq: Int): Boolean = targetTooWeak(actorHq, targetHq) || targetTooStrong(actorHq, targetHq)

    fun targetTooWeak(actorHq: Int, targetHq: Int): Boolean =
        with(balance.protection.levelGap) { targetHq < openFromHq && actorHq > targetHq + maxAbove }

    fun targetTooStrong(actorHq: Int, targetHq: Int): Boolean = targetTooWeak(targetHq, actorHq)

    /** Resources of one donation into [tech] while the category is at [level] (E-39). */
    fun donationCost(tech: AllianceTech, level: Int): Cost {
        val c = balance.allianceTech.categories.getValue(tech)
        val f = c.costGrowth.pow(level)
        return Cost(floorSafe(c.cost[0] * f), floorSafe(c.cost[1] * f), floorSafe(c.cost[2] * f))
    }

    /** Member places of an alliance with MEMBERS progress at [membersLevel]. */
    fun allianceMemberLimit(membersLevel: Int): Int =
        balance.alliance.baseMembers + membersLevel * (balance.allianceTech.categories[AllianceTech.MEMBERS]?.membersPerLevel ?: 0)

    /** Wall bonus on defense. */
    fun wallDefenseBonus(wallLevel: Int): Double {
        val b = building(BuildingType.WALL)
        return b.defensePerLevel!! * bonusLevels(wallLevel, b.lateFrom, balance.late.bonusShare)
    }

    /**
     * First building that keeps the HQ from reaching [level], with the level it needs, or `null` (E-46): the wall at
     * [level] − 1, every other fixed building unlocked at the current HQ at [level] − hqMaxGap. [levels] holds the
     * highest level per type.
     */
    fun hqBlocker(levels: Map<BuildingType, Int>, level: Int): Pair<BuildingType, Int>? =
        BuildingType.entries.filter { it != BuildingType.HQ && it.isResource.not() && building(it).unlockHq < level }
            .map { it to if (it == BuildingType.WALL) level - 1 else level - balance.hqMaxGap }
            .firstOrNull { (type, need) -> (levels[type] ?: 0) < need }

    /** Lab level required by research level n (2n − 1). */
    fun labRequiredFor(researchLevel: Int): Int {
        val b = building(BuildingType.LAB)
        return b.labPerResearchLevel!! * researchLevel + b.labOffset!!
    }

    /** Level of the training building from which a troop tier can be trained. */
    fun tierUnlockLevel(tier: Int): Int = balance.tiers.unlockLevels[tier - 1]

    /** Highest unlocked troop tier for a given building level (0 = none). */
    fun maxTierFor(buildingLevel: Int): Int = balance.tiers.unlockLevels.count { buildingLevel >= it }

    /** Parallel build orders at an HQ level (E-66). */
    fun buildQueues(hqLevel: Int): Int = balance.timers.buildQueues + balance.timers.extraBuildQueueHq.count { hqLevel >= it }

    /** Gifts for reaching an HQ level: chests of every resource, items, extras at milestones (E-67). */
    fun hqGift(level: Int): List<Reward> {
        val step = balance.hqGifts.byLevel.first { level <= it.maxHq }
        val extra = balance.hqGifts.milestones[level] ?: emptyList()
        val items = (step.items.map { Reward(item = it.item, count = it.count) } + extra.filter { it.item != null })
            .groupBy { it.item }.map { (item, list) -> Reward(item = item, count = list.sumOf { it.count }) }
        return extra.filter { it.item == null } + items + Resource.entries.map { Reward(chest = it, chestAmount = step.chestAmount) }
    }

    // ---------------------------------------------------------------- Alarm

    /**
     * Units that are wounded if the horde of an alarm gets through (E-162): a share of all [healthy] ones, but never more than are [atHome], than fit
     * into one march and than there are [freeBeds].
     */
    fun alarmWounded(healthy: Long, atHome: Long, marchSize: Long, freeBeds: Long): Long =
        minOf(floorSafe(healthy * balance.siege.alarm.loss), atHome, marchSize, freeBeds).coerceAtLeast(0)

    /** The gift of an HQ level again, without the extras of round levels. */
    fun alarmGift(level: Int): List<Reward> {
        val step = balance.hqGifts.byLevel.first { level <= it.maxHq }
        return step.items.map { Reward(item = it.item, count = it.count) } + Resource.entries.map { Reward(chest = it, chestAmount = step.chestAmount) }
    }

    // ---------------------------------------------------------------- Research

    fun researchCost(level: Int): Cost {
        val r = balance.research
        val f = lateGrowth(1.0, r.costGrowth, level, r.lateFrom, balance.late.costPerLevel)
        return Cost(floorSafe(r.baseCost[0] * f), floorSafe(r.baseCost[1] * f), floorSafe(r.baseCost[2] * f))
    }

    fun researchTimeMs(level: Int, researchSpeedBonus: Double = 0.0): Long =
        with(balance.research) {
            durationMs(lateGrowth(baseTimeSec, timeGrowth, level, lateFrom, balance.late.timePerLevel), researchSpeedBonus)
        }

    // ---------------------------------------------------------------- Troops

    fun unitStats(type: UnitType, tier: Int): UnitStats {
        val u = balance.units.getValue(type)
        val t = balance.tiers
        val s = t.statGrowth.pow(tier - 1)
        val cost = Cost(floorSafe(u.cost[0] * s), floorSafe(u.cost[1] * s), floorSafe(u.cost[2] * s))
        return UnitStats(
            atk = u.atk * s,
            def = u.def * s,
            hp = u.hp * s,
            load = u.load * t.loadGrowth.pow(tier - 1),
            secPerTile = u.secPerTile,
            cost = cost,
            trainSec = u.trainSec * t.trainGrowth.pow(tier - 1),
        )
    }

    fun trainCost(type: UnitType, tier: Int, count: Int): Cost = unitStats(type, tier).cost * count.toLong()

    fun trainTimeMs(type: UnitType, tier: Int, count: Int, trainSpeedBonus: Double = 0.0): Long =
        durationMs(unitStats(type, tier).trainSec * count, trainSpeedBonus)

    /** An upgrade costs exactly what the higher tier costs more, so it never matters whether units were trained low first (E-129). */
    fun upgradeCost(type: UnitType, from: Int, to: Int, count: Int): Cost {
        val old = trainCost(type, from, count)
        val new = trainCost(type, to, count)
        return Cost(new.food - old.food, new.wood - old.wood, new.steel - old.steel)
    }

    /** The same for the time. */
    fun upgradeTimeMs(type: UnitType, from: Int, to: Int, count: Int, trainSpeedBonus: Double = 0.0): Long =
        durationMs((unitStats(type, to).trainSec - unitStats(type, from).trainSec) * count, trainSpeedBonus)

    /** Healing costs: a share of the training costs, lowered by [costBonus] from research (rounded down per resource). */
    fun healCost(units: List<TroopCount>, costBonus: Double = 0.0): Cost {
        val share = balance.hospital.healCostShare * (1.0 - costBonus).coerceAtLeast(0.0)
        var total = Cost.ZERO
        units.forEach { u ->
            val c = trainCost(u.type, u.tier, u.count)
            total += Cost(floorSafe(c.food * share), floorSafe(c.wood * share), floorSafe(c.steel * share))
        }
        return total
    }

    /** How much faster the hospital itself makes healing, 0.1 = 10 %. */
    fun hospitalSpeed(level: Int): Double = balance.hospital.healSpeedPerLevel * (level - 1).coerceAtLeast(0)

    /** Healing time: the same for every unit, the hospital itself and [healSpeedBonus] make it faster (E-125). */
    fun healTimeMs(units: List<TroopCount>, hospitalLevel: Int = 1, healSpeedBonus: Double = 0.0): Long {
        return durationMs(units.sumOf { it.count.toDouble() } * balance.hospital.healSecPerUnit, hospitalSpeed(hospitalLevel) + healSpeedBonus)
    }

    /**
     * Against zombies: which part of the lost units needs the hospital. The others are only lightly wounded and march on. Whoever is clearly
     * superior hardly pays anything, from `combat.fullWoundsFrom` losses on everybody lies in the hospital (E-126).
     */
    fun hospitalShare(lost: Int, sent: Int): Double = if (sent <= 0) 1.0 else min(1.0, lost.toDouble() / sent / balance.combat.fullWoundsFrom)

    /**
     * Player power: combat power of all own units except wounded, plus a fixed value per building,
     * research and hero level (concept section 11).
     */
    fun playerPower(troops: List<TroopCount>, buildingLevels: Int, researchLevels: Int, heroLevels: Int): Long {
        val r = balance.rankings
        return power(troops) + r.powerPerBuildingLevel * buildingLevels + r.powerPerResearchLevel * researchLevels +
            r.powerPerHeroLevel * heroLevels
    }

    /** Combat power of a troop list (base values without bonuses). */
    fun power(troops: List<TroopCount>): Long = floorSafe(troops.sumOf { unitStats(it.type, it.tier).power * it.count })

    /** Load of a troop list including load bonuses. */
    fun load(troops: List<TroopCount>, loadBonus: Double = 0.0): Long =
        value(troops.sumOf { unitStats(it.type, it.tier).load * it.count }, loadBonus)

    /** Speed of the slowest unit (largest value in s per tile). */
    fun slowestSecPerTile(troops: List<TroopCount>): Double = troops.filter { it.count > 0 }.maxOf { balance.units.getValue(it.type).secPerTile }

    // ---------------------------------------------------------------- Heroes

    /** Experience to level up from L to L+1. */
    fun heroXpForNext(level: Int): Long = with(balance.heroes) {
        floorSafe(lateGrowth(xpBase, xpGrowth, level, lateFrom, balance.late.yieldPerLevel))
    }

    /** Applies experience and returns the new level and remaining experience. At max level no more experience is gained. */
    fun applyHeroXp(level: Int, xp: Long, gained: Long): Pair<Int, Long> {
        val maxLevel = balance.heroes.maxLevel
        if (level >= maxLevel) return maxLevel to 0L
        var l = level
        var x = xp + gained
        while (l < maxLevel && x >= heroXpForNext(l)) {
            x -= heroXpForNext(l)
            l++
        }
        if (l >= maxLevel) x = 0
        return l to x
    }

    /** Experience a hero still needs to reach the last level. */
    fun heroXpToMax(level: Int, xp: Long): Long =
        if (level >= balance.heroes.maxLevel) 0 else (level until balance.heroes.maxLevel).sumOf { heroXpForNext(it) } - xp

    fun heroUnlockHq(hero: HeroId): Int = balance.heroes.heroes.getValue(hero).unlockHq

    // ---------------------------------------------------------------- Map

    fun distance(x1: Int, y1: Int, x2: Int, y2: Int): Double {
        val dx = (x1 - x2).toDouble()
        val dy = (y1 - y2).toDouble()
        return sqrt(dx * dx + dy * dy)
    }

    /** All tiles of each zone. Going through the whole map takes a moment, so it happens only once. */
    val zoneTiles: Map<Int, List<Pair<Int, Int>>> by lazy {
        val tiles = (0 until balance.map.width).flatMap { x -> (0 until balance.map.height).map { y -> x to y } }.groupBy { (x, y) -> zoneOf(x, y) }
        (1..3).associateWith { tiles[it].orEmpty() }
    }

    /** Zone by distance r from the center: 3 (core), 2 (middle), 1 (outer). */
    fun zoneOf(x: Int, y: Int): Int {
        val m = balance.map
        val r = distance(x, y, m.centerX, m.centerY)
        return when {
            r <= m.zone3MaxR -> 3
            r <= m.zone2MaxR -> 2
            else -> 1
        }
    }

    /** No relocation until this time after an attack on a player at [attackAt] (0 = never attacked). */
    fun relocationLockedUntil(attackAt: Long): Long =
        if (attackAt <= 0) 0 else attackAt + floorSafe(balance.relocation.lockAfterAttackMin * 60 * MS_PER_SEC)

    /** Longest way home after an emergency recall (E-98). */
    val emergencyReturnMs: Long get() = floorSafe(balance.marches.emergencyRecall.returnSec * MS_PER_SEC)

    /** The emergency recall is ready again at this time after its use at [usedAt] (0 = never used). */
    fun emergencyRecallReadyAt(usedAt: Long): Long = if (usedAt <= 0) 0 else usedAt + hoursMs(balance.marches.emergencyRecall.cooldownHours)

    /** Whether a march of this [kind] can be a lightning attack (E-165): against bases, gathering marches ([occupied] fields) and the boss. */
    fun blitzFits(kind: MarchKind, target: MapObjectKind, occupied: Boolean): Boolean = when (kind) {
        MarchKind.ATTACK -> target == MapObjectKind.BASE || target == MapObjectKind.FIELD || target == MapObjectKind.BOSS
        MarchKind.GATHER -> occupied
        else -> false
    }

    /** Longest way to the target of a lightning attack (E-165). */
    val blitzMs: Long get() = floorSafe(balance.marches.blitz.arriveSec * MS_PER_SEC)

    /** The lightning attack is ready again at this time after its use at [usedAt] (0 = never used). A shorter cooldown counts at once. */
    fun blitzReadyAt(usedAt: Long): Long = if (usedAt <= 0) 0 else usedAt + hoursMs(balance.marches.blitz.cooldownHours)

    /**
     * Whether the emergency recall brings this march home (E-98). Others rely on garrisons, reinforcements and rallies, so they
     * stay. On the way back everybody comes who is not home sooner anyway.
     */
    fun emergencyRecallable(kind: MarchKind, state: MarchState, arriveAt: Long, now: Long): Boolean = when (state) {
        MarchState.OUTBOUND, MarchState.GATHERING -> kind == MarchKind.ATTACK || kind == MarchKind.GATHER
        MarchState.RETURNING -> kind != MarchKind.SCOUT && arriveAt > now + emergencyReturnMs
        MarchState.STATIONED, MarchState.WAITING -> false
    }

    fun inBounds(x: Int, y: Int): Boolean = x in 0 until balance.map.width && y in 0 until balance.map.height

    /** Whether a field holds so little that it disappears when nobody uses it (E-119). */
    fun isRemnant(level: Int, res: Resource, amount: Long): Boolean = amount < fieldStock(level, res) * balance.spawn.remnantShare

    /** Travel time T = ⌈d · s / ((1 + B) · g)⌉ seconds as ms. */
    fun marchTimeMs(distance: Double, secPerTile: Double, marchSpeedBonus: Double = 0.0): Long =
        durationMs(distance * secPerTile, marchSpeedBonus)

    /** The way back is shorter than the way there (E-163). */
    fun homeTimeMs(distance: Double, secPerTile: Double, marchSpeedBonus: Double = 0.0): Long =
        durationMs(distance * secPerTile * balance.marches.returnTime, marchSpeedBonus)

    fun zombie(level: Int): MonsterStats = with(balance.zombies) {
        val s = laterGrowth(1.0, statGrowth, level, late.from, late.statGrowth)
        MonsterStats(floorSafe(laterGrowth(countBase, countGrowth, level, late.from, late.countGrowth)).toInt(), atkBase * s, defBase * s, hpBase * s)
    }

    fun zombieReward(level: Int): ZombieReward = with(balance.zombies) {
        val reward = laterGrowth(rewardBase, rewardGrowth, level, late.from, late.rewardGrowth)
        val fw = floorSafe(reward)
        ZombieReward(Cost(fw, fw, floorSafe(reward * steelShare)), floorSafe(laterGrowth(xpBase, xpGrowth, level, late.from, late.xpGrowth)))
    }

    /** Extra reward for the first win over a zombie level (E-65). */
    fun firstWinReward(level: Int): List<ItemCount> = balance.zombies.firstWin.firstOrNull { level <= it.maxLevel }?.items ?: emptyList()

    /** Loot for [share] of all the damage to the boss (E-124). [level]: highest zombie level anybody has beaten. */
    fun bossLoot(level: Int, share: Double): BossLoot {
        val group = zombieReward(level)
        val groups = balance.boss.lootGroups * share
        return BossLoot(group.value.scaled(groups), floorSafe(balance.boss.speedupMinutes * share), floorSafe(group.heroXp * groups))
    }

    /** Speed-ups worth [minutes], as few as possible, but none longer than an hour. */
    fun packSpeedups(minutes: Long): Map<ItemId, Int> = buildMap {
        var rest = minutes * 60
        val all = balance.items.speedups
        all.filterValues { it <= all.getValue(ItemId.SPEED_60M) }.entries.sortedByDescending { it.value }.forEach { (item, seconds) ->
            if (rest >= seconds) put(item, (rest / seconds).toInt())
            rest %= seconds
        }
    }

    fun nest(level: Int): MonsterStats = with(balance.nests) {
        val s = lateGrowth(1.0, statGrowth, level, late.from, late.statPerLevel)
        MonsterStats(floorSafe(lateGrowth(countBase, countGrowth, level, late.from, late.countPerLevel)).toInt(), atkBase * s, defBase * s, hpBase * s)
    }

    fun nestReward(level: Int): NestReward = with(balance.nests) {
        val fw = floorSafe(lateGrowth(rewardFoodWoodBase, rewardGrowth, level, late.from, late.rewardPerLevel))
        val st = floorSafe(lateGrowth(rewardSteelBase, rewardGrowth, level, late.from, late.rewardPerLevel))
        NestReward(Cost(fw, fw, st), speedupsPerLevel * level, speedupItem, floorSafe(lateGrowth(xpBase, xpGrowth, level, late.from, late.xpPerLevel)))
    }

    /**
     * Common loot of a nest (E-47): a full share for the strongest army sent and a part of one for every other army in
     * proportion to it, at most `potMaxShares` in total. A helper with a single soldier therefore changes nothing for anyone.
     */
    fun nestPot(level: Int, powers: List<Long>): Cost {
        val strongest = powers.maxOrNull()?.takeIf { it > 0 } ?: return nestReward(level).value
        return nestReward(level).value.scaled(min(powers.sumOf { it.toDouble() / strongest }, balance.nests.potMaxShares.toDouble()))
    }

    // ---------------------------------------------------------------- Outposts (E-55)

    /** `null` for a site that is no longer in the balance data. */
    fun outpostSite(id: Int): OutpostSite? = balance.outposts.sites.firstOrNull { it.id == id }

    fun outpostLevel(site: OutpostSite): OutpostLevel = balance.outposts.levels.getValue(site.level)

    /** The outpost whose territory covers the tile. [positions]: real position per site, it may differ from the planned one. */
    fun outpostSiteAt(x: Int, y: Int, positions: Map<Int, Pair<Int, Int>>): OutpostSite? = balance.outposts.sites.firstOrNull { s ->
        positions[s.id]?.let { (ox, oy) -> distance(x, y, ox, oy) <= outpostLevel(s).radius } ?: false
    }

    /** Nest level of the guards and of the next horde after [hordes] hordes beaten off. It stops at the limit of the outpost (E-94). */
    fun outpostThreat(site: OutpostSite, hordes: Int): Int =
        outpostLevel(site).let { min(it.threat + hordes, min(it.maxThreat, balance.outposts.maxThreat)) }

    // ---------------------------------------------------------------- Supply chests

    /** Chests of one resource, largest first. */
    private fun chestsOf(resource: Resource): List<Pair<ItemId, Long>> =
        balance.items.chests.filterValues { it.resource == resource }.map { it.key to it.value.amount }.sortedByDescending { it.second }

    /** Packs [total] into the fewest chests. What is smaller than the smallest chest is dropped. */
    fun packChests(total: Cost): Map<ItemId, Int> = buildMap {
        Resource.entries.forEach { r ->
            var rest = total[r]
            chestsOf(r).forEach { (item, amount) ->
                val n = rest / amount
                if (n > 0) put(item, n.toInt())
                rest -= n * amount
            }
        }
    }

    /** What [packChests] really hands out for [total]. */
    fun chestValue(total: Cost): Cost =
        packChests(total).entries.fold(Cost.ZERO) { sum, (item, n) -> balance.items.chests.getValue(item).let { sum + Cost.of(it.resource, it.amount * n) } }

    /** Supply of a resource field. */
    fun fieldStock(level: Int, resource: Resource): Long {
        val f = balance.fields
        val base = growth(f.stockBase, f.stockGrowth, level)
        return floorSafe(if (resource == Resource.STEEL) base * f.steelShare else base)
    }

    /** Gathering rate per hour of a march on a field, with gathering speed bonus and gameSpeed. */
    fun gatherRatePerHour(level: Int, resource: Resource, gatherSpeedBonus: Double = 0.0): Double {
        val f = balance.fields
        val base = (f.rateBase + f.ratePerLevel * (min(level, f.lateFrom) - 1)) * (1.0 + f.lateRatePerLevel * max(0, level - f.lateFrom))
        val r = if (resource == Resource.STEEL) base * f.steelShare else base
        return value(r, gatherSpeedBonus) * gameSpeed
    }

    /** Level the best own building of [producerOf] needs to gather on a field of [level], 0 = no requirement (E-49). */
    fun fieldNeedsProduction(level: Int): Int = balance.fields.minProductionLevel[level] ?: 0

    // ---------------------------------------------------------------- Timer helpers

    /** Each alliance help shortens by max(60 s ÷ g, 1 % of the original total duration). */
    fun helpReductionMs(totalMs: Long): Long {
        val a = balance.alliance
        return max(ceilSafe(a.helpMinSec * MS_PER_SEC / gameSpeed), floorSafe(totalMs * a.helpShare))
    }

    /** Effect of a speed-up (duration divided by g). */
    fun speedupMs(item: ItemId): Long = floorSafe(balance.items.speedups.getValue(item) * MS_PER_SEC / gameSpeed)

    /** Waiting time of a rally (divided by g). */
    fun rallyWaitMs(minutes: Int): Long = max(MS_PER_SEC, floorSafe(minutes * 60.0 * MS_PER_SEC / gameSpeed))

    /** Resources in a chest reward without a fixed amount, by HQ level when claimed. */
    fun dailyChestAmount(hqLevel: Int): Long = balance.daily.chestAmounts.first { hqLevel <= it.maxHq }.amount

    /** Hours → ms (protection and shield durations are not divided by gameSpeed). */
    fun hoursMs(hours: Double): Long = floorSafe(hours * MS_PER_HOUR)

    fun daysMs(days: Double): Long = floorSafe(days * MS_PER_DAY)

    /** Production bonus kind for a resource. */
    fun prodBonus(bonuses: Bonuses, r: Resource): Double = bonuses[BonusKind.prod(r)]
}
