package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.AllianceT
import bayern.kickner.ruinborn.server.db.AuditLogT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

/*
 * Account deletion after long inactivity (concept section 11, E-37). Dead bases must not stay on the map forever.
 */

/**
 * Start of the inactivity period that leads to deletion: the last login, but for a temporary ban its end, for a
 * permanent ban its start. A banned player cannot log in, so the ban must not count as inactivity.
 */
fun Ctx.deletionReference(pid: Long): Long {
    val acc = accountById(pid) ?: return now
    // Without game progress nobody knows the last visit any more, so the period starts over with the new world (E-91).
    val active = playerOrNull(pid)?.lastActiveAt ?: maxOf(acc.lastLoginAt, worldSince())
    return when {
        acc.bannedUntil >= PERMANENT_UNTIL -> maxOf(active, acc.bannedAt)
        acc.bannedUntil > 0 -> maxOf(active, acc.bannedUntil)
        else -> active
    }
}

/** The first nightly cleanup that found an account without game progress. A new world empties `server_meta`, so it gets a time of its own. */
private fun Ctx.worldSince(): Long =
    ServerMetaT.selectAll().where { ServerMetaT.key eq WORLD_SINCE_KEY }.firstOrNull()?.get(ServerMetaT.value)?.toLongOrNull() ?: now.also { since ->
        ServerMetaT.upsert {
            it[key] = WORLD_SINCE_KEY
            it[value] = since.toString()
        }
    }

private const val WORLD_SINCE_KEY = "world_since"

/** A normal restart is not worth a change. */
private const val MIN_DOWNTIME_MS = MS_PER_HOUR

/**
 * Nobody could log in while the server was off for [ms], so this time must not count as inactivity (E-118). Moves everything that
 * offline shields, leaders and the deletion are measured by, before the overdue jobs run. The end of a running ban stays. Alarms run for a day only,
 * so for them every minute counts.
 */
fun Ctx.skipDowntime(ms: Long) {
    delayAlarms(ms)
    if (ms < MIN_DOWNTIME_MS) return
    PlayerT.selectAll().toList().forEach { row ->
        PlayerT.update({ PlayerT.id eq row[PlayerT.id] }) {
            it[lastActiveAt] = row[PlayerT.lastActiveAt] + ms
            if (row[PlayerT.offlineUntil] != 0L) it[offlineUntil] = row[PlayerT.offlineUntil] + ms
        }
    }
    AccountT.selectAll().toList().forEach { row ->
        AccountT.update({ AccountT.id eq row[AccountT.id] }) {
            it[lastLoginAt] = row[AccountT.lastLoginAt] + ms
            if (row[AccountT.bannedAt] != 0L) it[bannedAt] = row[AccountT.bannedAt] + ms
            if (row[AccountT.bannedUntil] in 1..now) it[bannedUntil] = minOf(now, row[AccountT.bannedUntil] + ms)
        }
    }
    ServerMetaT.selectAll().where { ServerMetaT.key eq WORLD_SINCE_KEY }.firstOrNull()?.get(ServerMetaT.value)?.toLongOrNull()?.let { since ->
        ServerMetaT.update({ ServerMetaT.key eq WORLD_SINCE_KEY }) { it[value] = (since + ms).toString() }
    }
}

/** Deletes every account whose inactivity period is over. Admins from `config.json` are never deleted. */
fun Ctx.deleteInactiveAccounts() {
    val limit = now - rules.daysMs(balance.protection.deleteAfterDays)
    // All accounts, not only those with game progress: after a new world the others would keep their places forever.
    AccountT.selectAll().map { it[AccountT.id] }
        .filter { pid -> config.isAdmin(accountName(pid)).not() && deletionReference(pid) < limit }
        .forEach { deleteAccount(it, "inaktiv") }
}

/**
 * The player deletes the own account (E-70). The handler has checked the password, [typedName] must be the player name.
 * Not for admins: with the name free again the next player to register with it would be an admin.
 */
fun Ctx.deleteOwnAccount(pid: Long, typedName: String): Res<Unit> {
    val acc = accountById(pid) ?: return fail(ErrorCode.NOT_FOUND, "Das Konto gibt es nicht mehr.")
    ensure(acc.role != Role.ADMIN && config.isAdmin(acc.username).not(), ErrorCode.FORBIDDEN) { "Admin-Konten lassen sich nicht in der App löschen." }?.let { return it }
    ensure(typedName.trim().equals(acc.username, ignoreCase = true), ErrorCode.VALIDATION) { "Der Name stimmt nicht mit deinem Spielernamen überein." }?.let { return it }
    endSessions(pid, "Konto gelöscht")
    deleteAccount(pid, "vom Spieler gelöscht")
    return OK
}

/**
 * Deletes an account with everything that belongs to it. Before the rows go (cascades), the alliance gets a new
 * leader or is dissolved, rallies led by the player are cancelled, other players' marches hosted by or travelling
 * with the player return home, own marches and their events disappear and fields are freed.
 */
fun Ctx.deleteAccount(pid: Long, reason: String) {
    val name = accountName(pid)
    val lastActive = playerOrNull(pid)?.lastActiveAt ?: accountById(pid)?.lastLoginAt ?: 0L
    settle(pid)
    membership(pid)?.let { m ->
        val others = allianceMembers(m.allianceId).filter { it.playerId != pid }
        if (m.rank == AllianceRank.LEADER && others.isNotEmpty()) {
            val best = (others.filter { it.rank == AllianceRank.OFFICER }.ifEmpty { others })
                .maxBy { playerOrNull(it.playerId)?.lastActiveAt ?: 0L }
            setRank(best.playerId, AllianceRank.LEADER)
            AllianceT.update({ AllianceT.id eq m.allianceId }) { it[leaderId] = best.playerId }
        }
        leaveEffects(pid, m.allianceId)
        if (others.isEmpty()) deleteAlliance(m.allianceId)
    }
    // Rallies the player leads that are already on the way: the other participants turn back.
    RallyT.selectAll().where { RallyT.leaderId eq pid }.forEach { r ->
        val rallyId = r[RallyT.id]
        rallyMarches(rallyId).filter { it.playerId != pid && it.state != MarchState.RETURNING }.forEach { mr ->
            val (x, y) = mr.positionAt(now)
            startReturn(mr.id, x, y, if (mr.state == MarchState.OUTBOUND) now - mr.departAt else null)
        }
        RallyT.update({ RallyT.id eq rallyId }) { it[state] = RallyState.CANCELLED }
    }
    // Other players' marches stationed at or heading for this base as host go home.
    allMarches().filter { it.hostId == pid && it.playerId != pid && it.state != MarchState.RETURNING }.forEach { mr ->
        val (x, y) = mr.positionAt(now)
        startReturn(mr.id, x, y, if (mr.state == MarchState.OUTBOUND) now - mr.departAt else null)
    }
    marchesOf(pid).forEach { mr ->
        MapObjectT.selectAll().where { MapObjectT.occupiedBy eq mr.id }.forEach { changedObjects += it[MapObjectT.id] }
        MapObjectT.update({ MapObjectT.occupiedBy eq mr.id }) { it[occupiedBy] = null }
        cancelMarchEvents(mr.id)
        MarchT.deleteWhere { MarchT.id eq mr.id }
        removedMarches += mr.id
    }
    EventType.entries.forEach { type -> cancelEvents(type) { it.playerId == pid } }
    baseOf(pid)?.let { removedObjects += it.id }
    AuditLogT.insert {
        it[adminId] = null
        it[action] = "delete"
        it[target] = name
        it[details] = "$reason, letzte Aktivität ${formatTime(lastActive)}"
        it[createdAt] = now
    }
    SessionT.deleteWhere { SessionT.accountId eq pid }
    AccountT.deleteWhere { AccountT.id eq pid }
}
