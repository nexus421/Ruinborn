package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.combat.distributeCost
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.RallyDto
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyParticipantDto
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.rules.Bonuses
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

data class RallyRow(val id: Long, val allianceId: Long, val leaderId: Long, val targetId: Long, val launchAt: Long, val state: RallyState, val versusAlliance: Boolean)

fun rallyRow(id: Long): RallyRow? = RallyT.selectAll().where { RallyT.id eq id }.firstOrNull()?.let {
    RallyRow(it[RallyT.id], it[RallyT.allianceId], it[RallyT.leaderId], it[RallyT.targetId], it[RallyT.launchAt], it[RallyT.state], it[RallyT.versusAlliance])
}

private fun setRallyState(id: Long, s: RallyState) {
    RallyT.update({ RallyT.id eq id }) { it[state] = s }
}

fun rallyMarches(rallyId: Long): List<MarchRow> = allMarches().filter { it.rallyId == rallyId }

/** Valid rally target: zombie nest, boss, outpost, or another player's unprotected base outside the alliance. */
private fun Ctx.rallyTargetProblem(pid: Long, target: MapObjectRow?, starting: Boolean): ResultFailure? {
    target ?: return fail(ErrorCode.TARGET_INVALID, "Das Ziel existiert nicht mehr.")
    return when (target.kind) {
        MapObjectKind.NEST, MapObjectKind.BOSS -> null
        MapObjectKind.OUTPOST -> outpostOf(target.id)?.let { outpostProblem(pid, it, starting) }
        MapObjectKind.BASE -> when {
            target.playerId == pid || sameAlliance(pid, target.playerId!!) -> fail(ErrorCode.TARGET_INVALID, "Allianzmitglieder können nicht angegriffen werden.")
            else -> {
                settle(target.playerId)
                if (isProtected(target.playerId)) fail(ErrorCode.TARGET_SHIELDED, "Die Basis ist geschützt.") else levelGapProblem(listOf(pid), target.playerId, leader = pid.takeIf { starting })
            }
        }
        else -> fail(ErrorCode.TARGET_INVALID, "Sammelangriffe gehen nur gegen Nester, den Boss, Außenposten und Spielerbasen.")
    }
}

fun Ctx.createRally(pid: Long, req: RallyRequest): Res<Long> {
    settle(pid)
    val m = membership(pid) ?: return fail(ErrorCode.NOT_IN_ALLIANCE, "Sammelangriffe gehen nur in einer Allianz.")
    ensure(req.waitMinutes in balance.rally.waitMinutes, ErrorCode.VALIDATION) { "Wartezeit ${balance.rally.waitMinutes.joinString()} Minuten." }?.let { return it }
    ensure(rules.inBounds(req.x, req.y), ErrorCode.VALIDATION) { "Das Feld liegt außerhalb der Karte." }?.let { return it }
    val target = mapObjectAt(req.x, req.y)
    rallyTargetProblem(pid, target, starting = true)?.let { return it }
    val army = validateArmy(pid, req.heroId, req.troops).orReturn { return it }
    target!!
    val outpost = outpostOf(target.id)
    val base = baseOf(pid)!!
    val launch = now + rules.rallyWaitMs(req.waitMinutes)
    ensure(bossGoneAt(target, launch + rallyTravelMs(pid, req.heroId, base, target, army)).not(), ErrorCode.VALIDATION) { "Der Sammelangriff käme zu spät an." }?.let { return it }
    if (target.kind == MapObjectKind.BASE || outpost?.allianceId != null) endOwnProtection(pid)
    val rallyId = RallyT.insert {
        it[allianceId] = m.allianceId
        it[leaderId] = pid
        it[targetId] = target.id
        it[launchAt] = launch
        it[state] = RallyState.WAITING
        it[versusAlliance] = outpost?.allianceId != null
    }[RallyT.id]
    insertMarch(pid, MarchKind.RALLY, req.heroId, army, base.x, base.y, base.x, base.y, null, MarchState.WAITING, launch, rallyId = rallyId)
    schedule(EventType.RALLY_LAUNCH, launch, EventPayload(rallyId = rallyId))
    rallyVictims(target).forEach { victim ->
        notify(victim, WsEvent.Incoming(0, accountName(pid), MarchKind.RALLY, launch))
        dirty(victim)
    }
    notifyAlliance(m.allianceId)
    return ok(rallyId)
}

/** From the starter's base to the target, as slow as the slowest of [troops]. */
private fun Ctx.rallyTravelMs(leader: Long, hero: HeroId?, base: MapObjectRow, target: MapObjectRow, troops: List<TroopCount>): Long =
    travelMs(leader, hero, base.x.toDouble(), base.y.toDouble(), target.x, target.y, rules.slowestSecPerTile(troops))

private fun List<Int>.joinString() = joinToString(", ")

/** Everyone who is warned of a rally: the owner of a base or all members of the alliance that holds an outpost. */
private fun Ctx.rallyVictims(target: MapObjectRow): List<Long> =
    target.playerId?.let { listOf(it) } ?: outpostOf(target.id)?.let { holdersOf(it) } ?: emptyList()

fun Ctx.joinRally(pid: Long, rallyId: Long, req: RallyJoinRequest): Res<Long> {
    settle(pid)
    val r = rallyRow(rallyId)
    ensure(r != null && r.state == RallyState.WAITING, ErrorCode.NOT_FOUND) { "Der Sammelangriff läuft nicht mehr." }?.let { return it }
    r!!
    ensure(allianceIdOf(pid) == r.allianceId, ErrorCode.NOT_IN_ALLIANCE) { "Nur für Mitglieder der Allianz." }?.let { return it }
    ensure(r.leaderId != pid, ErrorCode.VALIDATION) { "Du hast den Sammelangriff gestartet." }?.let { return it }
    val marches = rallyMarches(rallyId)
    ensure(marches.none { it.playerId == pid }, ErrorCode.VALIDATION) { "Du nimmst bereits teil." }?.let { return it }
    ensure(marches.count { it.playerId != r.leaderId } < balance.rally.maxJoiners, ErrorCode.MARCH_LIMIT) { "Der Sammelangriff ist voll." }?.let { return it }
    rallyTargetProblem(pid, mapObject(r.targetId), starting = false)?.let { return it }
    val army = validateArmy(pid, req.heroId, req.troops).orReturn { return it }
    val base = baseOf(pid)!!
    val leaderBase = baseOf(r.leaderId)!!
    val arrive = now + travelMs(pid, req.heroId, base.x.toDouble(), base.y.toDouble(), leaderBase.x, leaderBase.y, rules.slowestSecPerTile(army))
    ensure(arrive < r.launchAt, ErrorCode.VALIDATION) { "Dein Marsch käme zu spät an." }?.let { return it }
    val target = mapObject(r.targetId)!!
    val travel = rallyTravelMs(r.leaderId, marches.firstOrNull { it.playerId == r.leaderId }?.hero, leaderBase, target, marches.flatMap { it.troops } + army)
    ensure(bossGoneAt(target, r.launchAt + travel).not(), ErrorCode.VALIDATION) { "Mit diesen Truppen käme der Sammelangriff zu spät an." }?.let { return it }
    if (mapObject(r.targetId)?.kind == MapObjectKind.BASE || r.versusAlliance) endOwnProtection(pid)
    val id = insertMarch(pid, MarchKind.RALLY, req.heroId, army, base.x, base.y, leaderBase.x, leaderBase.y, null, MarchState.OUTBOUND, arrive,
        rallyId = rallyId, hostId = r.leaderId)
    schedule(EventType.MARCH_ARRIVE, arrive, EventPayload(marchId = id))
    notifyAlliance(r.allianceId)
    return ok(id)
}

/** Participant reaches the starter's base and waits there. */
fun Ctx.onRallyJoinArrive(m: MarchRow) {
    val r = m.rallyId?.let { rallyRow(it) }
    if (r == null || r.state != RallyState.WAITING) {
        startReturn(m.id, m.toX.toDouble(), m.toY.toDouble())
        return
    }
    MarchT.update({ MarchT.id eq m.id }) { it[state] = MarchState.WAITING }
    changedMarches += m.id
    notifyAlliance(r.allianceId)
}

/** Starter cancels before departure: everyone returns home. */
fun Ctx.cancelRally(pid: Long, rallyId: Long): Res<Unit> {
    val r = rallyRow(rallyId)
    ensure(r != null && r.leaderId == pid, ErrorCode.NOT_FOUND) { "Kein eigener Sammelangriff." }?.let { return it }
    ensure(r!!.state == RallyState.WAITING, ErrorCode.VALIDATION) { "Der Sammelangriff ist bereits gestartet." }?.let { return it }
    setRallyState(rallyId, RallyState.CANCELLED)
    cancelEvents(EventType.RALLY_LAUNCH) { it.rallyId == rallyId }
    rallyMarches(rallyId).forEach { m ->
        when {
            m.playerId == pid && m.state == MarchState.WAITING -> dissolveMarch(m.id)
            m.state == MarchState.WAITING -> startReturn(m.id, m.toX.toDouble(), m.toY.toDouble())
            m.state == MarchState.OUTBOUND -> {
                val (x, y) = m.positionAt(now)
                startReturn(m.id, x, y, now - m.departAt)
            }
        }
    }
    mapObject(r.targetId)?.let { t -> rallyVictims(t).forEach { dirty(it) } }
    notifyAlliance(r.allianceId)
    return OK
}

/** Waiting time is over: all waiting marches depart together. Travel time depends on the slowest unit. */
fun Ctx.onRallyLaunch(rallyId: Long) {
    val r = rallyRow(rallyId) ?: return
    if (r.state != RallyState.WAITING) return
    val marches = rallyMarches(rallyId)
    marches.filter { it.state == MarchState.OUTBOUND }.forEach { m ->
        val (x, y) = m.positionAt(now)
        startReturn(m.id, x, y, now - m.departAt)
    }
    val waiting = marches.filter { it.state == MarchState.WAITING }
    val leaderMarch = waiting.firstOrNull { it.playerId == r.leaderId }
    val target = mapObject(r.targetId)
    val leaderBase = baseOf(r.leaderId)
    // Attack limit at departure: every participant may be too strong, only the starter too weak (E-36, E-104).
    val gap = target?.playerId?.let { victim -> levelGapProblem(waiting.map { it.playerId }, victim, leader = r.leaderId) }
    val obstacle = gap?.value?.message ?: target?.let { outpostOf(it.id) }?.let { outpostRallyObsolete(r, waiting, it) }
    if (obstacle != null) {
        waiting.map { it.playerId }.distinct().forEach { p ->
            addReport(p, SystemReport("Sammelangriff abgebrochen", obstacle), "Sammelangriff abgebrochen")
        }
    }
    if (leaderMarch == null || target == null || leaderBase == null || obstacle != null) {
        setRallyState(rallyId, RallyState.CANCELLED)
        waiting.forEach { if (it.playerId == r.leaderId) dissolveMarch(it.id) else startReturn(it.id, it.toX.toDouble(), it.toY.toDouble()) }
        notifyAlliance(r.allianceId)
        return
    }
    val slowest = waiting.flatMap { it.troops }.let { rules.slowestSecPerTile(it) }
    val arrive = now + travelMs(r.leaderId, leaderMarch.hero, leaderBase.x.toDouble(), leaderBase.y.toDouble(), target.x, target.y, slowest)
    waiting.forEach { m ->
        MarchT.update({ MarchT.id eq m.id }) {
            it[state] = MarchState.OUTBOUND
            it[fromX] = leaderBase.x
            it[fromY] = leaderBase.y
            it[toX] = target.x
            it[toY] = target.y
            it[departAt] = now
            it[arriveAt] = arrive
            it[targetId] = target.id
            it[hostId] = null
        }
        changedMarches += m.id
        dirty(m.playerId)
    }
    setRallyState(rallyId, RallyState.MARCHING)
    schedule(EventType.MARCH_ARRIVE, arrive, EventPayload(marchId = leaderMarch.id, rallyId = rallyId))
    rallyVictims(target).forEach { victim ->
        notify(victim, WsEvent.Incoming(leaderMarch.id, accountName(r.leaderId), MarchKind.RALLY, arrive))
        dirty(victim)
    }
    notifyAlliance(r.allianceId)
}

/** Arrival at the target: one joint battle, then each march returns home directly. */
fun Ctx.onRallyArrive(rallyId: Long) {
    val r = rallyRow(rallyId) ?: return
    if (r.state != RallyState.MARCHING) return
    val arrived = rallyMarches(rallyId).filter { it.state == MarchState.OUTBOUND }
    setRallyState(rallyId, RallyState.DONE)
    if (arrived.isEmpty()) return
    arrived.forEach { settle(it.playerId) }
    val target = mapObject(r.targetId)?.takeIf { it.x == arrived.first().toX && it.y == arrived.first().toY }
    // Whoever has left the alliance on the way turns back, the others fight the boss without them (E-128).
    val (alone, marches) = arrived.partition { target?.kind == MapObjectKind.BOSS && bossProblem(it.playerId) != null }
    alone.forEach { targetUnavailable(it, bossProblem(it.playerId)?.value?.message) }
    if (marches.isEmpty()) return notifyAlliance(r.allianceId)
    val obsolete = target?.let { outpostOf(it.id) }?.let { outpostRallyObsolete(r, marches, it) }
    val valid = when (target?.kind) {
        MapObjectKind.NEST, MapObjectKind.BOSS -> true
        MapObjectKind.OUTPOST -> obsolete == null
        MapObjectKind.BASE -> validPlayerTarget(r.leaderId, target) && levelGapProblem(marches.map { it.playerId }, target.playerId!!) == null
        else -> false
    }
    if (valid.not()) {
        marches.forEach { targetUnavailable(it, obsolete) }
        target?.let { t -> rallyVictims(t).forEach { dirty(it) } }
        notifyAlliance(r.allianceId)
        return
    }
    target!!
    marches.map { it.playerId }.distinct().forEach { achievementEvent(it, AchievementKind.RALLY_FIGHT) }
    when (target.kind) {
        MapObjectKind.BASE -> battleBase(marches, target, MarchKind.RALLY)
        MapObjectKind.OUTPOST -> {
            val victims = rallyVictims(target)
            battleOutpost(r, marches, target)
            victims.forEach { dirty(it) }
        }
        MapObjectKind.BOSS -> battleBoss(marches, target, MarchKind.RALLY)
        else -> battleNest(r, marches, target)
    }
    notifyAlliance(r.allianceId)
}

/** A nest garrison, the guards of an outpost or a horde. */
internal fun Ctx.monsterFighter(name: String, level: Int) =
    Fighter(null, name, null, 0, null, emptyList(), Bonuses.NONE, monster = rules.nest(level), monsterLevel = level)

/** What one participant got: value of the chests and items. */
internal class NestLoot(val value: Cost, val items: List<ItemCount>)

/** Hands out the loot of a nest: one pot shared by the combat power sent, speed-ups, rare drops and experience for everyone (E-47). */
internal fun Ctx.shareNestLoot(level: Int, marches: List<MarchRow>, fighters: List<Fighter>): Map<Long, NestLoot> {
    val reward = rules.nestReward(level)
    val powers = fighters.map { rules.power(it.troops) }
    val shares = distributeCost(rules.nestPot(level, powers), powers)
    return marches.zip(fighters).mapIndexed { i, (m, f) ->
        val items = listOf(ItemCount(reward.speedupItem, reward.speedups)) + rollDrops(m.playerId, balance.nests.drops)
        val value = giveChests(m.playerId, shares[i])
        addItem(m.playerId, reward.speedupItem, reward.speedups)
        awardXp(f, reward.heroXp)
        m.playerId to NestLoot(value, items)
    }.toMap()
}

/**
 * Battle against a nest: one pot shared by the combat power sent, a full share for the strongest army (E-47).
 * Gifts for all alliance members.
 */
private fun Ctx.battleNest(r: RallyRow, marches: List<MarchRow>, nest: MapObjectRow) {
    val level = nest.level
    val setup = BattleSetup(vsMonsters = true, wallBonus = 0.0)
    val fighters = marches.map { marchFighter(it) }
    setup.attackers += fighters
    setup.defenders += monsterFighter("Zombie-Nest Stufe $level", level)
    val out = fight(setup)
    announceBattle(marches, nest, out)
    marches.zip(fighters).forEach { (m, f) -> setMarchTroops(m.id, f.survivors) }
    if (realFight(out)) marches.map { it.playerId }.distinct().forEach { addCombatBadges(it, balance.badges.perRally) }
    val loot = if (out.attackerWon) shareNestLoot(level, marches, fighters) else emptyMap()
    if (out.attackerWon) {
        marches.forEach { achievementValue(it.playerId, AchievementKind.NEST_LEVEL, level.toLong()) }
        MapObjectT.deleteWhere { MapObjectT.id eq nest.id }
        removedObjects += nest.id
        giveAllianceGifts(r.allianceId, level)
    }
    val report = BattleReport(
        at = now, x = nest.x, y = nest.y, marchKind = MarchKind.RALLY, targetKind = MapObjectKind.NEST, targetLevel = level,
        isAttacker = true, won = out.attackerWon, attackerWon = out.attackerWon, fought = out.result.fought, rounds = out.result.rounds,
        attackers = fighters.map { it.toReport() }, defenders = out.defenders.map { it.toReport() },
        attackerLuck = out.attackerLuck, defenderLuck = out.defenderLuck,
    )
    marches.map { it.playerId }.distinct().forEach { pid ->
        // Everyone sees their own share and drops in their copy of the report.
        val own = report.copy(drops = loot[pid]?.items ?: emptyList(), rewards = loot[pid]?.value ?: Cost.ZERO)
        addReport(pid, own, if (out.attackerWon) "Nest Stufe $level besiegt" else "Niederlage gegen Nest Stufe $level")
    }
    marches.forEach { startReturn(it.id, nest.x.toDouble(), nest.y.toDouble()) }
}

/** Waiting rallies of the alliance without the player. They leave soon, so the app points them out (E-113). */
fun Ctx.openRallyCount(pid: Long): Int {
    val aid = allianceIdOf(pid) ?: return 0
    val joined = marchesOf(pid).mapNotNull { it.rallyId }.toSet()
    return RallyT.selectAll().where { (RallyT.allianceId eq aid) and (RallyT.state eq RallyState.WAITING) }.count { it[RallyT.id] !in joined }
}

/** Running rallies of the own alliance. */
fun Ctx.alliRallies(pid: Long): List<RallyDto> {
    val aid = allianceIdOf(pid) ?: return emptyList()
    return RallyT.selectAll().where { RallyT.allianceId eq aid }
        .filter { it[RallyT.state] == RallyState.WAITING || it[RallyT.state] == RallyState.MARCHING }
        .mapNotNull { row ->
            val r = rallyRow(row[RallyT.id])!!
            val t = mapObject(r.targetId) ?: return@mapNotNull null
            val marches = rallyMarches(r.id)
            RallyDto(
                id = r.id, allianceId = r.allianceId, leaderId = r.leaderId, leaderName = accountName(r.leaderId), targetId = t.id,
                targetKind = t.kind,
                targetName = when (t.kind) {
                    MapObjectKind.BASE -> accountName(t.playerId!!)
                    MapObjectKind.OUTPOST -> outpostOf(t.id)?.let { siteOf(it).name } ?: "Außenposten"
                    MapObjectKind.BOSS -> "Boss"
                    else -> "Zombie-Nest"
                },
                targetLevel = t.level, x = t.x, y = t.y, launchAt = r.launchAt, state = r.state,
                participants = marches.map { RallyParticipantDto(it.playerId, accountName(it.playerId), it.id, it.units, it.state, it.arriveAt) },
                arriveAt = if (r.state == RallyState.MARCHING) marches.firstOrNull()?.arriveAt else null,
            )
        }
}

