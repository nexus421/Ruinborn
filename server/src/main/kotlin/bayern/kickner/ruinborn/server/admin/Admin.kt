package bayern.kickner.ruinborn.server.admin

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.AuditLogT
import bayern.kickner.ruinborn.server.db.ChatMessageT
import bayern.kickner.ruinborn.server.db.ChatReportT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.server.engine.AccountRow
import bayern.kickner.ruinborn.server.engine.Ctx
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.MAX_COUNT
import bayern.kickner.ruinborn.server.engine.PERMANENT_UNTIL
import bayern.kickner.ruinborn.server.engine.beginAlarm
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.accountName
import bayern.kickner.ruinborn.server.engine.activateShield
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.addReport
import bayern.kickner.ruinborn.server.engine.allPlayerIds
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.allianceTag
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.createInvite
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.deleteChat
import bayern.kickner.ruinborn.server.engine.fail
import bayern.kickner.ruinborn.server.engine.formatTime
import bayern.kickner.ruinborn.server.engine.giftToAll
import bayern.kickner.ruinborn.server.engine.hqOf
import bayern.kickner.ruinborn.server.engine.inviteList
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openChatReports
import bayern.kickner.ruinborn.server.engine.orReturn
import bayern.kickner.ruinborn.server.engine.playerOrNull
import bayern.kickner.ruinborn.server.engine.powerOf
import bayern.kickner.ruinborn.server.engine.refreshAdmins
import bayern.kickner.ruinborn.server.engine.refreshOnMap
import bayern.kickner.ruinborn.server.engine.resettle
import bayern.kickner.ruinborn.server.engine.revokeInvite
import bayern.kickner.ruinborn.server.engine.serverCodeActive
import bayern.kickner.ruinborn.server.engine.setServerCodeActive
import bayern.kickner.ruinborn.server.engine.setTimerEnd
import bayern.kickner.ruinborn.server.engine.settle
import bayern.kickner.ruinborn.server.engine.systemChat
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AdminDto
import bayern.kickner.ruinborn.shared.dto.AdminPlayerDto
import bayern.kickner.ruinborn.shared.dto.InviteCreateRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.Validation
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** A parsed admin command from the chat, e.g. `/ban Max 7d Beleidigung`. */
data class AdminCommand(val name: String, val args: List<String>, val raw: String) {
    companion object {
        fun parse(text: String): AdminCommand? {
            if (text.startsWith("/").not()) return null
            val parts = text.trim().removePrefix("/").split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            return AdminCommand(parts.first().lowercase(), parts.drop(1), text.trim())
        }
    }
}

/** Duration in the format `30m`, `12h`, `7d` or `perm`. perm yields a duration until the year 9999, a number beyond it is invalid. */
fun parseDuration(s: String, now: Long): Long? {
    if (s.equals("perm", ignoreCase = true)) return PERMANENT_UNTIL - now
    val m = Regex("^(\\d+)([mhd])$").matchEntire(s.lowercase()) ?: return null
    val n = m.groupValues[1].toLongOrNull() ?: return null
    val unit = when (m.groupValues[2]) {
        "m" -> 60_000L
        "h" -> MS_PER_HOUR
        else -> MS_PER_DAY
    }
    return if (n in 1..(PERMANENT_UNTIL - now) / unit) n * unit else null
}

const val ADMIN_HELP = "Befehle: /ban <name> <dauer> [grund], /unban <name>, /mute <name> <dauer>, /unmute <name>, /del <id>, " +
    "/rename <alt> <neu>, /password <name> <neues-passwort>, /gift <item> <anzahl> [text], /announce <text>, /reports, /resolve <id>" +
    " – Dauer: 30m, 12h, 7d oder perm."

internal fun Ctx.audit(adminId: Long, action: String, target: String?, details: String?) {
    AuditLogT.insert {
        it[AuditLogT.adminId] = adminId
        it[AuditLogT.action] = action
        it[AuditLogT.target] = target
        it[AuditLogT.details] = details
        it[createdAt] = now
    }
}

/**
 * Executes an admin command and returns the system message for the admin. `/password` arrives with an already
 * computed hash ([passwordHash]) because hashing never runs in the engine. The audit log never stores a password.
 */
fun Ctx.adminCommand(adminId: Long, cmd: AdminCommand, passwordHash: String? = null): Res<String> {
    fun target(i: Int) = cmd.args.getOrNull(i)?.let { accountByName(it) }
    fun missing() = fail(ErrorCode.VALIDATION, "Ungültige Angaben. $ADMIN_HELP")
    return when (cmd.name) {
        "ban" -> {
            val acc = target(0) ?: return missing()
            val dur = cmd.args.getOrNull(1)?.let { parseDuration(it, now) } ?: return missing()
            val reason = cmd.args.drop(2).joinToString(" ").ifBlank { null }
            if (acc.id == adminId) return fail(ErrorCode.VALIDATION, "Du kannst dich nicht selbst sperren.")
            val until = now + dur
            AccountT.update({ AccountT.id eq acc.id }) {
                it[bannedUntil] = until
                it[bannedAt] = now
                it[banReason] = reason
            }
            SessionT.deleteWhere { SessionT.accountId eq acc.id }
            endSessions(acc.id, "Sperre")
            // Without game progress there is no base to protect: after "new world" until the next login.
            if (playerOrNull(acc.id) != null) activateShield(acc.id, dur, "Sperrschild")
            audit(adminId, "ban", acc.username, "${cmd.args.getOrNull(1)} ${reason ?: ""}".trim())
            ok("${acc.username} ist gesperrt bis ${formatTime(until)}.")
        }
        "unban" -> {
            val acc = target(0) ?: return missing()
            AccountT.update({ AccountT.id eq acc.id }) {
                // "Ended now" instead of 0: the 120 days until deletion count from the unban (E-37).
                it[bannedUntil] = now
                it[banReason] = null
            }
            if (playerOrNull(acc.id)?.shieldUntil == acc.bannedUntil) {
                PlayerT.update({ PlayerT.id eq acc.id }) { it[shieldUntil] = now }
                cancelEvents(EventType.SHIELD_END) { it.playerId == acc.id }
                changedObjects += listOfNotNull(baseOf(acc.id)?.id)
                dirty(acc.id)
            }
            audit(adminId, "unban", acc.username, null)
            ok("Sperre von ${acc.username} aufgehoben.")
        }
        "mute" -> {
            val acc = target(0) ?: return missing()
            val dur = cmd.args.getOrNull(1)?.let { parseDuration(it, now) } ?: return missing()
            AccountT.update({ AccountT.id eq acc.id }) { it[mutedUntil] = now + dur }
            audit(adminId, "mute", acc.username, cmd.args.getOrNull(1))
            ok("${acc.username} darf bis ${formatTime(now + dur)} nicht schreiben.")
        }
        "unmute" -> {
            val acc = target(0) ?: return missing()
            AccountT.update({ AccountT.id eq acc.id }) { it[mutedUntil] = 0 }
            audit(adminId, "unmute", acc.username, null)
            ok("${acc.username} darf wieder schreiben.")
        }
        "del" -> {
            val id = cmd.args.getOrNull(0)?.toLongOrNull() ?: return missing()
            deleteChat(id).let { if (it is kotnexlib.ResultOf2.Failure) return it }
            audit(adminId, "del", id.toString(), null)
            ok("Nachricht $id gelöscht.")
        }
        "rename" -> {
            val acc = target(0) ?: return missing()
            val newName = cmd.args.getOrNull(1) ?: return missing()
            Validation.username(newName)?.let { return fail(ErrorCode.VALIDATION, it) }
            // Admins are listed by name in config.json. Renamed, the old name would make whoever takes it an admin.
            if (config.isAdmin(acc.username)) return fail(ErrorCode.VALIDATION, "${acc.username} steht als Admin in der Serverkonfiguration und kann nicht umbenannt werden.")
            val other = accountByName(newName)
            if (other != null && other.id != acc.id) return fail(ErrorCode.NAME_TAKEN, "Der Name ist bereits vergeben.")
            AccountT.update({ AccountT.id eq acc.id }) { it[username] = newName }
            refreshOnMap(acc.id)
            dirty(acc.id)
            audit(adminId, "rename", acc.username, newName)
            ok("${acc.username} heißt jetzt $newName.")
        }
        "password" -> {
            val acc = target(0) ?: return missing()
            val hash = passwordHash ?: return missing()
            AccountT.update({ AccountT.id eq acc.id }) { it[pwHash] = hash }
            SessionT.deleteWhere { SessionT.accountId eq acc.id }
            endSessions(acc.id, "Passwort geändert")
            audit(adminId, "password", acc.username, null)
            ok("Neues Passwort für ${acc.username} gesetzt, alle Sitzungen beendet.")
        }
        "gift" -> {
            val item = cmd.args.getOrNull(0)?.let { runCatching { ItemId.valueOf(it.uppercase()) }.getOrNull() } ?: return missing()
            val n = cmd.args.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..MAX_COUNT } ?: return missing()
            val text = cmd.args.drop(2).joinToString(" ").ifBlank { null }
            val receivers = giftToAll(item, n, text)
            audit(adminId, "gift", null, "$n × $item an $receivers Konten${text?.let { ": $it" } ?: ""}")
            ok("$n × $item an alle $receivers Konten verschenkt.")
        }
        "announce" -> {
            val text = cmd.raw.removePrefix("/").trim().removePrefix(cmd.name).trim()
            if (text.isBlank()) return missing()
            allPlayerIds().forEach { addReport(it, SystemReport("Durchsage", text), "Durchsage: ${text.take(40)}") }
            broadcast(WsEvent.Notice(text))
            systemChat(text)
            audit(adminId, "announce", null, text)
            ok("Durchsage gesendet.")
        }
        "reports" -> {
            val open = openChatReports().map { "#${it.id} Nachricht ${it.messageId} von ${it.senderName} (gemeldet von ${it.reporterName}): ${it.text.take(60)}" }
            ok(if (open.isEmpty()) "Keine offenen Meldungen." else open.joinToString("\n"))
        }
        "resolve" -> {
            val id = cmd.args.getOrNull(0)?.toLongOrNull() ?: return missing()
            val n = ChatReportT.update({ ChatReportT.id eq id }) { it[resolved] = true }
            if (n == 0) return fail(ErrorCode.NOT_FOUND, "Meldung $id nicht gefunden.")
            refreshAdmins()
            audit(adminId, "resolve", id.toString(), null)
            ok("Meldung $id erledigt.")
        }
        "give", "res", "finish", "alarm" -> {
            if (config.devMode.not()) return fail(ErrorCode.FORBIDDEN, "Nur im Entwicklungsmodus verfügbar.")
            val acc = target(0) ?: return missing()
            settle(acc.id)
            val msg = when (cmd.name) {
                "give" -> {
                    val item = cmd.args.getOrNull(1)?.let { runCatching { ItemId.valueOf(it.uppercase()) }.getOrNull() } ?: return missing()
                    val n = cmd.args.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 } ?: return missing()
                    addItem(acc.id, item, n)
                    "$n × $item an ${acc.username}."
                }
                "res" -> {
                    val v = cmd.args.drop(1).mapNotNull { it.toLongOrNull() }
                    if (v.size != 3 || v.any { it < 0 }) return missing()
                    credit(acc.id, Cost(v[0], v[1], v[2]))
                    "Ressourcen an ${acc.username} gutgeschrieben."
                }
                "alarm" -> {
                    val list = balance.siege.alarm.list
                    val plan = cmd.args.getOrNull(1)?.let { kind -> list.indexOfFirst { it.theme.name.equals(kind, ignoreCase = true) } } ?: 0
                    if (plan < 0) return missing()
                    beginAlarm(acc.id, plan)
                    "Zombieangriff „${list[plan].theme}“ für ${acc.username}."
                }
                else -> {
                    timers(acc.id).forEach { setTimerEnd(it.id, now) }
                    resettle(acc.id)
                    "Alle Timer von ${acc.username} sind fertig."
                }
            }
            dirty(acc.id)
            audit(adminId, cmd.name, acc.username, cmd.args.drop(1).joinToString(" "))
            ok(msg)
        }
        "help" -> ok(ADMIN_HELP)
        else -> fail(ErrorCode.VALIDATION, "Unbekannter Befehl. $ADMIN_HELP")
    }
}

// ---------------------------------------------------------------- Panel in the app (E-71)

/** Everything the administration panel shows. */
fun Ctx.adminView(): AdminDto = AdminDto(
    serverUrl = config.publicUrl,
    serverCode = config.inviteCode,
    serverCodeActive = serverCodeActive(),
    invites = inviteList(),
    players = AccountT.selectAll().map { row ->
        val id = row[AccountT.id]
        // After "new world" an account has no game progress until the next login.
        val p = playerOrNull(id)
        AdminPlayerDto(
            id = id, name = row[AccountT.username], role = row[AccountT.role], hqLevel = if (p == null) 0 else hqOf(id), power = if (p == null) 0 else powerOf(id),
            allianceTag = allianceIdOf(id)?.let { allianceTag(it) }, createdAt = row[AccountT.createdAt], lastActiveAt = p?.lastActiveAt ?: row[AccountT.lastLoginAt],
            bannedUntil = row[AccountT.bannedUntil], banReason = row[AccountT.banReason], mutedUntil = row[AccountT.mutedUntil],
        )
    }.sortedByDescending { it.lastActiveAt },
    reports = openChatReports(),
    maxPlayers = config.maxPlayers,
)

fun Ctx.adminCreateInvite(admin: AccountRow, req: InviteCreateRequest): Res<AdminDto> {
    val code = createInvite(admin.username, req).orReturn { return it }
    audit(admin.id, "invite", code, listOfNotNull(req.note.trim().ifBlank { null }, req.maxUses?.let { "$it Personen" }, req.days?.let { "$it Tage" }).joinToString(", "))
    return ok(adminView())
}

fun Ctx.adminRevokeInvite(adminId: Long, code: String): Res<AdminDto> {
    revokeInvite(code).orReturn { return it }
    audit(adminId, "invite-revoke", code, null)
    return ok(adminView())
}

fun Ctx.adminServerCode(adminId: Long, active: Boolean): Res<AdminDto> {
    setServerCodeActive(active)
    audit(adminId, "server-code", null, if (active) "an" else "aus")
    return ok(adminView())
}
