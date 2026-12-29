package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AllianceStatT
import bayern.kickner.ruinborn.server.db.PlayerStatT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ReportT
import bayern.kickner.ruinborn.server.db.StatTable
import bayern.kickner.ruinborn.shared.combat.distributeByShare
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.StatDto
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Stat
import bayern.kickner.ruinborn.shared.model.TroopCount
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert

/*
 * Numbers for the rankings and the profile (concept section 11, E-130). Each has a total and a value for the running week.
 */

/** Adds [n] to a number of a player. Defeated units also count for the alliance the player belongs to at that moment. */
fun Ctx.addStat(pid: Long, stat: Stat, n: Long) {
    add(PlayerStatT, pid, stat, n)
    if (stat == Stat.KILLS) allianceIdOf(pid)?.let { add(AllianceStatT, it, stat, n) }
}

/** Everybody who gets the trophy beat the boss. For the alliance it is one boss, however many of its members were there. */
fun Ctx.countBoss(winners: List<Long>) {
    winners.forEach { addStat(it, Stat.BOSSES, 1) }
    winners.mapNotNull { allianceIdOf(it) }.distinct().forEach { add(AllianceStatT, it, Stat.BOSSES, 1) }
}

/** After a fight between players: the units one side lost go to everybody on the other side, by the combat power sent. */
fun Ctx.countKills(side: List<Fighter>, enemies: List<Fighter>) {
    val lost = enemies.sumOf { f -> f.losses.values.sumOf { it.toLong() } }
    side.zip(splitByPower(lost, side.map { rules.power(it.troops) })).forEach { (f, n) -> addStat(f.playerId!!, Stat.KILLS, n) }
}

/** Whoever leaves the alliance starts anew as a helper. The other numbers belong to the player. */
fun Ctx.forgetSupport(pid: Long) {
    PlayerStatT.deleteWhere { (ownerId eq pid) and (stat eq Stat.SUPPORT) }
}

/** [total] split by the combat power sent. What cannot be split goes to the strongest. */
fun splitByPower(total: Long, powers: List<Long>): List<Long> {
    val parts = distributeByShare(total, powers)
    val strongest = powers.indices.maxByOrNull { powers[it] }
    return parts.mapIndexed { i, n -> if (i == strongest) n + total - parts.sum() else n }
}

private fun Ctx.add(table: StatTable, owner: Long, stat: Stat, n: Long, thisWeek: Long = n) {
    if (n <= 0) return
    val week = weekKey()
    val old = table.selectAll().where { (table.ownerId eq owner) and (table.stat eq stat) }.firstOrNull()
    table.upsert {
        it[ownerId] = owner
        it[table.stat] = stat
        it[total] = (old?.get(total) ?: 0) + n
        it[table.week] = week
        it[inWeek] = (old?.takeIf { o -> o[table.week] == week }?.get(inWeek) ?: 0) + thisWeek
    }
}

/** The numbers of all players or alliances, without those at zero. */
fun Ctx.stats(table: StatTable, stat: Stat, week: Boolean): Map<Long, Long> {
    val now = weekKey()
    // Achievements need this total anyway, so it is not kept a second time.
    if (stat == Stat.ZOMBIES && week.not()) return PlayerT.selectAll().associate { it[PlayerT.id] to it[PlayerT.zombiesDefeated] }
    return table.selectAll().where { table.stat eq stat }
        .associate { it[table.ownerId] to if (week.not()) it[table.total] else if (it[table.week] == now) it[table.inWeek] else 0 }
        .filterValues { it > 0 }
}

/** What everybody may see of a player. Help stays inside the alliance. */
fun Ctx.publicStats(p: PlayerRow): List<StatDto> {
    val now = weekKey()
    val rows = PlayerStatT.selectAll().where { PlayerStatT.ownerId eq p.id }.associateBy { it[PlayerStatT.stat] }
    return Stat.entries.filter { it != Stat.SUPPORT }.map { stat ->
        val row = rows[stat]
        val total = if (stat == Stat.ZOMBIES) p.zombiesDefeated else row?.get(PlayerStatT.total) ?: 0
        StatDto(stat, total, row?.takeIf { it[PlayerStatT.week] == now }?.get(PlayerStatT.inWeek) ?: 0)
    }
}

/**
 * The first start with statistics counts defeated units and loot from the battle reports that are still there, up to 30 days back.
 * Alliances start at zero, because no report says who belonged to which one.
 */
fun Ctx.countOldReports() {
    if (metaValue(OLD_REPORTS_KEY) != null) return
    setMeta(OLD_REPORTS_KEY, "1")
    val week = weekKey()
    val sums = mutableMapOf<Pair<Long, Stat>, Pair<Long, Long>>()
    // Player by player: all reports of a large server at once would not fit into its memory.
    val players = PlayerT.select(PlayerT.id).map { it[PlayerT.id] }
    players.asSequence().flatMap { pid -> ReportT.selectAll().where { (ReportT.playerId eq pid) and (ReportT.kind eq ReportKind.BATTLE) }.toList() }.forEach { row ->
        val r = runCatching { storedReport(row[ReportT.payload]).data as BattleReport }.getOrNull() ?: return@forEach
        val pid = row[ReportT.playerId]
        val side = (if (r.isAttacker) r.attackers else r.defenders).filter { it.playerId != null }
        val enemies = (if (r.isAttacker) r.defenders else r.attackers).filter { it.playerId != null }
        if (enemies.isEmpty()) return@forEach
        val lost = enemies.sumOf { p -> p.stacks.sumOf { it.wounded.toLong() + it.dead } }
        val powers = side.map { p -> rules.power(p.stacks.mapNotNull { s -> s.type?.let { TroopCount(it, s.tier, s.before) } }) }
        val kills = side.zip(splitByPower(lost, powers)).filter { it.first.playerId == pid }.sumOf { it.second }
        listOf(Stat.KILLS to kills, Stat.PLUNDER to if (r.isAttacker) r.loot.total else 0L).forEach { (stat, n) ->
            val old = sums[pid to stat] ?: (0L to 0L)
            sums[pid to stat] = old.first + n to old.second + if (weekKey(r.at) == week) n else 0
        }
    }
    sums.forEach { (key, n) -> add(PlayerStatT, key.first, key.second, n.first, n.second) }
}

private const val OLD_REPORTS_KEY = "old_reports_counted"
