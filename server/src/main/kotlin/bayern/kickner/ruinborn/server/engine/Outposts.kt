package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AllianceT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.OutpostLockT
import bayern.kickner.ruinborn.server.db.OutpostT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.OutpostSite
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.OutpostDto
import bayern.kickner.ruinborn.shared.dto.OutpostsDto
import bayern.kickner.ruinborn.shared.dto.RallyParticipantDto
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import java.time.Instant
import java.time.LocalTime

/*
 * Alliance territory (concept section 9, E-55 ff.): outposts that alliances take, garrison and lose again. Zombies can be attacked by
 * rally or by a single march (E-93), other alliances only by rally.
 */

/**
 * An outpost. Without [allianceId] it belongs to the zombies. [heldSince]: last change of owner, zombies included.
 * [hordes] = hordes beaten off, raises the threat.
 */
data class OutpostRow(val site: Int, val objectId: Long, val allianceId: Long?, val heldSince: Long, val hordes: Int)

private fun ResultRow.toOutpost() =
    OutpostRow(this[OutpostT.site], this[OutpostT.objectId], this[OutpostT.allianceId], this[OutpostT.heldSince], this[OutpostT.hordes])

private fun allOutposts(): List<OutpostRow> = OutpostT.selectAll().orderBy(OutpostT.site).map { it.toOutpost() }

/** All outposts that exist in the balance file. */
fun Ctx.outposts(): List<OutpostRow> = balance.outposts.sites.map { it.id }.toSet().let { known -> allOutposts().filter { it.site in known } }

fun Ctx.outpost(site: Int): OutpostRow? = outposts().firstOrNull { it.site == site }

fun Ctx.outpostOf(objectId: Long): OutpostRow? = outposts().firstOrNull { it.objectId == objectId }

fun Ctx.outpostsOf(allianceId: Long): List<OutpostRow> = outposts().filter { it.allianceId == allianceId }

fun Ctx.siteOf(o: OutpostRow): OutpostSite = rules.outpostSite(o.site) ?: error("Außenposten ${o.site} fehlt in der Balance-Datei")

/** End of the time in which the alliance cannot attack the outpost, `null` without a lock. */
private fun Ctx.outpostLock(o: OutpostRow, allianceId: Long): Long? =
    OutpostLockT.selectAll().where { (OutpostLockT.site eq o.site) and (OutpostLockT.allianceId eq allianceId) }
        .firstOrNull()?.get(OutpostLockT.until)?.takeIf { it > now }

// ---------------------------------------------------------------- Placing

/** Puts missing outposts on the map, on the free tile closest to their planned position. */
fun Ctx.placeOutposts() {
    val rows = allOutposts()
    val sites = balance.outposts.sites
    // An admin removed a site from the balance file: hand it back first, so garrisons and bonuses end properly.
    rows.filter { r -> sites.none { it.id == r.site } }.forEach { o ->
        setOutpostOwner(o, null)
        MapObjectT.deleteWhere { MapObjectT.id eq o.objectId }
        removedObjects += o.objectId
    }
    val missing = sites.filter { s -> rows.none { it.site == s.id } }
    if (missing.isEmpty()) return
    val occupied = MapObjectT.selectAll().map { it[MapObjectT.x] to it[MapObjectT.y] }.toHashSet()
    val tiles = (0 until balance.map.width).flatMap { x -> (0 until balance.map.height).map { y -> x to y } }
    missing.forEach { s ->
        val (x, y) = tiles.filter { it !in occupied }.minByOrNull { (tx, ty) -> rules.distance(tx, ty, s.x, s.y) } ?: return
        val id = MapObjectT.insert {
            it[kind] = MapObjectKind.OUTPOST
            it[MapObjectT.x] = x
            it[MapObjectT.y] = y
            it[zone] = rules.zoneOf(x, y)
            it[level] = s.level
            it[resType] = null
            it[amount] = 0
            it[playerId] = null
            it[occupiedBy] = null
        }[MapObjectT.id]
        OutpostT.insert {
            it[site] = s.id
            it[objectId] = id
            it[allianceId] = null
            it[heldSince] = 0
            it[hordes] = 0
        }
        occupied += x to y
        changedObjects += id
    }
}

// ---------------------------------------------------------------- Owner and bonuses

/**
 * Changes the owner. All affected players are settled first, so production bonuses start and end exactly now. Whoever loses
 * an outpost to the zombies cannot attack it for a while, so giving up and retaking does not avoid battle time and horde.
 * The lock stays when others take the outpost meanwhile, otherwise a friendly alliance could lift it.
 * The old garrison goes home.
 */
fun Ctx.setOutpostOwner(o: OutpostRow, newOwner: Long?, hordes: Int = o.hordes) {
    val affected = listOfNotNull(o.allianceId, newOwner).distinct()
    affected.forEach { a -> allianceMembers(a).forEach { settle(it.playerId) } }
    garrisonOf(o.objectId).forEach { startReturn(it.id, it.toX.toDouble(), it.toY.toDouble()) }
    OutpostT.update({ OutpostT.site eq o.site }) {
        it[allianceId] = newOwner
        it[heldSince] = now
        it[OutpostT.hordes] = hordes
    }
    if (newOwner == null && o.allianceId != null) OutpostLockT.upsert {
        it[site] = o.site
        it[allianceId] = o.allianceId
        it[until] = now + rules.hoursMs(balance.outposts.retakeHours)
    }
    changedObjects += o.objectId
    affected.forEach { notifyAlliance(it) }
}

/** Bonuses from the outposts of the player's alliance. */
fun Ctx.outpostBonuses(pid: Long): Bonuses {
    val aid = allianceIdOf(pid) ?: return Bonuses.NONE
    return outpostsOf(aid).fold(Bonuses.NONE) { sum, o -> sum + Bonuses.of(siteOf(o).bonus) }
}

/** Everything the alliance gives its members: progress (E-39) and outposts. */
fun Ctx.allianceBonuses(pid: Long): Bonuses = Bonuses.alliance(balance, allianceLevels(pid)) + outpostBonuses(pid)

/** All permanent bonuses of a player. Heroes only count for their own march and are added there. */
fun Ctx.playerBonuses(pid: Long): Bonuses = Bonuses.research(balance, researchLevels(pid)) + allianceBonuses(pid) + trophyBonuses(pid)

// ---------------------------------------------------------------- Territory

/** The held outpost whose territory covers the tile, `null` on free land. */
fun Ctx.territoryAt(x: Int, y: Int): OutpostRow? {
    val held = outposts().filter { it.allianceId != null }
    val positions = held.mapNotNull { o -> mapObject(o.objectId)?.let { o.site to (it.x to it.y) } }.toMap()
    val site = rules.outpostSiteAt(x, y, positions) ?: return null
    return held.first { it.site == site.id }
}

/** Extra gather speed of a player on this tile. */
fun Ctx.territoryGatherBonus(pid: Long, x: Int, y: Int): Double {
    val o = territoryAt(x, y) ?: return 0.0
    return if (o.allianceId == allianceIdOf(pid)) rules.outpostLevel(siteOf(o)).gatherBonus else 0.0
}

// ---------------------------------------------------------------- Battle time

/** The current daily window for attacks on outposts held by an alliance, otherwise the next one. */
fun Ctx.battleTime(at: Long = now): LongRange {
    val o = balance.outposts
    val start = LocalTime.of(o.battleStartHour, 0)
    fun window(from: Long) = from until from + o.battleHours * MS_PER_HOUR
    return window(GameTime.lastOccurrence(at, config.zone, start)).takeIf { at in it } ?: window(GameTime.nextOccurrence(at, config.zone, start))
}

/** Next weekly horde strictly after [at]. */
fun Ctx.nextHorde(at: Long = now): Long {
    val o = balance.outposts
    return generateSequence(at) { GameTime.nextOccurrence(it, config.zone, LocalTime.of(o.hordeHour, 0)) }.drop(1)
        .first { Instant.ofEpochMilli(it).atZone(config.zone).dayOfWeek.value == o.hordeDay }
}

// ---------------------------------------------------------------- Attack

/** Attacks on this outpost that count for "one per evening": rallies against an alliance since the battle time began. */
private fun Ctx.attackedInThisBattleTime(o: OutpostRow, allianceId: Long): Boolean {
    val from = battleTime().first
    return RallyT.selectAll().where { (RallyT.allianceId eq allianceId) and (RallyT.targetId eq o.objectId) and (RallyT.versusAlliance eq true) }
        .any { it[RallyT.state] != RallyState.CANCELLED && it[RallyT.launchAt] >= from }
}

/** Outposts an alliance holds or is attacking right now, by rally or with single marches, without [except]. */
private fun Ctx.claimedOutposts(allianceId: Long, except: OutpostRow): Int {
    val members = allianceMembers(allianceId).map { it.playerId }.toSet()
    val marching = allMarches().filter { it.kind == MarchKind.ATTACK && it.state == MarchState.OUTBOUND && it.playerId in members }.mapNotNull { it.targetId }
    val rallied = RallyT.selectAll().where { (RallyT.allianceId eq allianceId) and (RallyT.state inList listOf(RallyState.WAITING, RallyState.MARCHING)) }
        .map { it[RallyT.targetId] }
    val attacked = (marching + rallied).toSet()
    return outposts().count { it.site != except.site && (it.allianceId == allianceId || it.objectId in attacked) }
}

/** Why the player's alliance cannot attack the outpost. [starting]: including the rules that only count for starting an attack. */
fun Ctx.outpostProblem(pid: Long, o: OutpostRow, starting: Boolean): ResultFailure? {
    val m = membership(pid) ?: return fail(ErrorCode.NOT_IN_ALLIANCE, "Außenposten kann nur eine Allianz einnehmen.")
    ensure(o.allianceId != m.allianceId, ErrorCode.TARGET_INVALID) { "Der Außenposten gehört bereits deiner Allianz." }?.let { return it }
    if (starting.not()) return null
    val rulesOf = balance.outposts
    outpostLock(o, m.allianceId)?.let { until ->
        return fail(ErrorCode.REQUIREMENT_NOT_MET, "Deine Allianz hat diesen Außenposten gerade erst verloren und kann ihn ab ${formatTime(until)} wieder angreifen.")
    }
    ensure(claimedOutposts(m.allianceId, o) < rulesOf.maxPerAlliance, ErrorCode.REQUIREMENT_NOT_MET) {
        "Eine Allianz kann höchstens ${rulesOf.maxPerAlliance} Außenposten halten."
    }?.let { return it }
    if (o.allianceId == null) return null
    ensure(m.rank != AllianceRank.MEMBER, ErrorCode.FORBIDDEN) { "Eine andere Allianz angreifen dürfen nur Anführer und Offiziere." }?.let { return it }
    ensure(now in battleTime(), ErrorCode.REQUIREMENT_NOT_MET) {
        "Außenposten einer Allianz sind nur von ${rulesOf.battleStartHour} bis ${rulesOf.battleStartHour + rulesOf.battleHours} Uhr angreifbar."
    }?.let { return it }
    return ensure(attackedInThisBattleTime(o, m.allianceId).not(), ErrorCode.REQUIREMENT_NOT_MET) {
        "Deine Allianz hat diesen Außenposten heute schon angegriffen. Das geht einmal je Kampfzeit."
    }
}

/** Why the player cannot attack the outpost with a single march (E-93). */
fun Ctx.outpostAttackProblem(pid: Long, o: OutpostRow): ResultFailure? {
    val mine = allianceIdOf(pid)
    ensure(mine == null || o.allianceId == null || o.allianceId == mine, ErrorCode.TARGET_INVALID) {
        "Außenposten einer anderen Allianz sind nur per Sammelangriff angreifbar."
    }?.let { return it }
    return outpostProblem(pid, o, starting = true)
}

/** Reason why a rally that is already under way must turn back, or `null`. */
fun Ctx.outpostRallyObsolete(r: RallyRow, marches: List<MarchRow>, o: OutpostRow): String? =
    if (marches.none { allianceIdOf(it.playerId) == r.allianceId }) "Die Allianz gibt es nicht mehr." else outpostObsolete(r.allianceId, r.versusAlliance, o)

/** Reason why an attack of the alliance that is already under way must turn back, or `null`. The world may have changed since it was started. */
private fun Ctx.outpostObsolete(allianceId: Long, versusAlliance: Boolean, o: OutpostRow): String? = when {
    o.allianceId == allianceId -> "Der Außenposten gehört bereits deiner Allianz."
    versusAlliance && o.allianceId == null -> "Der Außenposten gehört inzwischen den Zombies."
    versusAlliance.not() && o.allianceId != null -> "Der Außenposten gehört inzwischen einer Allianz."
    outpostLock(o, allianceId) != null -> "Deine Allianz hat den Außenposten gerade erst verloren."
    outpostsOf(allianceId).size >= balance.outposts.maxPerAlliance -> "Eine Allianz kann höchstens ${balance.outposts.maxPerAlliance} Außenposten halten."
    else -> null
}

/** Members of the holding alliance, for warnings. */
fun Ctx.holdersOf(o: OutpostRow): List<Long> = o.allianceId?.let { a -> allianceMembers(a).map { it.playerId } } ?: emptyList()

/** Arrival of a single march at an outpost. `false` if there is none any more, otherwise it fights or turns back with a reason. */
fun Ctx.attackOutpost(m: MarchRow, target: MapObjectRow): Boolean {
    val o = outpostOf(target.id) ?: return false
    val mine = allianceIdOf(m.playerId)
    if (mine == null) targetUnavailable(m, "Du bist in keiner Allianz mehr.")
    else outpostObsolete(mine, versusAlliance = false, o)?.let { targetUnavailable(m, it) } ?: fightForOutpost(mine, MarchKind.ATTACK, listOf(m), target)
    return true
}

/** Joint attack on an outpost. */
fun Ctx.battleOutpost(r: RallyRow, marches: List<MarchRow>, target: MapObjectRow) = fightForOutpost(r.allianceId, MarchKind.RALLY, marches, target)

/** Attack of the alliance [attacker] on an outpost. The guards leave no loot. The victorious marches stay as the garrison. */
private fun Ctx.fightForOutpost(attacker: Long, kind: MarchKind, marches: List<MarchRow>, target: MapObjectRow) {
    val o = outpostOf(target.id) ?: return
    val site = siteOf(o)
    val garrison = garrisonOf(o.objectId)
    garrison.forEach { settle(it.playerId) }
    val held = o.allianceId != null
    val threat = rules.outpostThreat(site, o.hordes)
    val setup = BattleSetup(vsMonsters = held.not(), wallBonus = if (held) rules.outpostLevel(site).defenseBonus else 0.0)
    val attackers = marches.map { marchFighter(it) }
    val defenders = if (held) garrison.map { marchFighter(it, reinforcement = true) } else listOf(monsterFighter("Bewacher Stufe $threat", threat))
    setup.attackers += attackers
    setup.defenders += defenders
    val out = fight(setup)
    announceBattle(marches, target, out)
    marches.zip(attackers).forEach { (m, f) -> setMarchTroops(m.id, f.survivors) }
    if (held) garrison.zip(defenders).forEach { (m, f) -> setMarchTroops(m.id, f.survivors) }
    if (realFight(out)) {
        if (kind == MarchKind.RALLY) marches.forEach { addCombatBadges(it.playerId, balance.badges.perRally) }
        if (held) garrison.forEach { addCombatBadges(it.playerId, balance.badges.perReinforcement) }
    }
    if (out.result.fought && held) {
        if (out.attackerWon) pvpXp(defenders).let { xp -> attackers.forEach { awardXp(it, xp) } } else pvpXp(attackers).let { xp -> defenders.forEach { awardXp(it, xp) } }
    }

    val involved = (marches + garrison).map { it.playerId }.toSet()
    fun report(attacker: Boolean) = BattleReport(
        at = now, x = target.x, y = target.y, marchKind = kind, targetKind = MapObjectKind.OUTPOST, targetLevel = if (held) 0 else threat,
        isAttacker = attacker, won = attacker == out.attackerWon, attackerWon = out.attackerWon, fought = out.result.fought, rounds = out.result.rounds,
        attackers = attackers.map { it.toReport() }, defenders = defenders.map { it.toReport() }, targetName = site.name,
        attackerLuck = out.attackerLuck, defenderLuck = out.defenderLuck,
    )
    val enemy = o.allianceId?.let { "[${allianceTag(it)}]" } ?: "Zombies"
    val attackerTag = "[${allianceTag(attacker)}]"
    marches.forEach { addReport(it.playerId, report(true), if (out.attackerWon) "${site.name} erobert" else "Niederlage bei ${site.name} gegen $enemy") }
    garrison.forEach { addReport(it.playerId, report(false), if (out.attackerWon) "${site.name} verloren gegen $attackerTag" else "${site.name} gehalten gegen $attackerTag") }

    if (out.attackerWon.not()) {
        marches.forEach { startReturn(it.id, target.x.toDouble(), target.y.toDouble()) }
        garrison.zip(defenders).filter { (_, f) -> f.survivors.isEmpty() }.forEach { (m, _) -> startReturn(m.id, target.x.toDouble(), target.y.toDouble()) }
        o.allianceId?.let { informAlliance(it, "${site.name} gehalten", "Der Angriff von $attackerTag auf ${site.name} wurde abgewehrt.", involved) }
        notifyAlliance(o.allianceId)
        return
    }
    marches.forEach { achievementEvent(it.playerId, AchievementKind.OUTPOST_TAKEN) }
    o.allianceId?.let { informAlliance(it, "${site.name} verloren", "$attackerTag hat den Außenposten ${site.name} erobert.", involved) }
    informAlliance(attacker, "${site.name} erobert", "Deine Allianz hat den Außenposten ${site.name} erobert.", involved)
    setOutpostOwner(o, attacker)
    marches.zip(attackers).forEach { (m, f) ->
        if (f.survivors.isEmpty() || allianceIdOf(m.playerId) != attacker) startReturn(m.id, target.x.toDouble(), target.y.toDouble())
        else {
            MarchT.update({ MarchT.id eq m.id }) {
                it[MarchT.kind] = MarchKind.GARRISON
                it[state] = MarchState.STATIONED
                it[rallyId] = null
            }
            changedMarches += m.id
            dirty(m.playerId)
        }
    }
}

private fun Ctx.informAlliance(allianceId: Long, title: String, text: String, except: Set<Long> = emptySet()) =
    allianceMembers(allianceId).filter { it.playerId !in except }.forEach { addReport(it.playerId, SystemReport(title, text), title) }

// ---------------------------------------------------------------- Garrison

/** Marches stationed in an outpost. */
fun garrisonOf(objectId: Long): List<MarchRow> =
    allMarches().filter { it.kind == MarchKind.GARRISON && it.targetId == objectId && it.state == MarchState.STATIONED }

/**
 * Why the player cannot send a garrison there. Marches on their way count as well, except those of a former holder: they
 * turn back on arrival.
 */
fun Ctx.garrisonProblem(pid: Long, target: MapObjectRow): ResultFailure? {
    val holder = outpostOf(target.id)?.allianceId
    ensure(holder != null && holder == allianceIdOf(pid), ErrorCode.TARGET_INVALID) { "Eine Besatzung geht nur in Außenposten deiner Allianz." }?.let { return it }
    val sent = allMarches().filter { it.kind == MarchKind.GARRISON && it.targetId == target.id && allianceIdOf(it.playerId) == holder }
    ensure(sent.none { it.playerId == pid }, ErrorCode.VALIDATION) { "Du stellst dort bereits eine Besatzung." }?.let { return it }
    return ensure(sent.size < balance.outposts.maxGarrison, ErrorCode.MARCH_LIMIT) { "Die Besatzung ist vollzählig." }
}

/** Arrival of a garrison march. `false` if there is no place for it any more. */
fun Ctx.stationGarrison(m: MarchRow, target: MapObjectRow): Boolean {
    val o = outpostOf(target.id) ?: return false
    val present = garrisonOf(target.id)
    if (o.allianceId == null || o.allianceId != allianceIdOf(m.playerId)) return false
    if (present.size >= balance.outposts.maxGarrison || present.any { it.playerId == m.playerId }) return false
    MarchT.update({ MarchT.id eq m.id }) { it[state] = MarchState.STATIONED }
    changedMarches += m.id
    changedObjects += target.id
    notifyAlliance(o.allianceId)
    return true
}

/** Leader and officers can send any garrison march of the alliance home, for example to make room for a stronger one. */
fun Ctx.sendGarrisonHome(pid: Long, marchId: Long): Res<Unit> {
    val me = requireRank(pid, AllianceRank.LEADER, AllianceRank.OFFICER).orReturn { return it }
    val m = march(marchId)?.takeIf { it.kind == MarchKind.GARRISON && it.state == MarchState.STATIONED }
    ensure(m != null && m.targetId?.let { outpostOf(it) }?.allianceId == me.allianceId, ErrorCode.NOT_FOUND) { "Keine Besatzung deiner Allianz." }?.let { return it }
    startReturn(m!!.id, m.toX.toDouble(), m.toY.toDouble())
    notifyAlliance(me.allianceId)
    return OK
}

/** Leader and officers give an outpost back to the zombies. */
fun Ctx.giveUpOutpost(pid: Long, site: Int): Res<Unit> {
    val me = requireRank(pid, AllianceRank.LEADER, AllianceRank.OFFICER).orReturn { return it }
    val o = outpost(site)
    ensure(o != null && o.allianceId == me.allianceId, ErrorCode.NOT_FOUND) { "Der Außenposten gehört nicht deiner Allianz." }?.let { return it }
    setOutpostOwner(o!!, null)
    val name = siteOf(o).name
    informAlliance(me.allianceId, "$name aufgegeben", "${accountName(pid)} hat den Außenposten $name aufgegeben.")
    return OK
}

// ---------------------------------------------------------------- Horde

/** The horde comes once a week. */
private const val HORDE_INTERVAL_MS = 7 * MS_PER_DAY

/**
 * Weekly attack of the zombies on every held outpost. An outpost the zombies have held for a full week falls back to its base
 * threat. Sooner would reward giving it up shortly before the horde.
 */
fun Ctx.onHorde() = outposts().forEach { o ->
    if (o.allianceId != null) hordeAttack(o, o.allianceId) else if (o.hordes > 0 && now - o.heldSince >= HORDE_INTERVAL_MS) {
        OutpostT.update({ OutpostT.site eq o.site }) { it[hordes] = 0 }
        changedObjects += o.objectId
    }
}

private fun Ctx.hordeAttack(o: OutpostRow, holder: Long) {
    val site = siteOf(o)
    val target = mapObject(o.objectId) ?: return
    val level = rules.outpostThreat(site, o.hordes)
    val garrison = garrisonOf(o.objectId)
    if (garrison.isEmpty()) {
        setOutpostOwner(o, null, hordes = 0)
        informAlliance(holder, "${site.name} verloren", "Eine Horde der Stufe $level hat den unbesetzten Außenposten ${site.name} überrannt.")
        return
    }
    garrison.forEach { settle(it.playerId) }
    val setup = BattleSetup(vsMonsters = true, wallBonus = rules.outpostLevel(site).defenseBonus)
    val horde = monsterFighter("Horde Stufe $level", level)
    val defenders = garrison.map { marchFighter(it) }
    setup.attackers += horde
    setup.defenders += defenders
    val out = fight(setup)
    announceBattle(emptyList(), target, out)
    garrison.zip(defenders).forEach { (m, f) -> setMarchTroops(m.id, f.survivors) }
    garrison.forEach { addCombatBadges(it.playerId, balance.badges.perReinforcement) }
    val won = out.attackerWon.not()
    val loot = if (won) shareNestLoot(level, garrison, defenders) else emptyMap()
    val report = BattleReport(
        at = now, x = target.x, y = target.y, marchKind = MarchKind.GARRISON, targetKind = MapObjectKind.OUTPOST, targetLevel = level,
        isAttacker = false, won = won, attackerWon = out.attackerWon, fought = out.result.fought, rounds = out.result.rounds,
        attackers = listOf(horde.toReport()), defenders = defenders.map { it.toReport() }, targetName = site.name,
        attackerLuck = out.attackerLuck, defenderLuck = out.defenderLuck,
    )
    val title = if (won) "Horde bei ${site.name} abgewehrt" else "${site.name} verloren an eine Horde"
    garrison.forEach { m -> addReport(m.playerId, report.copy(rewards = loot[m.playerId]?.value ?: Cost.ZERO, drops = loot[m.playerId]?.items ?: emptyList()), title) }
    val involved = garrison.map { it.playerId }.toSet()
    if (won) {
        OutpostT.update({ OutpostT.site eq o.site }) { it[hordes] = o.hordes + 1 }
        changedObjects += o.objectId
        // A defense everybody can win, even with no other player around (E-95).
        garrison.forEach { achievementEvent(it.playerId, AchievementKind.DEFENSE_WIN) }
        garrison.zip(defenders).filter { (_, f) -> f.survivors.isEmpty() }.forEach { (m, _) -> startReturn(m.id, target.x.toDouble(), target.y.toDouble()) }
        giveAllianceGifts(holder, level)
        informAlliance(holder, title, "Die Besatzung hat eine Horde der Stufe $level abgewehrt. Alle Mitglieder erhalten ein Allianzgeschenk.", involved)
        notifyAlliance(holder)
    } else {
        setOutpostOwner(o, null, hordes = 0)
        informAlliance(holder, title, "Eine Horde der Stufe $level hat die Besatzung von ${site.name} besiegt.", involved)
    }
}

// ---------------------------------------------------------------- View

fun Ctx.outpostsView(pid: Long): OutpostsDto {
    val mine = allianceIdOf(pid)
    val names = AllianceT.selectAll().associate { it[AllianceT.id] to (it[AllianceT.tag] to it[AllianceT.name]) }
    val window = battleTime()
    return OutpostsDto(
        battleFrom = window.first, battleUntil = window.last + 1, hordeAt = nextHorde(),
        outposts = outposts().mapNotNull { o ->
            val target = mapObject(o.objectId) ?: return@mapNotNull null
            val garrison = garrisonOf(o.objectId)
            OutpostDto(
                site = o.site, x = target.x, y = target.y, allianceId = o.allianceId, allianceTag = names[o.allianceId]?.first, allianceName = names[o.allianceId]?.second,
                heldSince = if (o.allianceId != null) o.heldSince else 0, threat = rules.outpostThreat(siteOf(o), o.hordes),
                garrisonMarches = garrison.size, garrisonUnits = garrison.sumOf { it.units.toLong() },
                garrison = if (mine != null && o.allianceId == mine) garrison.map { RallyParticipantDto(it.playerId, accountName(it.playerId), it.id, it.units, it.state, it.arriveAt) } else emptyList(),
                lockedUntil = mine?.let { outpostLock(o, it) } ?: 0,
                attacked = mine != null && o.allianceId != null && o.allianceId != mine && attackedInThisBattleTime(o, mine),
            )
        },
    )
}
