package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.InviteCodeT
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.shared.dto.InviteCreateRequest
import bayern.kickner.ruinborn.shared.dto.InviteDto
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.Validation
import java.security.MessageDigest
import java.security.SecureRandom
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

/*
 * Invite codes (concept section 11, E-71): the code from `config.json`, valid until an admin switches it off, and codes
 * created in the app with a number of uses and an expiry.
 */

/** Present in `server_meta` while the code from `config.json` is switched off. Survives a new world. */
const val SERVER_CODE_OFF_KEY = "server_code_off"

fun serverCodeActive(): Boolean = ServerMetaT.selectAll().where { ServerMetaT.key eq SERVER_CODE_OFF_KEY }.firstOrNull()?.get(ServerMetaT.value) != "1"

fun setServerCodeActive(active: Boolean) {
    ServerMetaT.upsert {
        it[key] = SERVER_CODE_OFF_KEY
        it[value] = if (active) "0" else "1"
    }
}

private val codeRandom = SecureRandom()

/** Without characters that are easy to confuse when typing: 0/O, 1/I/L. */
private const val CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
private const val CODE_GROUPS = 3
private const val CODE_GROUP_SIZE = 4

/** A new code such as `K7QX-M2RT-9HDC` (about 59 bits). */
private fun newInviteCode(): String =
    List(CODE_GROUPS) { List(CODE_GROUP_SIZE) { CODE_CHARS[codeRandom.nextInt(CODE_CHARS.length)] }.joinToString("") }.joinToString("-")

private fun ResultRow.usesUp(): Boolean = this[InviteCodeT.maxUses]?.let { this[InviteCodeT.uses] >= it } ?: false

private fun ResultRow.expired(now: Long): Boolean = this[InviteCodeT.expiresAt]?.let { it <= now } ?: false

/**
 * Checks what a player typed at the registration. Returns the created code or `null` for the code from `config.json`.
 * Created codes may be typed in lower case.
 */
fun Ctx.checkInvite(input: String): Res<String?> {
    val typed = input.trim()
    val isServerCode = MessageDigest.isEqual(typed.toByteArray(), config.inviteCode.toByteArray())
    if (isServerCode && serverCodeActive()) return ok(null)
    val row = InviteCodeT.selectAll().where { InviteCodeT.code eq typed.uppercase() }.firstOrNull()
    ensure(row != null && row[InviteCodeT.revoked].not(), ErrorCode.INVALID_INVITE) { "Der Einladungscode ist falsch oder gesperrt." }?.let { return it }
    ensure(row!!.expired(now).not(), ErrorCode.INVALID_INVITE) { "Der Einladungscode ist abgelaufen." }?.let { return it }
    ensure(row.usesUp().not(), ErrorCode.INVALID_INVITE) { "Der Einladungscode ist schon aufgebraucht." }?.let { return it }
    return ok(row[InviteCodeT.code])
}

/** Counts a registration with a created code. */
fun useInvite(code: String) {
    val uses = InviteCodeT.selectAll().where { InviteCodeT.code eq code }.first()[InviteCodeT.uses]
    InviteCodeT.update({ InviteCodeT.code eq code }) { it[InviteCodeT.uses] = uses + 1 }
}

fun Ctx.createInvite(adminName: String, req: InviteCreateRequest): Res<String> {
    val note = req.note.trim()
    Validation.invite(note, req.maxUses, req.days)?.let { return fail(ErrorCode.VALIDATION, it) }
    val code = generateSequence { newInviteCode() }.first { c -> InviteCodeT.selectAll().where { InviteCodeT.code eq c }.empty() }
    InviteCodeT.insert {
        it[InviteCodeT.code] = code
        it[InviteCodeT.note] = note
        it[maxUses] = req.maxUses
        it[uses] = 0
        it[expiresAt] = req.days?.let { d -> now + d * MS_PER_DAY }
        it[revoked] = false
        it[createdAt] = now
        it[createdBy] = adminName
    }
    return ok(code)
}

fun Ctx.revokeInvite(code: String): Res<Unit> {
    val n = InviteCodeT.update({ InviteCodeT.code eq code }) { it[revoked] = true }
    ensure(n > 0, ErrorCode.NOT_FOUND) { "Den Einladungscode gibt es nicht." }?.let { return it }
    return OK
}

/** All created codes, newest first. */
fun Ctx.inviteList(): List<InviteDto> {
    val players = AccountT.selectAll().filter { it[AccountT.inviteCode] != null }.groupBy({ it[AccountT.inviteCode]!! }, { it[AccountT.username] })
    return InviteCodeT.selectAll().sortedByDescending { it[InviteCodeT.createdAt] }.map { r ->
        InviteDto(
            code = r[InviteCodeT.code], note = r[InviteCodeT.note], maxUses = r[InviteCodeT.maxUses], uses = r[InviteCodeT.uses],
            expiresAt = r[InviteCodeT.expiresAt], revoked = r[InviteCodeT.revoked], createdAt = r[InviteCodeT.createdAt],
            createdBy = r[InviteCodeT.createdBy], players = players[r[InviteCodeT.code]].orEmpty().sorted(),
            active = r[InviteCodeT.revoked].not() && r.expired(now).not() && r.usesUp().not(),
        )
    }
}
