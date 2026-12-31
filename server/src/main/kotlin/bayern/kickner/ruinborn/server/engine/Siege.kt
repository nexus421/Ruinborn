package bayern.kickner.ruinborn.server.engine

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.SiegePlayerT
import bayern.kickner.ruinborn.server.db.SiegeRunT
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.rules.MS_PER_SEC
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeReplay
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.laterStart
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

/*
 * The minigame "Zombie-Säuberung". The server decides how a run begins, the phone plays it, and what it is worth comes from the replay the referee makes of
 * the moves outside the engine (`SiegeReferee`). In here only its result is written down, and only what is better counts, so a report may come twice.
 */

/** [at] = when the record was reached, for a tie in the ranking. */
data class SiegePlayerRow(val record: Int = 0, val recordHq: Int = 0, val at: Long = 0, val kills: Long = 0, val found: Set<SiegeFind> = emptySet())

/**
 * An open run. [given] = when the seed of each section was handed out, the first one with the start. [moves] up to step [until] were reported and
 * stay as they are, [kills] are counted already.
 */
class SiegeRunRow(
    val id: Long, val playerId: Long, val mode: SiegeMode, val rules: String, json: String, val given: List<Long>, val moves: String, val until: Int, val held: Int, val kills: Int,
) {
    /** Only for a run with the rules of today. A later version may not be able to read an older one. */
    val config: SiegeConfig by lazy { ApiJson.decodeFromString(SiegeConfig.serializer(), json) }
}

private fun ResultRow.toSiegePlayer(): SiegePlayerRow {
    // A find that no longer exists is left out.
    val found = this[SiegePlayerT.found].split(',').mapNotNull { name -> SiegeFind.entries.firstOrNull { it.name == name } }.toSet()
    return SiegePlayerRow(this[SiegePlayerT.record], this[SiegePlayerT.recordHq], this[SiegePlayerT.recordAt], this[SiegePlayerT.kills], found)
}

fun siegePlayer(pid: Long): SiegePlayerRow = SiegePlayerT.selectAll().where { SiegePlayerT.playerId eq pid }.firstOrNull()?.toSiegePlayer() ?: SiegePlayerRow()

/** Everybody who has a record, by player. Whoever is banned is left out until the ban is over, cheating is the likely reason. */
fun Ctx.siegeRecords(): Map<Long, SiegePlayerRow> {
    val banned = AccountT.selectAll().where { AccountT.bannedUntil greater now }.map { it[AccountT.id] }.toSet()
    return SiegePlayerT.selectAll().where { SiegePlayerT.record greater 0 }.associate { it[SiegePlayerT.playerId] to it.toSiegePlayer() } - banned
}

private fun saveSiegePlayer(pid: Long, p: SiegePlayerRow) {
    SiegePlayerT.upsert {
        it[playerId] = pid
        it[record] = p.record
        it[recordHq] = p.recordHq
        it[recordAt] = p.at
        it[kills] = p.kills
        it[found] = p.found.sortedBy { f -> f.ordinal }.joinToString(",") { f -> f.name }
    }
}

/** The open run [id], `null` if it is over, was replaced or belongs to somebody else. */
fun siegeRun(pid: Long, id: Long): SiegeRunRow? =
    SiegeRunT.selectAll().where { (SiegeRunT.id eq id) and (SiegeRunT.playerId eq pid) and SiegeRunT.result.isNull() }.firstOrNull()?.let { r ->
        SiegeRunRow(
            r[SiegeRunT.id], r[SiegeRunT.playerId], r[SiegeRunT.mode], r[SiegeRunT.rules], r[SiegeRunT.config],
            r[SiegeRunT.given].split(',').map { it.toLong() }, r[SiegeRunT.moves], r[SiegeRunT.until], r[SiegeRunT.held], r[SiegeRunT.kills],
        )
    }

/** How the run [id] ended, `null` if it is open or was replaced. */
private fun siegeResult(pid: Long, id: Long): SiegeResultDto? =
    SiegeRunT.selectAll().where { (SiegeRunT.id eq id) and (SiegeRunT.playerId eq pid) }.firstOrNull()?.get(SiegeRunT.result)?.let { ApiJson.decodeFromString(SiegeResultDto.serializer(), it) }

fun Ctx.siegeDto(pid: Long): SiegeDto = siegePlayer(pid).let { SiegeDto(it.record, it.recordHq, it.kills, it.found, game.siegeRules, alarmDto(pid)) }

/**
 * Begins a run. Everything that decides about it comes from the server. An open run of the same kind is over with it. The player only gets to know
 * the first two sections, so nobody can compute the run beforehand, and a short time without a connection does not matter. An attempt of an alarm
 * has a single seed: its horde is the same every time.
 */
fun Ctx.startSiege(pid: Long, r: SiegeStartRequest): Res<SiegeRunDto> {
    settle(pid)
    val own = siegePlayer(pid)
    val config = when (r.mode) {
        SiegeMode.ENDLESS -> SiegeConfig(random.nextInt(), hqOf(pid), start = if (r.later) laterStart(balance.siege, own.record) else 0, found = own.found, seeds = List(IN_STOCK) { random.nextInt() })
        SiegeMode.ALARM -> nextAttempt(pid, own.found) ?: return fail(ErrorCode.REQUIREMENT_NOT_MET, ALARM_IS_OVER)
    }
    SiegeRunT.deleteWhere { (playerId eq pid) and (mode eq r.mode) }
    val id = SiegeRunT.insert {
        it[playerId] = pid
        it[mode] = r.mode
        it[rules] = game.siegeRules
        it[SiegeRunT.config] = ApiJson.encodeToString(SiegeConfig.serializer(), config)
        it[given] = List(config.sections) { now }.joinToString(",")
        it[moves] = ""
        it[until] = 0
        it[held] = 0
        it[kills] = 0
    }[SiegeRunT.id]
    return ok(SiegeRunDto(id, game.siegeRules, config))
}

private const val ALARM_IS_OVER = "Der Zombieangriff ist schon vorbei."

/** Sections the player knows beyond the current one. */
private const val IN_STOCK = 1

/** Sections whose seeds were handed out. A run with a single seed is one long section. */
private val SiegeConfig.sections: Int get() = 1 + seeds.orEmpty().size

/** Clocks and timers are never quite exact. */
private const val TOLERANCE_MS = 5_000L

/** [done] goes farther than what was reported so far. */
private fun SiegeRunRow.isBefore(done: SiegeRun): Boolean = done.step > until || done.step == until && done.moves.size > SiegeMoves.decode(moves).orEmpty().size

/** What was reported stays as it was: [done] goes on from there. A shorter report that arrives late is a part of it. */
private fun SiegeRunRow.goesOnWith(done: SiegeRun): Boolean {
    val known = SiegeMoves.decode(moves).orEmpty()
    val (short, long) = if (isBefore(done)) known to done.moves else done.moves to known
    return long.size >= short.size && long.subList(0, short.size) == short && long.drop(short.size).all { it.at >= minOf(until, done.step) }
}

/** Nobody can begin a section before its seed was handed out, and nobody plays faster than the app. */
private fun Ctx.couldBePlayed(run: SiegeRunRow, done: SiegeRun): Boolean = done.sectionSteps.withIndex().all { (i, from) ->
    (done.step - from) * MS_PER_SEC <= (now - run.given[i] + TOLERANCE_MS) * TICKS * balance.siege.maxSpeed
}

/** The run with the seeds the player may know after [held] waves. */
private fun Ctx.withNextSections(config: SiegeConfig, held: Int): SiegeConfig {
    val known = config.seeds ?: return config
    val done = (held - config.start).coerceAtLeast(0) / balance.siege.findEvery
    return config.copy(seeds = known + List((done + IN_STOCK - known.size).coerceAtLeast(0)) { random.nextInt() })
}

/**
 * Writes down what the replay [played] of a run has shown. Without one the run no longer exists, or it was begun with other rules, and it is refused.
 * A run that cannot be played to the end counts as far as it goes and is over. Its result stays until the next one begins: if the answer gets lost, the
 * app asks again and has to hear the same, not that the run is gone.
 */
fun Ctx.reportSiege(pid: Long, id: Long, played: SiegeReplay?, r: SiegeReportRequest): Res<SiegeResultDto> {
    siegeResult(pid, id)?.let { return ok(it) }
    val run = siegeRun(pid, id) ?: return fail(ErrorCode.NOT_FOUND, "Dieser Lauf wurde durch einen neueren ersetzt.")
    val done = played?.run
    if (run.rules != game.siegeRules || done == null) return fail(ErrorCode.REQUIREMENT_NOT_MET, "Die Regeln haben sich geändert, dieser Lauf ist beendet.")
    ensure(run.goesOnWith(done), ErrorCode.REQUIREMENT_NOT_MET) {
        KLogger.warn("Siege") { "Spieler $pid, Lauf $id: Die Züge bis Schritt ${run.until} sind andere als die gemeldeten" }
        "Dieser Lauf passt nicht zu dem, was schon gemeldet ist."
    }?.let { return it }
    // Not final: honest players only get here if a clock was changed, and for everybody else waiting is all it takes.
    ensure(couldBePlayed(run, done), ErrorCode.RATE_LIMITED) {
        KLogger.warn("Siege") { "Spieler $pid, Lauf $id: Schritt ${done.step} kommt früher, als man spielen kann" }
        "So schnell kann niemand spielen. Es wird später noch einmal gemeldet."
    }?.let { return it }
    // Too late: the horde was in the base already.
    if (run.mode == SiegeMode.ALARM) ensure(alarmRow(pid)?.outcome == null, ErrorCode.REQUIREMENT_NOT_MET) { ALARM_IS_OVER }?.let { return it }
    if (played.clean.not() || r.held != done.held) {
        KLogger.warn("Siege") { "Spieler $pid, Lauf $id, Schritt ${done.step} von ${r.until}: App ${r.held} Wellen, Server ${done.held}" + if (played.clean) "" else ", Züge gehen nicht auf" }
    }
    val own = siegePlayer(pid)
    val beaten = maxOf(run.kills, done.stats.kills)
    val kills = own.kills + beaten - run.kills
    val discovered = done.discovered(kills) - own.found
    val newRecord = run.mode == SiegeMode.ENDLESS && done.held > own.record
    val best = if (newRecord) own.copy(record = done.held, recordHq = run.config.hq, at = now) else own
    val after = best.copy(kills = kills, found = own.found + discovered)
    if (after != own) {
        saveSiegePlayer(pid, after)
        dirty(pid)
    }
    val over = r.over || played.clean.not() || done.end != null
    if (over) {
        val alarm = if (run.mode == SiegeMode.ALARM) attemptOver(pid, won = done.end == SiegeEnd.WON) else null
        val result = SiegeResultDto(done.held, over, after.record, newRecord, discovered, alarm = alarm)
        SiegeRunT.update({ SiegeRunT.id eq id }) {
            it[SiegeRunT.result] = ApiJson.encodeToString(SiegeResultDto.serializer(), result)
            it[moves] = ""
        }
        return ok(result)
    }
    val config = withNextSections(run.config, done.held)
    val given = run.given + List(config.sections - run.given.size) { now }
    SiegeRunT.update({ SiegeRunT.id eq id }) {
        it[SiegeRunT.config] = ApiJson.encodeToString(SiegeConfig.serializer(), config)
        it[SiegeRunT.given] = given.joinToString(",")
        if (run.isBefore(done)) {
            it[moves] = SiegeMoves.encode(done.moves)
            it[until] = done.step
        }
        it[held] = maxOf(run.held, done.held)
        it[SiegeRunT.kills] = beaten
    }
    return ok(SiegeResultDto(done.held, over, after.record, newRecord, discovered, config.seeds.orEmpty()))
}
