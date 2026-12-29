package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AllianceTechT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.shared.dto.AllianceTechDto
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.Stat
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

/*
 * Alliance progress through donations (concept section 9, E-39) and badges (E-40).
 */

/** Level and progress of every category of an alliance. Missing rows are level 0. */
fun techState(allianceId: Long): Map<AllianceTech, Pair<Int, Int>> {
    val rows = AllianceTechT.selectAll().where { AllianceTechT.allianceId eq allianceId }
        .associate { it[AllianceTechT.category] to (it[AllianceTechT.level] to it[AllianceTechT.progress]) }
    return AllianceTech.entries.associateWith { rows[it] ?: (0 to 0) }
}

/** Progress levels of the player's alliance, empty without an alliance. */
fun allianceLevels(pid: Long): Map<AllianceTech, Int> =
    membership(pid)?.let { m -> techState(m.allianceId).mapValues { it.value.first } } ?: emptyMap()

/** Member places of an alliance: base plus MEMBERS progress. */
fun Ctx.memberLimit(allianceId: Long): Int = rules.allianceMemberLimit(techState(allianceId).getValue(AllianceTech.MEMBERS).first)

/** Donations the player can still make today. */
fun Ctx.donationsLeft(pid: Long): Int {
    val row = PlayerT.selectAll().where { PlayerT.id eq pid }.firstOrNull() ?: return 0
    val used = if (row[PlayerT.donationDay] == dayKey()) row[PlayerT.donations] else 0
    return (balance.allianceTech.donationsPerDay - used).coerceAtLeast(0)
}

fun Ctx.addBadges(pid: Long, amount: Long) {
    if (amount <= 0) return
    val current = playerOrNull(pid)?.badges ?: return
    PlayerT.update({ PlayerT.id eq pid }) { it[badges] = current + amount }
    dirty(pid)
}

/** Badges from rallies and reinforcements, capped per day (`badges.combatPerDay`). */
fun Ctx.addCombatBadges(pid: Long, amount: Long) = addCappedBadges(pid, amount, balance.badges.combatPerDay, PlayerT.combatBadges)

/** Badges for alliance help. Without the cap, starting, helping and cancelling the same order gave as many as anybody wanted (E-101). */
fun Ctx.addHelpBadges(pid: Long, amount: Long) = addStat(pid, Stat.SUPPORT, addCappedBadges(pid, amount, balance.badges.helpPerDay, PlayerT.helpBadges))

/** [column] counts what the player got on `badge_day`. Returns the badges the limit left over. */
private fun Ctx.addCappedBadges(pid: Long, amount: Long, limit: Long, column: Column<Long>): Long {
    val row = PlayerT.selectAll().where { PlayerT.id eq pid }.firstOrNull() ?: return 0
    val today = dayKey()
    val newDay = row[PlayerT.badgeDay] != today
    if (newDay) PlayerT.update({ PlayerT.id eq pid }) {
        it[badgeDay] = today
        it[combatBadges] = 0
        it[helpBadges] = 0
    }
    val used = if (newDay) 0L else row[column]
    val granted = minOf(amount, limit - used).coerceAtLeast(0)
    if (granted <= 0) return 0
    PlayerT.update({ PlayerT.id eq pid }) { it[column] = used + granted }
    addBadges(pid, granted)
    return granted
}

fun Ctx.allianceTechDtos(allianceId: Long): List<AllianceTechDto> = techState(allianceId).map { (tech, s) ->
    val c = balance.allianceTech.categories.getValue(tech)
    val maxed = s.first >= c.maxLevel
    AllianceTechDto(
        tech, s.first, s.second,
        needed = if (maxed) 0 else c.donationsPerLevel[s.first],
        nextCost = if (maxed) null else rules.donationCost(tech, s.first),
    )
}

/**
 * One donation into [tech]: member only, daily limit not reached, enough resources. A category at its maximum still takes donations,
 * they no longer raise anything but count for badges and "Kamerad" (E-106).
 * The player pays the cost of the current level and gets badges, the category gets one step of progress. When the
 * threshold is reached the level rises; all members are settled first so production before the change keeps the
 * old bonus.
 */
fun Ctx.donate(pid: Long, tech: AllianceTech): Res<Unit> {
    settle(pid)
    val m = membership(pid) ?: return fail(ErrorCode.NOT_IN_ALLIANCE, "Spenden geht nur in einer Allianz.")
    val c = balance.allianceTech.categories.getValue(tech)
    val (level, progress) = techState(m.allianceId).getValue(tech)
    val left = donationsLeft(pid)
    ensure(left > 0, ErrorCode.VALIDATION) { "Du hast heute schon ${balance.allianceTech.donationsPerDay} Mal gespendet." }?.let { return it }
    pay(pid, rules.donationCost(tech, level)).orReturn { return it }
    PlayerT.update({ PlayerT.id eq pid }) {
        it[donationDay] = dayKey()
        it[donations] = balance.allianceTech.donationsPerDay - left + 1
    }
    addBadges(pid, balance.badges.perDonation)
    addStat(pid, Stat.SUPPORT, balance.badges.perDonation)
    // Without other members there is nobody to help (E-95).
    addDaily(pid, DailyTask.COMRADE, 1)
    if (level >= c.maxLevel) {
        notifyAlliance(m.allianceId)
        return OK
    }
    val members = allianceMembers(m.allianceId).map { it.playerId }
    val levelUp = progress + 1 >= c.donationsPerLevel[level]
    if (levelUp) members.forEach { settle(it) }
    AllianceTechT.upsert {
        it[allianceId] = m.allianceId
        it[category] = tech
        it[AllianceTechT.level] = if (levelUp) level + 1 else level
        it[AllianceTechT.progress] = if (levelUp) 0 else progress + 1
    }
    if (levelUp) {
        val title = "Allianz-Fortschritt: ${tech.label()} Stufe ${level + 1}"
        members.forEach { p ->
            addReport(p, SystemReport(title, "Eure Spenden haben ${tech.label()} auf Stufe ${level + 1} gebracht."), title)
            dirty(p)
        }
    }
    notifyAlliance(m.allianceId)
    dirty(pid)
    return OK
}

private fun AllianceTech.label(): String = when (this) {
    AllianceTech.MEMBERS -> "Mitglieder"
    AllianceTech.GATHER -> "Sammeln"
    AllianceTech.PRODUCTION -> "Produktion"
    AllianceTech.ATTACK -> "Angriff"
    AllianceTech.DEFENSE -> "Verteidigung"
}
