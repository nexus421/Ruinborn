package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.AllianceGiftT
import bayern.kickner.ruinborn.server.db.AllianceMemberT
import bayern.kickner.ruinborn.server.db.AllianceRequestT
import bayern.kickner.ruinborn.server.db.AllianceStatT
import bayern.kickner.ruinborn.server.db.AllianceT
import bayern.kickner.ruinborn.server.db.ChatMessageT
import bayern.kickner.ruinborn.server.db.PlayerStatT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ReportT
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.AllianceDetailDto
import bayern.kickner.ruinborn.shared.dto.AllianceMemberDto
import bayern.kickner.ruinborn.shared.dto.AllianceRequestDto
import bayern.kickner.ruinborn.shared.dto.AllianceSummaryDto
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.dto.GiftDto
import bayern.kickner.ruinborn.shared.dto.HelpRequestDto
import bayern.kickner.ruinborn.shared.dto.PlayerProfileDto
import bayern.kickner.ruinborn.shared.dto.Pos
import bayern.kickner.ruinborn.shared.dto.RankingDto
import bayern.kickner.ruinborn.shared.dto.RankingEntryDto
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.Stat
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

// Read queries. They use the read-only connection (except where they write, see comment).

fun Ctx.chatHistory(pid: Long, apiChannel: String, before: Long?, limit: Int): Res<List<ChatMessageDto>> {
    val channel = channelKey(pid, apiChannel).orReturn { return it }
    val n = limit.coerceIn(1, balance.chat.pageSize)
    val (names, frames) = chatDirectory()
    val rows = ChatMessageT.selectAll()
        .where { if (before != null) (ChatMessageT.channel eq channel) and (ChatMessageT.id less before) else ChatMessageT.channel eq channel }
        .orderBy(ChatMessageT.id, SortOrder.DESC).limit(n).toList()
    return ok(rows.map { chatDto(it, names, frames) }.reversed())
}

fun storedReport(text: String): StoredReport = ApiJson.decodeFromString(StoredReport.serializer(), text)

fun reportList(pid: Long, before: Long?, limit: Int): List<ReportDto> =
    ReportT.selectAll()
        .where { if (before != null) (ReportT.playerId eq pid) and (ReportT.id less before) else ReportT.playerId eq pid }
        .orderBy(ReportT.id, SortOrder.DESC).limit(limit).map {
            ReportDto(it[ReportT.id], it[ReportT.kind], it[ReportT.createdAt], it[ReportT.read], storedReport(it[ReportT.payload]).title)
        }

/** Single report. Marks it as read (writes, therefore goes through the engine). */
fun Ctx.openReport(pid: Long, id: Long): Res<ReportDto> {
    val row = ReportT.selectAll().where { (ReportT.id eq id) and (ReportT.playerId eq pid) }.firstOrNull()
        ?: return fail(ErrorCode.NOT_FOUND, "Bericht nicht gefunden.")
    if (row[ReportT.read].not()) {
        ReportT.update({ ReportT.id eq id }) { it[read] = true }
        dirty(pid)
    }
    val s = storedReport(row[ReportT.payload])
    return ok(ReportDto(id, row[ReportT.kind], row[ReportT.createdAt], true, s.title, s.data))
}

fun Ctx.deleteReport(pid: Long, id: Long): Res<Unit> {
    val n = ReportT.deleteWhere { (ReportT.id eq id) and (playerId eq pid) }
    ensure(n > 0, ErrorCode.NOT_FOUND) { "Bericht nicht gefunden." }?.let { return it }
    dirty(pid)
    return OK
}

/** Marks all reports as read (convenience for the client). */
fun Ctx.markAllReportsRead(pid: Long): Res<Unit> {
    ReportT.update({ (ReportT.playerId eq pid) and (ReportT.read eq false) }) { it[read] = true }
    dirty(pid)
    return OK
}

// ---------------------------------------------------------------- Alliances

private fun Ctx.allianceSummary(row: org.jetbrains.exposed.v1.core.ResultRow, viewer: Long?): AllianceSummaryDto {
    val id = row[AllianceT.id]
    val members = allianceMembers(id)
    val requested = viewer != null && AllianceRequestT.selectAll().where { (AllianceRequestT.allianceId eq id) and (AllianceRequestT.playerId eq viewer) }.empty().not()
    return AllianceSummaryDto(
        id, row[AllianceT.name], row[AllianceT.tag], members.size, members.sumOf { powerOf(it.playerId) }, row[AllianceT.joinMode],
        accountName(row[AllianceT.leaderId]), requested, memberLimit(id),
    )
}

fun Ctx.searchAlliances(viewer: Long, query: String?): List<AllianceSummaryDto> {
    val q = query?.trim()?.lowercase().orEmpty()
    return AllianceT.selectAll().filter { q.isEmpty() || q in it[AllianceT.name].lowercase() || q in it[AllianceT.tag].lowercase() }
        .map { allianceSummary(it, viewer) }.sortedByDescending { it.power }
}

fun Ctx.allianceDetail(viewer: Long, id: Long): Res<AllianceDetailDto> {
    val row = AllianceT.selectAll().where { AllianceT.id eq id }.firstOrNull() ?: return fail(ErrorCode.NOT_FOUND, "Allianz nicht gefunden.")
    // When the members of another alliance are away is the best time to attack them, so nobody else gets to know it (E-109).
    val own = allianceIdOf(viewer) == id
    val members = allianceMembers(id).map { m ->
        val p = playerOrNull(m.playerId)
        AllianceMemberDto(m.playerId, accountName(m.playerId), m.rank, powerOf(m.playerId), hqOf(m.playerId), p?.lastActiveAt?.takeIf { own } ?: 0, p?.frame ?: balance.cosmetics.defaultFrame)
    }.sortedWith(compareBy<AllianceMemberDto> { it.rank.ordinal }.thenByDescending { it.power })
    return ok(AllianceDetailDto(
        allianceSummary(row, viewer), row[AllianceT.description], row[AllianceT.createdAt], members,
        allianceTechDtos(row[AllianceT.id]), memberLimit(row[AllianceT.id]),
    ))
}

/** Requests the player can answer, 0 for members (E-113). */
fun Ctx.openRequestCount(pid: Long): Int = allianceRequests(pid).let { if (it is ResultOf2.Success) it.value.size else 0 }

fun Ctx.allianceRequests(pid: Long): Res<List<AllianceRequestDto>> {
    val m = membership(pid) ?: return fail(ErrorCode.NOT_IN_ALLIANCE, "Du bist in keiner Allianz.")
    ensure(m.rank != AllianceRank.MEMBER, ErrorCode.FORBIDDEN) { "Nur Anführer und Offiziere." }?.let { return it }
    val limit = now - rules.daysMs(balance.alliance.requestExpiryDays)
    return ok(AllianceRequestT.selectAll().where { (AllianceRequestT.allianceId eq m.allianceId) and (AllianceRequestT.createdAt greater limit) }.map {
        val p = it[AllianceRequestT.playerId]
        AllianceRequestDto(p, accountName(p), hqOf(p), powerOf(p), it[AllianceRequestT.createdAt])
    })
}

fun Ctx.helpRequests(pid: Long): Res<List<HelpRequestDto>> {
    membership(pid) ?: return fail(ErrorCode.NOT_IN_ALLIANCE, "Du bist in keiner Allianz.")
    return ok(helpList(pid).map { HelpRequestDto(it.id, it.playerId, accountName(it.playerId), it.kind, it.target, it.helpCount, it.helpMax, it.endsAt) })
}

fun Ctx.giftList(pid: Long): List<GiftDto> =
    AllianceGiftT.selectAll().where { (AllianceGiftT.playerId eq pid) and (AllianceGiftT.claimed eq false) and (AllianceGiftT.expiresAt greater now) }
        .map { GiftDto(it[AllianceGiftT.id], it[AllianceGiftT.level], it[AllianceGiftT.createdAt], it[AllianceGiftT.expiresAt]) }

// ---------------------------------------------------------------- Rankings and profile

/** See [RankingDto.kind]. Who has nothing yet only stands in the rankings by power and by beaten zombies. */
fun Ctx.ranking(viewer: Long, kind: String): Res<RankingDto> {
    val week = kind.endsWith(WEEK)
    val name = kind.removeSuffix(WEEK)
    val forAlliances = name.startsWith(ALLIANCE)
    val stat = Stat.entries.firstOrNull { it.name.lowercase() == name.removePrefix(ALLIANCE) }
    val members = AllianceMemberT.selectAll().associate { it[AllianceMemberT.playerId] to it[AllianceMemberT.allianceId] }
    val records = if (kind == SIEGE) siegeRecords() else emptyMap()
    val values: Map<Long, Long> = when {
        kind == SIEGE -> records.mapValues { it.value.record.toLong() }
        kind == "player-power" -> allPlayerIds().associateWith { powerOf(it) }
        kind == "alliance-power" -> AllianceT.selectAll().map { it[AllianceT.id] }.associateWith { id -> allianceMembers(id).sumOf { powerOf(it.playerId) } }
        stat == null || forAlliances && stat.forAlliances.not() -> return fail(ErrorCode.NOT_FOUND, "Unbekannte Rangliste.")
        forAlliances -> stats(AllianceStatT, stat, week)
        stat == Stat.SUPPORT -> {
            val own = members[viewer] ?: return fail(ErrorCode.NOT_IN_ALLIANCE, "Diese Rangliste gibt es nur in einer Allianz.")
            stats(PlayerStatT, stat, week).filterKeys { members[it] == own }
        }
        else -> stats(PlayerStatT, stat, week)
    }
    val alliances = AllianceT.selectAll().associateBy { it[AllianceT.id] }
    val frames = PlayerT.selectAll().associate { it[PlayerT.id] to it[PlayerT.frame] }
    val names = AccountT.selectAll().associate { it[AccountT.id] to it[AccountT.username] }
    val ranked = values.map { (id, value) ->
        if (forAlliances) RankingEntryDto(0, id, alliances.getValue(id)[AllianceT.name], value, alliances.getValue(id)[AllianceT.tag])
        else RankingEntryDto(0, id, names[id] ?: "?", value, members[id]?.let { alliances.getValue(it)[AllianceT.tag] }, frames[id], records[id]?.recordHq)
        // The same number of waves: whoever had it first stands in front.
    }.sortedWith(compareByDescending<RankingEntryDto> { it.value }.thenBy { records[it.id]?.at ?: 0 }.thenBy { it.name.lowercase() }).mapIndexed { i, e -> e.copy(rank = i + 1) }
    val ownId = if (forAlliances) members[viewer] else viewer
    return ok(RankingDto(kind, ranked.take(balance.rankings.topN), ranked.firstOrNull { it.id == ownId }))
}

private const val WEEK = "-week"
private const val ALLIANCE = "alliance-"
private const val SIEGE = "siege"

fun Ctx.profile(id: Long): Res<PlayerProfileDto> {
    val p = playerOrNull(id) ?: return fail(ErrorCode.NOT_FOUND, "Spieler nicht gefunden.")
    val acc = accountById(id)!!
    val aid = allianceIdOf(id)
    val a = aid?.let { AllianceT.selectAll().where { AllianceT.id eq it }.firstOrNull() }
    val base = baseOf(id)
    val siege = siegePlayer(id)
    return ok(
        PlayerProfileDto(
            id, acc.username, aid, a?.get(AllianceT.tag), a?.get(AllianceT.name), powerOf(id), hqOf(id), p.skin, p.frame,
            p.zombiesDefeated, base?.let { Pos(it.x, it.y) }, acc.createdAt, publicStats(p), siege.record, siege.recordHq,
        ),
    )
}

fun Ctx.equipCosmetics(pid: Long, skin: bayern.kickner.ruinborn.shared.model.Cosmetic?, frame: bayern.kickner.ruinborn.shared.model.Cosmetic?): Res<Unit> {
    val unlocked = unlockedCosmetics(pid)
    if (skin != null) {
        ensure(skin.isSkin && skin in unlocked, ErrorCode.VALIDATION) { "Dieser Basis-Skin ist nicht freigeschaltet." }?.let { return it }
        PlayerT.update({ PlayerT.id eq pid }) { it[PlayerT.skin] = skin }
        changedObjects += listOfNotNull(baseOf(pid)?.id)
    }
    if (frame != null) {
        ensure(frame.isSkin.not() && frame in unlocked, ErrorCode.VALIDATION) { "Dieser Profilrahmen ist nicht freigeschaltet." }?.let { return it }
        PlayerT.update({ PlayerT.id eq pid }) { it[PlayerT.frame] = frame }
    }
    dirty(pid)
    return OK
}
