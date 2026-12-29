package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rates
import bayern.kickner.ruinborn.shared.rules.Stock
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Economy values of a player at a point in time. [perHour] without gameSpeed (display), [rates] with it. */
data class Economy(
    val bonuses: Bonuses,
    val perHour: Map<Resource, Long>,
    val rates: Rates,
    val capacity: Long,
    val protectedAmount: Long,
)

/** Economy bonuses: research and alliance (heroes only affect their own march). */
fun Ctx.economyBonuses(research: Map<Tech, Int>, alliance: Bonuses = Bonuses.NONE): Bonuses =
    Bonuses.research(balance, research) + alliance

fun Ctx.economy(
    buildings: Map<Plot, BuildingRow>, research: Map<Tech, Int>, alliance: Bonuses = Bonuses.NONE,
): Economy {
    val bon = economyBonuses(research, alliance)
    val perHour = Resource.entries.associateWith { 0L }.toMutableMap()
    buildings.values.forEach { b ->
        val res = rules.producedResource(b.type) ?: return@forEach
        perHour[res] = perHour.getValue(res) + rules.productionPerHour(b.type, b.level, bon[BonusKind.prod(res)])
    }
    val g = rules.gameSpeed
    val rates = Rates(perHour.getValue(Resource.FOOD) * g, perHour.getValue(Resource.WOOD) * g, perHour.getValue(Resource.STEEL) * g)
    val cap = rules.storageCapacity(buildings.levelOf(BuildingType.WAREHOUSE), bon[BonusKind.STORAGE])
    return Economy(bon, perHour, rates, cap, rules.protectedAmount(cap))
}

fun Ctx.economyOf(pid: Long): Economy = economy(buildings(pid), researchLevels(pid), allianceBonuses(pid))

/**
 * Settles a player up to [now] (concept section 13, "player-owned timers"):
 * 1. all timers with end ≤ now in ascending order of end, ties by ID.
 * 2. for each timer materialize resources up to its end, apply the effect, delete the timer, check achievements.
 * 3. finally materialize resources up to now.
 */
fun Ctx.settle(pid: Long) {
    if (settled.add(pid).not()) return
    val p = playerOrNull(pid) ?: return
    var stock = p.stock
    var b = buildings(pid)
    var r = researchLevels(pid)
    val alliance = allianceBonuses(pid)

    fun advance(to: Long) {
        if (to <= stock.at) return
        val e = economy(b, r, alliance)
        stock = stock.materialize(to, e.rates, e.capacity)
    }

    val due = timers(pid).filter { it.endsAt <= now }
    due.forEach { t ->
        advance(t.endsAt)
        // Store the amounts so follow-up effects (e.g. rewards) build on the correct state.
        saveStock(pid, stock)
        applyTimer(pid, t)
        stock = player(pid).stock
        b = buildings(pid)
        r = researchLevels(pid)
    }
    advance(now)
    saveStock(pid, stock)
}

/** Effect of an expired timer. */
private fun Ctx.applyTimer(pid: Long, t: TimerRow) {
    val pl = t.payload
    deleteTimer(t.id)
    endHelpRequest(t)
    when (t.kind) {
        TimerKind.BUILD -> {
            setBuilding(pid, pl.plot!!, pl.type!!, pl.level!!)
            if (pl.type == BuildingType.HQ) onHqLevel(pid, pl.level, t.endsAt)
        }
        TimerKind.RESEARCH -> {
            setResearch(pid, pl.tech!!, pl.level!!)
            achievementEvent(pid, AchievementKind.RESEARCH_DONE, 1, t.endsAt)
        }
        TimerKind.TRAIN -> {
            changeTroops(pid, pl.unitType!!, pl.tier!!, pl.count!!, 0)
            // Upgraded units were trained long ago (E-129).
            if (pl.fromTier != null) return dirty(pid)
            val trained = player(pid).troopsTrained + pl.count
            PlayerT.update({ PlayerT.id eq pid }) { it[troopsTrained] = trained }
            achievementValue(pid, AchievementKind.UNITS_TRAINED, trained, t.endsAt)
        }
        TimerKind.HEAL -> pl.units.forEach { u -> changeTroops(pid, u.type, u.tier, u.count, -u.count) }
    }
    dirty(pid)
}

/** Consequences of a new HQ level: unlock heroes, end beginner protection if needed, gifts, achievements. */
fun Ctx.onHqLevel(pid: Long, level: Int, at: Long) {
    ensureHeroes(pid, level)
    if (level >= balance.protection.newbieEndsAtHq) {
        val p = player(pid)
        if (p.protectionUntil > at) PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = at }
    }
    // Straight into the inventory, the app only shows what is new (E-67).
    grantRewards(pid, rules.hqGift(level))
    achievementValue(pid, AchievementKind.HQ_LEVEL, level.toLong(), at)
    // The map shows the level and the end of the protection to everybody.
    changedObjects += listOfNotNull(baseOf(pid)?.id)
}

/** The player saw the gift window for all levels reached so far. */
fun Ctx.markHqGiftsSeen(pid: Long): Res<Unit> {
    settle(pid)
    PlayerT.update({ PlayerT.id eq pid }) { it[hqGiftSeen] = hqOf(pid) }
    dirty(pid)
    return OK
}

/** Creates all heroes whose unlock HQ level has been reached. */
fun Ctx.ensureHeroes(pid: Long, hqLevel: Int) {
    val have = heroes(pid).map { it.hero }.toSet()
    HeroId.entries.filter { it !in have && rules.heroUnlockHq(it) <= hqLevel }.forEach { insertHero(pid, it) }
}
