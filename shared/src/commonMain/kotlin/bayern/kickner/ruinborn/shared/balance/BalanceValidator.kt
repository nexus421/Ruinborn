package bayern.kickner.ruinborn.shared.balance

import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.math.hypot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Reading and writing `balance.json`. Unknown keys are an error so typos get noticed. */
object BalanceCodec {
    private val json = Json {
        ignoreUnknownKeys = false
        prettyPrint = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val lenient = Json(json) { ignoreUnknownKeys = true }

    fun decode(text: String): Balance = json.decodeFromString(Balance.serializer(), text)

    /** For the client: newer servers may send additional keys. */
    fun decodeLenient(text: String): Balance = lenient.decodeFromString(Balance.serializer(), text)
    fun encode(balance: Balance): String = json.encodeToString(Balance.serializer(), balance)

    /**
     * Puts the admin's own values ([text], may be empty) over the default ones and validates the result (E-59). Returns either
     * the balance or all errors found.
     */
    fun load(text: String): Pair<Balance?, List<String>> {
        val balance = runCatching {
            val own = json.parseToJsonElement(text.ifBlank { "{}" }).jsonObject
            json.decodeFromJsonElement(Balance.serializer(), json.parseToJsonElement(DefaultBalance.JSON).jsonObject.patchedWith(own))
        }.getOrElse { return null to listOf("balance.json unlesbar: ${it.message}") }
        val problems = balance.validate()
        return (if (problems.isEmpty()) balance.withScouts() else null) to problems
    }

    val default: Balance by lazy { decode(DefaultBalance.JSON).withScouts() }

    /** Scouts are twice as fast as vehicles, whatever a file says about them (E-164). */
    private fun Balance.withScouts(): Balance = copy(scouting = scouting.copy(secPerTile = units.getValue(UnitType.VEHICLE).secPerTile / 2))

    /** JSON Merge Patch (RFC 7386): objects are merged, everything else is replaced, `null` removes an entry. */
    private fun JsonObject.patchedWith(own: JsonObject): JsonObject = JsonObject(
        (keys + own.keys).filter { own[it] !is JsonNull }.associateWith { key ->
            val old = this[key]
            val new = own[key]
            if (old is JsonObject && new is JsonObject) old.patchedWith(new) else new ?: old!!
        },
    )
}

/**
 * Validates the balance completely: all maps contain every key, values are positive (0 only where
 * the game allows it, e.g. nest count in zone 1). Returns all problems as a list.
 */
fun Balance.validate(): List<String> {
    val p = mutableListOf<String>()
    fun pos(name: String, v: Double) { if (v.isNaN() || v <= 0.0) p += "$name muss > 0 sein (ist $v)" }
    fun pos(name: String, v: Long) { if (v <= 0L) p += "$name muss > 0 sein (ist $v)" }
    fun pos(name: String, v: Int) { if (v <= 0) p += "$name muss > 0 sein (ist $v)" }
    fun nonNeg(name: String, v: Double) { if (v.isNaN() || v < 0.0) p += "$name muss ≥ 0 sein (ist $v)" }
    fun share(name: String, v: Double) { if (v.isNaN() || v < 0.0 || v > 1.0) p += "$name muss zwischen 0 und 1 liegen (ist $v)" }
    fun cost(name: String, l: List<Long>) {
        if (l.size != 3) p += "$name braucht genau 3 Werte [N, H, S]" else l.forEachIndexed { i, v -> if (v < 0) p += "$name[$i] negativ" }
    }
    fun <K> complete(name: String, keys: Set<K>, all: Collection<K>) {
        val missing = all.filterNot { it in keys }
        if (missing.isNotEmpty()) p += "$name: fehlende Schlüssel $missing"
    }
    fun need(name: String, v: Any?) { if (v == null) p += "$name fehlt" }

    pos("version", version)

    // start
    start.buildings.forEach { (plot, lvl) -> pos("start.buildings.$plot", lvl) }
    if (Plot.HQ !in start.buildings) p += "start.buildings.HQ fehlt"
    start.resourceBuildings.forEach { (plot, t) ->
        if (plot.isResourcePlot.not() || t.isResource.not()) p += "start.resourceBuildings.$plot=$t ungültig"
    }
    nonNeg("start.food", start.food.toDouble()); nonNeg("start.wood", start.wood.toDouble()); nonNeg("start.steel", start.steel.toDouble())
    start.items.forEach { (item, n) -> pos("start.items.$item", n) }
    start.troops.forEach { t ->
        pos("start.troops.${t.type}.count", t.count)
        if (t.tier !in 1..tiers.maxTier) p += "start.troops.${t.type}.tier muss zwischen 1 und ${tiers.maxTier} liegen (ist ${t.tier})"
    }
    if (start.heroes.isEmpty()) p += "start.heroes darf nicht leer sein"
    if (start.spawnZone !in 1..3) p += "start.spawnZone muss 1 bis 3 sein"
    nonNeg("start.minBaseDistance", start.minBaseDistance)

    // buildings
    complete("buildings", buildings.keys, BuildingType.entries)
    buildings.forEach { (t, b) ->
        cost("buildings.$t.baseCost", b.baseCost)
        pos("buildings.$t.baseTimeSec", b.baseTimeSec); pos("buildings.$t.costGrowth", b.costGrowth)
        pos("buildings.$t.timeGrowth", b.timeGrowth); pos("buildings.$t.maxLevel", b.maxLevel); pos("buildings.$t.unlockHq", b.unlockHq)
        when (t) {
            BuildingType.FARM, BuildingType.SAWMILL, BuildingType.STEEL_MILL -> {
                need("buildings.$t.prodPerHour", b.prodPerHour); need("buildings.$t.prodGrowth", b.prodGrowth)
            }
            BuildingType.WAREHOUSE -> {
                need("buildings.$t.capacityBase", b.capacityBase); need("buildings.$t.capacityGrowth", b.capacityGrowth)
                need("buildings.$t.protectedShare", b.protectedShare)
                b.protectedShare?.let { share("buildings.$t.protectedShare", it) }
            }
            BuildingType.HOSPITAL -> {
                need("buildings.$t.capacityBase", b.capacityBase); need("buildings.$t.capacityGrowth", b.capacityGrowth)
            }
            BuildingType.WALL -> need("buildings.$t.defensePerLevel", b.defensePerLevel)
            BuildingType.BARRACKS, BuildingType.FACTORY, BuildingType.RANGE -> {
                need("buildings.$t.orderBase", b.orderBase); need("buildings.$t.orderPerLevel", b.orderPerLevel)
            }
            BuildingType.RALLY_POINT -> {
                need("buildings.$t.marchBase", b.marchBase); need("buildings.$t.marchPerLevel", b.marchPerLevel)
            }
            BuildingType.ALLIANCE_CENTER -> {
                need("buildings.$t.helpBase", b.helpBase); need("buildings.$t.helpLevelDivisor", b.helpLevelDivisor)
                need("buildings.$t.reinforceBase", b.reinforceBase); need("buildings.$t.reinforcePerLevel", b.reinforcePerLevel)
                b.helpLevelDivisor?.let { pos("buildings.$t.helpLevelDivisor", it) }
            }
            BuildingType.LAB -> {
                need("buildings.$t.labPerResearchLevel", b.labPerResearchLevel); need("buildings.$t.labOffset", b.labOffset)
            }
            BuildingType.HQ -> {}
        }
        listOfNotNull(b.prodPerHour, b.prodGrowth, b.capacityBase, b.capacityGrowth, b.defensePerLevel).forEach { pos("buildings.$t.effekt", it) }
        listOfNotNull(b.orderBase, b.orderPerLevel, b.marchBase, b.marchPerLevel, b.helpBase, b.reinforceBase, b.reinforcePerLevel, b.labPerResearchLevel)
            .forEach { pos("buildings.$t.effekt", it) }
        // The offset may be negative, but the first research level needs a laboratory.
        b.labOffset?.let { pos("buildings.$t.labPerResearchLevel + labOffset", (b.labPerResearchLevel ?: 0) + it) }
    }
    complete("resourcePlots", resourcePlots.keys, Plot.entries.filter { it.isResourcePlot })
    resourcePlots.forEach { (plot, hq) -> pos("resourcePlots.$plot", hq); if (plot.isResourcePlot.not()) p += "resourcePlots.$plot ist kein Ressourcenplatz" }

    pos("hqMaxGap", hqMaxGap)
    // The HQ must be able to reach its last level (E-46).
    buildings[BuildingType.HQ]?.maxLevel?.let { hqMax ->
        Plot.entries.mapNotNull { it.fixedType }.filter { it != BuildingType.HQ && (buildings[it]?.unlockHq ?: 0) < hqMax }.forEach { t ->
            val need = if (t == BuildingType.WALL) hqMax - 1 else hqMax - hqMaxGap
            if ((buildings[t]?.maxLevel ?: 0) < need) p += "buildings.$t.maxLevel muss mindestens $need sein, sonst bleibt das HQ stecken"
        }
    }
    with(late) {
        pos("late.costPerLevel", costPerLevel); pos("late.timePerLevel", timePerLevel); pos("late.yieldPerLevel", yieldPerLevel)
        share("late.bonusShare", bonusShare)
    }
    buildings.forEach { (t, b) -> pos("buildings.$t.lateFrom", b.lateFrom) }
    pos("research.lateFrom", research.lateFrom); pos("heroes.lateFrom", heroes.lateFrom)
    // Without this a player could get stuck: the next level would cost more than the warehouse holds. Needs valid buildings.
    if (p.isEmpty()) {
        val rules = Rules(this)
        buildings.forEach { (t, b) ->
            val stuck = (1 until b.maxLevel).firstOrNull { l ->
                val cost = rules.buildingCost(t, l + 1)
                Resource.entries.any { cost[it] > rules.storageCapacity(minOf(l, buildings.getValue(BuildingType.WAREHOUSE).maxLevel)) }
            }
            if (stuck != null) p += "buildings.$t Stufe ${stuck + 1} passt nicht in ein Lagerhaus der Stufe $stuck"
        }
    }

    timers.extraBuildQueueHq.forEach { pos("timers.extraBuildQueueHq", it) }
    pos("timers.buildQueues", timers.buildQueues); share("timers.cancelRefundShare", timers.cancelRefundShare)

    // research
    cost("research.baseCost", research.baseCost)
    pos("research.costGrowth", research.costGrowth); pos("research.baseTimeSec", research.baseTimeSec)
    pos("research.timeGrowth", research.timeGrowth); pos("research.maxLevel", research.maxLevel); pos("research.unlockHq", research.unlockHq)
    complete("research.techs", research.techs.keys, Tech.entries)
    research.techs.forEach { (t, eff) -> if (eff.isEmpty()) p += "research.techs.$t ohne Effekt"; eff.forEach { (k, v) -> pos("research.techs.$t.$k", v) } }

    // units, tiers, hospital
    complete("units", units.keys, UnitType.entries)
    units.forEach { (t, u) ->
        pos("units.$t.atk", u.atk); pos("units.$t.def", u.def); pos("units.$t.hp", u.hp); pos("units.$t.load", u.load)
        pos("units.$t.secPerTile", u.secPerTile); pos("units.$t.trainSec", u.trainSec); cost("units.$t.cost", u.cost)
    }
    pos("tiers.maxTier", tiers.maxTier); pos("tiers.statGrowth", tiers.statGrowth); pos("tiers.loadGrowth", tiers.loadGrowth)
    pos("tiers.trainGrowth", tiers.trainGrowth)
    if (tiers.unlockLevels.size != tiers.maxTier) p += "tiers.unlockLevels braucht ${tiers.maxTier} Einträge"
    tiers.unlockLevels.forEachIndexed { i, v -> pos("tiers.unlockLevels[$i]", v) }
    share("hospital.healCostShare", hospital.healCostShare); pos("hospital.healSecPerUnit", hospital.healSecPerUnit)
    nonNeg("hospital.healSpeedPerLevel", hospital.healSpeedPerLevel)

    // heroes
    pos("heroes.maxLevel", heroes.maxLevel); pos("heroes.xpBase", heroes.xpBase); pos("heroes.xpGrowth", heroes.xpGrowth)
    pos("heroes.pvpXpFactor", heroes.pvpXpFactor)
    complete("heroes.heroes", heroes.heroes.keys, HeroId.entries)
    heroes.heroes.forEach { (h, hb) -> pos("heroes.$h.unlockHq", hb.unlockHq); hb.bonusPerLevel.forEach { (k, v) -> pos("heroes.$h.$k", v) } }

    // map
    pos("map.width", map.width); pos("map.height", map.height); pos("map.zone3MaxR", map.zone3MaxR); pos("map.zone2MaxR", map.zone2MaxR)
    if (map.zone3MaxR >= map.zone2MaxR) p += "map.zone3MaxR muss kleiner als map.zone2MaxR sein"
    if (map.centerX !in 0 until map.width || map.centerY !in 0 until map.height) p += "map.center außerhalb der Karte"

    // zombies, nests, fields
    with(zombies) {
        pos("zombies.minLevel", minLevel); if (maxLevel < minLevel) p += "zombies.maxLevel < minLevel"
        listOf(countBase, countGrowth, atkBase, defBase, hpBase, statGrowth, rewardBase, rewardGrowth, xpBase, xpGrowth).forEach { pos("zombies.wert", it) }
        share("zombies.steelShare", steelShare); share("zombies.luckyChance", luckyChance)
        if (luckyFactor < 1.0) p += "zombies.luckyFactor muss ≥ 1 sein"
    }
    with(nests) {
        pos("nests.minLevel", minLevel); if (maxLevel < minLevel) p += "nests.maxLevel < minLevel"
        listOf(countBase, countGrowth, atkBase, defBase, hpBase, statGrowth, rewardFoodWoodBase, rewardSteelBase, rewardGrowth, xpBase, xpGrowth)
            .forEach { pos("nests.wert", it) }
        pos("nests.speedupsPerLevel", speedupsPerLevel); pos("nests.potMaxShares", potMaxShares)
    }
    (zombies.drops + nests.drops).forEach { share("drops.${it.item}.chance", it.chance); pos("drops.${it.item}.minHq", it.minHq) }
    fun items(name: String, list: List<ItemCount>) {
        if (list.isEmpty()) p += "$name ohne Items"
        list.forEach { pos("$name.${it.item}.count", it.count) }
    }
    fun ascending(name: String, limits: List<Int>, last: Int) {
        limits.forEach { pos(name, it) }
        if (limits != limits.sorted().distinct() || (limits.lastOrNull() ?: 0) < last) p += "$name muss aufsteigend sein und bis Stufe $last reichen"
    }
    ascending("zombies.firstWin.maxLevel", zombies.firstWin.map { it.maxLevel }, zombies.maxLevel)
    zombies.firstWin.forEach { items("zombies.firstWin.${it.maxLevel}", it.items) }
    zombies.late.let { l ->
        pos("zombies.late.from", l.from)
        if (listOf(l.countGrowth, l.statGrowth, l.rewardGrowth, l.xpGrowth).any { it < 1.0 }) p += "zombies.late: Wachstum muss mindestens 1 sein"
    }
    nests.late.let { l ->
        pos("nests.late.from", l.from)
        listOf(l.countPerLevel, l.statPerLevel, l.rewardPerLevel, l.xpPerLevel).forEach { nonNeg("nests.late.wert", it) }
    }
    with(fields) {
        pos("fields.lateFrom", lateFrom); nonNeg("fields.lateRatePerLevel", lateRatePerLevel)
        minProductionLevel.forEach { (level, need) ->
            if (need !in 1..BuildingType.RESOURCE_TYPES.minOf { buildings[it]?.maxLevel ?: 0 }) p += "fields.minProductionLevel.$level ist nicht erreichbar"
        }
        pos("fields.minLevel", minLevel); if (maxLevel < minLevel) p += "fields.maxLevel < minLevel"
        pos("fields.stockBase", stockBase); pos("fields.stockGrowth", stockGrowth); share("fields.steelShare", steelShare)
        pos("fields.steelShare", steelShare); pos("fields.rateBase", rateBase); nonNeg("fields.ratePerLevel", ratePerLevel)
    }

    // spawn
    pos("spawn.intervalSec", spawn.intervalSec); share("spawn.nightlyMoveShare", spawn.nightlyMoveShare)
    share("spawn.remnantShare", spawn.remnantShare)
    if (spawn.nestEveryHours !in 1..24 || 24 % spawn.nestEveryHours != 0) p += "spawn.nestEveryHours muss 24 ohne Rest teilen (ist ${spawn.nestEveryHours})"
    complete("spawn.zones", spawn.zones.map { it.zone }.toSet(), listOf(1, 2, 3))
    spawn.zones.forEach { z ->
        fun range(name: String, r: SpawnRange, min: Int, max: Int) {
            if (r.count < 0) p += "spawn.zone${z.zone}.$name.count negativ"
            if (r.count > 0 && (r.minLevel < min || r.maxLevel > max || r.minLevel > r.maxLevel)) p += "spawn.zone${z.zone}.$name Stufenbereich ungültig"
            if (r.count in 1..(r.maxLevel - r.minLevel)) p += "spawn.zone${z.zone}.$name.count ist kleiner als die Zahl der Stufen"
        }
        range("zombies", z.zombies, zombies.minLevel, zombies.maxLevel)
        range("nests", z.nests, nests.minLevel, nests.maxLevel)
        range("fields", z.fields, fields.minLevel, fields.maxLevel)
    }
    with(boss) {
        if (daysPerWeek !in 0..7) p += "boss.daysPerWeek muss zwischen 0 und 7 liegen"
        if (fromHour !in 0..23 || toHour !in fromHour..23) p += "boss.fromHour und boss.toHour ungültig"
        pos("boss.durationMin", durationMin); pos("boss.activeDays", activeDays)
        if (zone !in 1..3) p += "boss.zone gibt es nicht"
        pos("boss.minShare", minShare); if (maxShare < minShare) p += "boss.maxShare < minShare"
        nonNeg("boss.lootGroups", lootGroups); nonNeg("boss.speedupMinutes", speedupMinutes.toDouble()); items("boss.lastHit", lastHit)
        trophy.forEach { (kind, v) -> pos("boss.trophy.$kind", v) }
        share("boss.trophyMinShare", trophyMinShare)
    }
    complete("relocation.minHqByZone", relocation.minHqByZone.keys, listOf(1, 2, 3))
    relocation.minHqByZone.forEach { (zone, hq) -> pos("relocation.minHqByZone.$zone", hq) }

    nonNeg("relocation.lockAfterAttackMin", relocation.lockAfterAttackMin)

    pos("marches.maxScouts", marches.maxScouts); pos("marches.minUnits", marches.minUnits)
    pos("marches.returnTime", marches.returnTime); share("marches.returnTime", marches.returnTime)
    marches.emergencyRecall.let {
        pos("marches.emergencyRecall.unlockHq", it.unlockHq)
        nonNeg("marches.emergencyRecall.cooldownHours", it.cooldownHours)
        pos("marches.emergencyRecall.returnSec", it.returnSec)
    }
    marches.blitz.let {
        pos("marches.blitz.unlockHq", it.unlockHq)
        nonNeg("marches.blitz.cooldownHours", it.cooldownHours)
        pos("marches.blitz.arriveSec", it.arriveSec)
    }

    // combat
    pos("combat.maxRounds", combat.maxRounds); pos("combat.counterMultiplier", combat.counterMultiplier)
    pos("combat.defenseConstant", combat.defenseConstant)
    // With more luck than this the weaker army would often win (E-63).
    if (combat.luck.isNaN() || combat.luck !in 0.0..0.5) p += "combat.luck muss zwischen 0 und 0,5 liegen (ist ${combat.luck})"
    pos("combat.fullWoundsFrom", combat.fullWoundsFrom); share("combat.fullWoundsFrom", combat.fullWoundsFrom)
    share("combat.rating.hopelessKillShare", combat.rating.hopelessKillShare)
    share("combat.rating.superiorLossShare", combat.rating.superiorLossShare)
    complete("combat.counters", combat.counters.keys, UnitType.entries)
    if (combat.hospitalOrder.toSet() != UnitType.entries.toSet()) p += "combat.hospitalOrder muss jeden Truppentyp genau einmal enthalten"

    pos("scouting.foodCost", scouting.foodCost); pos("scouting.secPerTile", scouting.secPerTile)

    with(protection) {
        pos("protection.newbieHours", newbieHours); pos("protection.newbieEndsAtHq", newbieEndsAtHq)
        pos("protection.recoveryLosses", recoveryLosses); pos("protection.recoveryWindowHours", recoveryWindowHours)
        pos("protection.recoveryShieldHours", recoveryShieldHours); share("protection.recoveryMinLoss", recoveryMinLoss)
        pos("protection.inactivityDays", inactivityDays)
        pos("protection.offlineShieldDays", offlineShieldDays); pos("protection.deleteAfterDays", deleteAfterDays)
        if (offlineShieldDays < inactivityDays) p += "protection.offlineShieldDays < inactivityDays"
        if (deleteAfterDays < offlineShieldDays) p += "protection.deleteAfterDays < offlineShieldDays"
        pos("protection.levelGap.openFromHq", levelGap.openFromHq); pos("protection.levelGap.maxAbove", levelGap.maxAbove)
    }

    with(alliance) {
        listOf(baseMembers, foundMinHq, joinMinHq, nameMinLength, nameMaxLength, tagLength, descriptionMaxLength, helpsWithoutCenter)
            .forEach { pos("alliance.wert", it) }
        listOf(requestExpiryDays, joinBlockHours, leaderInactiveDays, helpMinSec, helpShare).forEach { pos("alliance.wert", it) }
        if (nameMinLength > nameMaxLength) p += "alliance.nameMinLength > nameMaxLength"
    }
    if (rally.waitMinutes.isEmpty()) p += "rally.waitMinutes leer"
    rally.waitMinutes.forEach { pos("rally.waitMinutes", it) }
    pos("rally.maxJoiners", rally.maxJoiners)
    pos("gifts.foodWoodPerLevel", gifts.foodWoodPerLevel); pos("gifts.itemCount", gifts.itemCount); pos("gifts.expiryDays", gifts.expiryDays)

    // items
    complete("items.speedups", items.speedups.keys, ItemId.entries.filter { it.isSpeedup })
    complete("items.chests", items.chests.keys, ItemId.entries.filter { it.isChest })
    complete("items.shields", items.shields.keys, ItemId.entries.filter { it.isShield })
    complete("items.heroBooks", items.heroBooks.keys, ItemId.entries.filter { it.isHeroBook })
    items.speedups.forEach { (k, v) -> pos("items.speedups.$k", v) }
    items.chests.forEach { (k, v) -> pos("items.chests.$k", v.amount) }
    complete("items.chests", items.chests.values.map { it.resource }.toSet(), Resource.entries)
    items.shields.forEach { (k, v) -> pos("items.shields.$k", v) }
    items.heroBooks.forEach { (k, v) -> pos("items.heroBooks.$k", v) }

    // daily
    complete("daily.tasks", daily.tasks.keys, DailyTask.entries)
    daily.tasks.forEach { (k, v) -> pos("daily.tasks.$k.target", v.target); if (v.rewards.isEmpty()) p += "daily.tasks.$k ohne Belohnung" }
    daily.tasks[DailyTask.BONUS]?.let { if (it.target > DailyTask.entries.size - 1) p += "daily.tasks.BONUS.target zu groß" }
    daily.chestAmounts.forEach { pos("daily.chestAmounts.maxHq", it.maxHq); pos("daily.chestAmounts.${it.maxHq}", it.amount) }
    if (daily.chestAmounts.isEmpty() || daily.chestAmounts.maxOf { it.maxHq } < (buildings[BuildingType.HQ]?.maxLevel ?: 0)) {
        p += "daily.chestAmounts muss alle HQ-Stufen abdecken"
    }

    // achievements
    complete("achievements", achievements.map { it.id }.toSet(), AchievementId.entries)
    if (achievements.map { it.id }.toSet().size != achievements.size) p += "achievements enthält doppelte IDs"
    achievements.forEach { a ->
        pos("achievements.${a.id}.target", a.target)
        // The gift of an HQ level is in `hqGifts` (E-67).
        if (a.rewards.isEmpty() && a.kind != AchievementKind.HQ_LEVEL) p += "achievements.${a.id} ohne Belohnung"
    }

    // HQ gifts
    ascending("hqGifts.byLevel.maxHq", hqGifts.byLevel.map { it.maxHq }, buildings[BuildingType.HQ]?.maxLevel ?: 0)
    hqGifts.byLevel.forEach { pos("hqGifts.byLevel.${it.maxHq}.chestAmount", it.chestAmount); items("hqGifts.byLevel.${it.maxHq}", it.items) }
    hqGifts.milestones.forEach { (level, rewards) ->
        pos("hqGifts.milestones", level)
        if (rewards.isEmpty()) p += "hqGifts.milestones.$level ohne Belohnung"
    }

    // rewards
    (daily.tasks.values.flatMap { it.rewards } + achievements.flatMap { it.rewards } + hqGifts.milestones.values.flatten()).forEach { r ->
        val kinds = listOfNotNull(r.item, r.chest, r.cosmetic).size
        if (kinds != 1) p += "Belohnung $r muss genau eines von item, chest, cosmetic haben"
        r.chestAmount?.let { pos("Belohnung.chestAmount", it) }
        if (r.chestAmount != null && r.chest == null) p += "Belohnung $r: chestAmount ohne chest"
        pos("Belohnung.count", r.count)
    }

    // fairness package (E-36 to E-42)
    yearStart.forEach { pos("yearStart.${it.item}.count", it.count) }
    pos("allianceTech.donationsPerDay", allianceTech.donationsPerDay)
    complete("allianceTech.categories", allianceTech.categories.keys, AllianceTech.entries)
    allianceTech.categories.forEach { (k, c) ->
        pos("allianceTech.$k.maxLevel", c.maxLevel)
        if (c.donationsPerLevel.size != c.maxLevel) p += "allianceTech.$k.donationsPerLevel braucht ${c.maxLevel} Werte"
        c.donationsPerLevel.forEach { pos("allianceTech.$k.donationsPerLevel", it) }
        cost("allianceTech.$k.cost", c.cost)
        if (c.cost.sum() <= 0L) p += "allianceTech.$k.cost darf nicht 0 sein"
        pos("allianceTech.$k.costGrowth", c.costGrowth)
        c.bonusPerLevel.forEach { (b, v) -> pos("allianceTech.$k.$b", v) }
        if (c.membersPerLevel < 0) p += "allianceTech.$k.membersPerLevel negativ"
    }
    with(badges) {
        listOf(perHelp, perRally, perReinforcement, perDonation, combatPerDay, helpPerDay).forEach { pos("badges.wert", it) }
        share("badges.minPowerShare", minPowerShare)
    }
    if (shop.map { it.item }.toSet().size != shop.size) p += "shop enthält doppelte Items"
    shop.forEach { o -> pos("shop.${o.item}.price", o.price); o.weeklyLimit?.let { pos("shop.${o.item}.weeklyLimit", it) } }

    with(outposts) {
        val fullRally = 1 + rally.maxJoiners
        if (maxGarrison < fullRally) p += "outposts.maxGarrison muss mindestens $fullRally sein, sonst passt ein siegreicher Sammelangriff nicht hinein (ist $maxGarrison)"
        pos("outposts.maxPerAlliance", maxPerAlliance); pos("outposts.retakeHours", retakeHours)
        levels.forEach { (l, v) ->
            pos("outposts.levels.$l.radius", v.radius); nonNeg("outposts.levels.$l.gatherBonus", v.gatherBonus)
            nonNeg("outposts.levels.$l.defenseBonus", v.defenseBonus)
            if (v.threat !in nests.minLevel..maxThreat) p += "outposts.levels.$l.threat muss zwischen ${nests.minLevel} und $maxThreat liegen (ist ${v.threat})"
            if (v.maxThreat < v.threat) p += "outposts.levels.$l.maxThreat darf nicht kleiner als threat (${v.threat}) sein (ist ${v.maxThreat})"
        }
        if (battleStartHour !in 0..23 || battleHours < 1 || battleStartHour + battleHours > 24) p += "outposts: Kampfzeit muss innerhalb eines Tages liegen"
        if (hordeDay !in 1..7) p += "outposts.hordeDay muss zwischen 1 und 7 liegen (ist $hordeDay)"
        if (hordeHour !in 0..23) p += "outposts.hordeHour muss zwischen 0 und 23 liegen (ist $hordeHour)"
        if (sites.map { it.id }.toSet().size != sites.size) p += "outposts.sites enthält eine Id doppelt"
        sites.forEach { s ->
            if (s.id < 1) p += "outposts.sites.${s.name}: Id muss > 0 sein"
            if (s.level !in levels) p += "outposts.sites.${s.name}: Stufe ${s.level} ist nicht definiert"
            if (s.x !in 0 until map.width || s.y !in 0 until map.height) p += "outposts.sites.${s.name} liegt außerhalb der Karte"
            s.bonus.forEach { (k, v) ->
                pos("outposts.sites.${s.name}.bonus.$k", v)
                if (k.isCombat) p += "outposts.sites.${s.name}.bonus.$k: Kampfboni sind bei Außenposten nicht erlaubt"
            }
            sites.filter { it.id > s.id }.forEach { o ->
                val reach = (levels[s.level]?.radius ?: 0.0) + (levels[o.level]?.radius ?: 0.0)
                if (hypot((s.x - o.x).toDouble(), (s.y - o.y).toDouble()) <= reach) p += "outposts: Gebiet von ${s.name} überlappt mit ${o.name}"
            }
        }
    }

    if (cosmetics.defaultSkin.isSkin.not()) p += "cosmetics.defaultSkin ist kein Skin"
    if (cosmetics.defaultFrame.isSkin) p += "cosmetics.defaultFrame ist kein Rahmen"
    pos("chat.maxLength", chat.maxLength); pos("chat.minIntervalMs", chat.minIntervalMs); pos("chat.historyDays", chat.historyDays)
    pos("chat.pageSize", chat.pageSize)
    pos("reports.retentionDays", reports.retentionDays); pos("reports.pageSize", reports.pageSize)
    pos("rankings.topN", rankings.topN)
    listOf(rankings.powerPerBuildingLevel, rankings.powerPerResearchLevel, rankings.powerPerHeroLevel).forEach { nonNeg("rankings.wert", it.toDouble()) }
    p += siege.problems(buildings[BuildingType.HQ]?.maxLevel ?: 0)

    return p
}
