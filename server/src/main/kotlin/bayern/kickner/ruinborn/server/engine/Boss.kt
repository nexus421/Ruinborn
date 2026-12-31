package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.BossT
import bayern.kickner.ruinborn.server.db.BossTrophyT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.combat.CombatStack
import bayern.kickner.ruinborn.shared.combat.distributeByShare
import bayern.kickner.ruinborn.shared.combat.distributeCost
import bayern.kickner.ruinborn.shared.combat.fightingValue
import bayern.kickner.ruinborn.shared.combat.mirrorOf
import bayern.kickner.ruinborn.shared.combat.strongestArmy
import bayern.kickner.ruinborn.shared.combat.troopStacks
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.BossResult
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.normalized
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_SEC
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

/*
 * The boss on the map (concept section 6, E-124). The daily reset announces it, one event lets it appear, another one takes it away. What is
 * left of it stands in the map object, everything that never changes in the table `boss`.
 */

/** [objectId] is empty before the boss appears, and so is its strength. */
data class BossRow(
    val startsAt: Long, val endsAt: Long, val x: Int, val y: Int, val objectId: Long?, val units: Int, val atk: Double, val def: Double, val hp: Double,
    val power: Long, val rewardLevel: Int,
)

fun currentBoss(): BossRow? = BossT.selectAll().firstOrNull()?.let {
    BossRow(
        it[BossT.startsAt], it[BossT.endsAt], it[BossT.x], it[BossT.y], it[BossT.objectId], it[BossT.units], it[BossT.atk], it[BossT.def], it[BossT.hp],
        it[BossT.power], it[BossT.rewardLevel],
    )
}

fun bossDto(b: BossRow): BossDto = BossDto(
    b.startsAt, b.endsAt, b.x, b.y, b.objectId, b.objectId?.let { mapObject(it) }?.amount?.toInt() ?: 0, b.units, b.atk, b.def, b.hp, b.power, b.rewardLevel,
)

/** Whether [target] is the boss and will be gone at [arriveAt]. Whoever arrives in its last millisecond is too late as well. */
fun bossGoneAt(target: MapObjectRow, arriveAt: Long): Boolean =
    target.kind == MapObjectKind.BOSS && arriveAt >= (currentBoss()?.endsAt ?: 0)

/** The boss is a matter for alliances. One player alone is enough for one (E-128). */
fun Ctx.bossProblem(pid: Long): ResultFailure? =
    if (allianceIdOf(pid) == null) fail(ErrorCode.NOT_IN_ALLIANCE, "Den Boss kann nur angreifen, wer in einer Allianz ist.") else null

// ---------------------------------------------------------------- Time and place

/** At the daily reset: decides whether and when the boss comes today, and tells everybody. */
fun Ctx.planBoss() {
    removeBoss()
    val today = LocalDate.parse(dayKey())
    if (today.dayOfWeek.value !in bossDays(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))) return
    val cfg = balance.boss
    val time = LocalTime.of(cfg.fromHour, 0).plusMinutes(random.nextLong((cfg.toHour - cfg.fromHour) * 60L + 1))
    val start = GameTime.nextOccurrence(now, config.zone, time)
    val (bx, by) = bossTile() ?: return
    BossT.insert {
        it[startsAt] = start
        it[endsAt] = start + bossDurationMs
        it[x] = bx
        it[y] = by
        it[objectId] = null
        it[units] = 0
        it[atk] = 0.0
        it[def] = 0.0
        it[hp] = 0.0
        it[power] = 0
        it[rewardLevel] = 1
    }
    schedule(EventType.BOSS_START, start)
}

private val Ctx.bossDurationMs: Long get() = balance.boss.durationMin * 60 * MS_PER_SEC

/** The days of the week that begins on [monday], 1 = Monday. Rolled once per week and kept on the server, nobody can look them up. */
internal fun Ctx.bossDays(monday: LocalDate): Set<Int> {
    val stored = ServerMetaT.selectAll().where { ServerMetaT.key eq BOSS_WEEK_KEY }.firstOrNull()?.get(ServerMetaT.value)?.split(":")
    if (stored?.first() == monday.toString()) return stored[1].split(",").filter { it.isNotEmpty() }.map { it.toInt() }.toSet()
    val days = (1..7).shuffled(random).take(balance.boss.daysPerWeek).sorted()
    ServerMetaT.upsert {
        it[key] = BOSS_WEEK_KEY
        it[value] = "$monday:${days.joinToString(",")}"
    }
    return days.toSet()
}

private const val BOSS_WEEK_KEY = "boss_week"

/**
 * Open land in its zone where it stands alone. With [near] the closest place to where it was announced: everybody waits there, so it may get
 * a little tight. The same goes for a crowded zone. Without any open land every free tile will do.
 */
private fun Ctx.bossTile(near: Spot? = null): Spot? {
    val ground = Ground(mapObjects())
    val zone = rules.zoneTiles.getValue(balance.boss.zone)
    val alone = if (near == null) zone.filter { (x, y) -> ground.fits(MapObjectKind.BOSS, x, y) } else emptyList()
    val free = alone.ifEmpty { zone.filter { (x, y) -> ground.bossHasRoom(x, y) } }.ifEmpty { zone.filter { (x, y) -> ground.isTaken(x, y).not() } }
    return if (near == null) free.randomOrNull(random) else free.minByOrNull { (x, y) -> rules.distance(near.first, near.second, x, y) }
}

/** The boss appears. If the server was off for longer than its hour, it does not come at all. */
fun Ctx.onBossStart() {
    val plan = currentBoss() ?: return
    val from = game.clock.now()
    val model = if (from - plan.startsAt > bossDurationMs) null else strongestMarch()
    val tile = bossTile(near = plan.x to plan.y)
    if (model == null || tile == null) return removeBoss()
    val share = balance.boss.minShare + (balance.boss.maxShare - balance.boss.minShare) * random.nextDouble()
    val stats = rules.mirrorOf(model.stacks, share)
    val level = activePlayers().maxOf { player(it).maxZombieLevel }.coerceAtLeast(1)
    val id = MapObjectT.insert {
        it[kind] = MapObjectKind.BOSS
        it[x] = tile.first
        it[y] = tile.second
        it[zone] = rules.zoneOf(tile.first, tile.second)
        it[MapObjectT.level] = level
        it[resType] = null
        it[amount] = stats.count.toLong()
        it[playerId] = null
        it[occupiedBy] = null
    }[MapObjectT.id]
    BossT.update({ BossT.startsAt eq plan.startsAt }) {
        it[startsAt] = from
        it[endsAt] = from + bossDurationMs
        it[x] = tile.first
        it[y] = tile.second
        it[objectId] = id
        it[units] = stats.count
        it[atk] = stats.atk
        it[def] = stats.def
        it[hp] = stats.hp
        it[power] = rules.power(model.troops) * stats.count / model.troops.sumOf { t -> t.count }
        it[rewardLevel] = level
    }
    schedule(EventType.BOSS_END, from + bossDurationMs)
    changedObjects += id
    tellEverybody()
}

fun Ctx.onBossEnd() = removeBoss()

/** Takes the boss or its announcement away. Rallies that still wait for it are called off. */
private fun Ctx.removeBoss() {
    val b = currentBoss() ?: return
    BossT.deleteAll()
    listOf(EventType.BOSS_START, EventType.BOSS_END).forEach { type -> cancelEvents(type) { true } }
    b.objectId?.let { id ->
        MapObjectT.deleteWhere { MapObjectT.id eq id }
        removedObjects += id
        RallyT.selectAll().where { (RallyT.targetId eq id) and (RallyT.state eq RallyState.WAITING) }.toList().forEach { r ->
            rallyMarches(r[RallyT.id]).map { it.playerId }.distinct().forEach { pid ->
                addReport(pid, SystemReport("Sammelangriff abgebrochen", "Der Boss ist nicht mehr da."), "Sammelangriff abgebrochen")
            }
            cancelRally(r[RallyT.leaderId], r[RallyT.id])
        }
    }
    tellEverybody()
}

private fun Ctx.tellEverybody() = allPlayerIds().forEach { dirty(it) }

// ---------------------------------------------------------------- Strength

private fun Ctx.activePlayers(): List<Long> {
    val since = now - rules.daysMs(balance.boss.activeDays)
    return PlayerT.selectAll().filter { it[PlayerT.lastActiveAt] >= since }.map { it[PlayerT.id] }
}

private class March(val troops: List<TroopCount>, val stacks: List<CombatStack>)

/**
 * The strongest march anybody could send with all troops they own, whoever is hurt or on the way included. Hiding troops does not make the boss
 * weaker, and a tier nobody has trained yet does not make it stronger.
 */
private fun Ctx.strongestMarch(): March? = activePlayers().flatMap { pid ->
    settle(pid)
    val own = (troops(pid).map { TroopCount(it.type, it.tier, it.home + it.wounded) } + marchesOf(pid).flatMap { it.troops } + upgrading(pid)).normalized()
    val bonuses = playerBonuses(pid)
    (heroes(pid).map { it.hero } + null).map { hero ->
        val army = strongestArmy(own, marchSizeOf(pid, hero))
        March(army, rules.troopStacks(army, bonuses + heroBonus(pid, hero), vsMonsters = true))
    }
}.filter { it.troops.isNotEmpty() }.maxByOrNull { rules.fightingValue(it.stacks) }

// ---------------------------------------------------------------- Battle

/** One march or a rally against what is left of the boss. Its damage stays, and everybody is paid for the own part of it at once. */
fun Ctx.battleBoss(marches: List<MarchRow>, target: MapObjectRow, kind: MarchKind): Boolean {
    val b = currentBoss()?.takeIf { it.objectId == target.id } ?: return false
    val setup = BattleSetup(vsMonsters = true, wallBonus = 0.0)
    val fighters = marches.map { marchFighter(it) }
    val boss = Fighter(null, "Boss", null, 0, null, emptyList(), Bonuses.NONE, monster = MonsterStats(target.amount.toInt(), b.atk, b.def, b.hp), monsterLevel = b.rewardLevel)
    setup.attackers += fighters
    setup.defenders += boss
    val out = fight(setup)
    announceBattle(marches, target, out)
    marches.zip(fighters).forEach { (m, f) -> setMarchTroops(m.id, f.survivors) }
    if (kind == MarchKind.RALLY && realFight(out)) marches.forEach { addCombatBadges(it.playerId, balance.badges.perRally) }

    val left = target.amount.toInt() - boss.losses.values.sum()
    // It also falls together with its last attackers.
    val beaten = left <= 0
    val share = (target.amount - left).toDouble() / b.units
    val powers = fighters.map { rules.power(it.troops) }
    val loot = rules.bossLoot(b.rewardLevel, share)
    val values = distributeCost(loot.value, powers)
    val minutes = distributeByShare(loot.speedupMinutes, powers)
    val xp = distributeByShare(loot.heroXp, powers)
    val bonus = if (beaten) shareLastHit(powers) else powers.map { emptyList() }
    val winners = marches.filterIndexed { i, _ -> beaten && powers[i] >= powers.max() * balance.boss.trophyMinShare }.map { it.playerId }

    if (beaten) removeBoss() else {
        MapObjectT.update({ MapObjectT.id eq target.id }) { it[amount] = left.toLong() }
        changedObjects += target.id
        tellEverybody()
    }
    if (beaten) giveTrophy(winners)
    marches.zip(fighters).forEachIndexed { i, (m, f) ->
        awardXp(f, xp[i])
        val value = if (values[i].isZero()) Cost.ZERO else giveChests(m.playerId, values[i])
        val items = (rules.packSpeedups(minutes[i]).map { (item, n) -> ItemCount(item, n) } + bonus[i]).groupBy { it.item }.map { (item, l) -> ItemCount(item, l.sumOf { it.count }) }
        items.forEach { addItem(m.playerId, it.item, it.count) }
        val report = BattleReport(
            at = now, x = target.x, y = target.y, marchKind = kind, targetKind = MapObjectKind.BOSS, targetLevel = b.rewardLevel, isAttacker = true,
            won = beaten, attackerWon = out.attackerWon, fought = out.result.fought, rounds = out.result.rounds, attackers = fighters.map { it.toReport() },
            defenders = listOf(boss.toReport()), rewards = value, drops = items, attackerLuck = out.attackerLuck, defenderLuck = out.defenderLuck,
            boss = BossResult(share, left.coerceAtLeast(0), b.units, lastHit = beaten, trophy = m.playerId in winners),
        )
        addReport(m.playerId, report, if (beaten) "Boss besiegt" else "Boss geschwächt, noch ${(100L * left + b.units - 1) / b.units} %")
        startReturn(m.id, target.x.toDouble(), target.y.toDouble())
    }
    return true
}

/**
 * The bonus for the last hit. One march gets it as it is. A rally shares it by the combat power sent: speed-ups and hero manuals in smaller
 * pieces, whatever cannot be split goes to the strongest army.
 */
private fun Ctx.shareLastHit(powers: List<Long>): List<List<ItemCount>> {
    val all = balance.boss.lastHit
    if (powers.size == 1) return listOf(all.map { ItemCount(it.item, it.count) })
    val books = balance.items.heroBooks
    val small = books.minBy { it.value }
    val minutes = distributeByShare(all.filter { it.item.isSpeedup }.sumOf { balance.items.speedups.getValue(it.item) * it.count } / 60, powers)
    val manuals = distributeByShare(all.filter { it.item.isHeroBook }.sumOf { books.getValue(it.item) * it.count } / small.value, powers)
    val whole = all.filter { it.item.isSpeedup.not() && it.item.isHeroBook.not() }.map { ItemCount(it.item, it.count) }
    return powers.indices.map { i ->
        rules.packSpeedups(minutes[i]).map { (item, n) -> ItemCount(item, n) } +
            listOf(ItemCount(small.key, manuals[i].toInt())).filter { it.count > 0 } + if (i == powers.indexOf(powers.max())) whole else emptyList()
    }
}

// ---------------------------------------------------------------- Trophy

fun trophyHolders(): Set<Long> = BossTrophyT.selectAll().map { it[BossTrophyT.playerId] }.toSet()

fun Ctx.trophyBonuses(pid: Long): Bonuses = if (pid in trophyHolders()) Bonuses.of(balance.boss.trophy) else Bonuses.NONE

/** The trophy moves on to whoever beat this boss. Their bases show it on the map. */
private fun Ctx.giveTrophy(winners: List<Long>) {
    val before = trophyHolders()
    BossTrophyT.deleteAll()
    winners.forEach { pid ->
        BossTrophyT.insert { it[playerId] = pid }
        achievementEvent(pid, AchievementKind.BOSS_WINS)
    }
    countBoss(winners)
    (before + winners).forEach { pid ->
        dirty(pid)
        changedObjects += listOfNotNull(baseOf(pid)?.id)
    }
}
