package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.AllianceGiftT
import bayern.kickner.ruinborn.server.db.AllianceRequestT
import bayern.kickner.ruinborn.server.db.ChatMessageT
import bayern.kickner.ruinborn.server.db.DailyProgressT
import bayern.kickner.ruinborn.server.db.DefenseLossT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ProcessedRequestT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.server.db.ReportT
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.server.db.TimerT
import bayern.kickner.ruinborn.shared.balance.SpawnRange
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.MS_PER_SEC
import java.time.Instant
import java.time.LocalTime
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

// ---------------------------------------------------------------- Event dispatch

fun Ctx.handleEvent(e: ScheduledEvent) {
    when (e.type) {
        EventType.MARCH_ARRIVE -> onMarchArrive(e.payload.marchId!!, e.payload.rallyId)
        EventType.MARCH_HOME -> onMarchHome(e.payload.marchId!!)
        EventType.GATHER_END -> onGatherEnd(e.payload.marchId!!)
        EventType.RALLY_LAUNCH -> onRallyLaunch(e.payload.rallyId!!)
        EventType.SHIELD_END -> onShieldEnd(e.payload.playerId!!)
        EventType.SPAWN -> onSpawn()
        EventType.DAILY_RESET -> onDailyReset()
        // Made up for after a downtime it still shows the state of today, so it gets today's name (E-90).
        EventType.BACKUP -> game.backupTrigger(game.clock.now())
        EventType.CLEANUP -> onCleanup()
        EventType.HORDE -> onHorde()
        EventType.BOSS_START -> onBossStart()
        EventType.BOSS_END -> onBossEnd()
    }
    if (e.type.recurring) scheduleNextRecurring(e.type, e.dueAt)
}

private fun Ctx.localTimeOf(type: EventType): LocalTime = when (type) {
    EventType.DAILY_RESET -> config.resetTime
    EventType.BACKUP -> LocalTime.parse(config.backupTime)
    EventType.CLEANUP -> LocalTime.parse(config.cleanupTime)
    else -> error("$type ist kein täglicher Job")
}

/** First scheduling of a recurring event. The spawn runs immediately so the map is populated. */
fun Ctx.scheduleFirstRecurring(type: EventType) {
    val due = when (type) {
        EventType.SPAWN -> now
        EventType.HORDE -> nextHorde()
        else -> GameTime.nextOccurrence(now, config.zone, localTimeOf(type))
    }
    schedule(type, due)
}

/**
 * Recurring events reschedule themselves. Spawn every 5 min real time (after downtime not once for every
 * missed round), the weekly horde and the backup likewise. The other daily jobs at the next local time after the due time.
 */
fun Ctx.scheduleNextRecurring(type: EventType, dueAt: Long) {
    val next = when (type) {
        EventType.SPAWN -> maxOf(dueAt + balance.spawn.intervalSec * 1000, game.clock.now())
        EventType.HORDE -> nextHorde(maxOf(dueAt, game.clock.now()))
        EventType.BACKUP -> GameTime.nextOccurrence(maxOf(dueAt, game.clock.now()), config.zone, localTimeOf(type))
        else -> GameTime.nextOccurrence(dueAt, config.zone, localTimeOf(type))
    }
    schedule(type, next)
}

// ---------------------------------------------------------------- Spawn

/**
 * Fills each zone and object type up to the target count. New objects get the level that is rarest in the zone, so weak
 * zombies never die out for newcomers (E-50). Skips after `maxAttempts` failed attempts.
 */
fun Ctx.onSpawn() {
    placeOutposts()
    settleFinishedHqs()
    announceEndedProtection()
    val nestsDue = nestTimeCame()
    removeRemnants()
    val objects = MapObjectT.selectAll().toList()
    val occupied = objects.map { it[MapObjectT.x] to it[MapObjectT.y] }.toHashSet()
    val levels = objects.groupBy({ it[MapObjectT.kind] to it[MapObjectT.zone] }, { it[MapObjectT.level] })
    val zoneTiles = zoneTiles()
    balance.spawn.zones.forEach { zs ->
        val tiles = zoneTiles.getValue(zs.zone)
        fun fill(kind: MapObjectKind, range: SpawnRange) {
            if (range.count == 0) return
            val present = levels[kind to zs.zone].orEmpty()
            val perLevel = (range.minLevel..range.maxLevel).associateWith { l -> present.count { it == l } }.toMutableMap()
            // Every level gets its fair share even in a zone that is full, e.g. after an admin lowered the count.
            val fairShare = range.count / perLevel.size
            val need = maxOf(range.count - present.size, perLevel.values.sumOf { (fairShare - it).coerceAtLeast(0) })
            repeat(need) {
                var placed = false
                var attempts = 0
                while (placed.not() && attempts < balance.spawn.maxAttempts) {
                    attempts++
                    val (x, y) = tiles[random.nextInt(tiles.size)]
                    if ((x to y) in occupied) continue
                    val rarest = perLevel.values.min()
                    val level = perLevel.filterValues { it == rarest }.keys.random(random)
                    val res = if (kind == MapObjectKind.FIELD) Resource.entries[random.nextInt(Resource.entries.size)] else null
                    val id = MapObjectT.insert {
                        it[MapObjectT.kind] = kind
                        it[MapObjectT.x] = x
                        it[MapObjectT.y] = y
                        it[zone] = zs.zone
                        it[MapObjectT.level] = level
                        it[resType] = res
                        it[amount] = if (res != null) rules.fieldStock(level, res) else 0
                        it[playerId] = null
                        it[occupiedBy] = null
                    }[MapObjectT.id]
                    perLevel[level] = rarest + 1
                    occupied += x to y
                    changedObjects += id
                    placed = true
                }
            }
        }
        fill(MapObjectKind.ZOMBIE, zs.zombies)
        if (nestsDue) fill(MapObjectKind.NEST, zs.nests)
        fill(MapObjectKind.FIELD, zs.fields)
    }
}

/**
 * An HQ level decides whether others may attack a base, and the map shows it to everybody. So it must not wait until the
 * player comes back (E-92).
 */
private fun Ctx.settleFinishedHqs() {
    TimerT.selectAll().where { (TimerT.kind eq TimerKind.BUILD) and (TimerT.target eq Plot.HQ.name) and (TimerT.endsAt lessEq now) }
        .map { it[TimerT.playerId] }.forEach { settle(it) }
}

/**
 * New nests come at fixed times, every `spawn.nestEveryHours` from midnight on (E-108). `true` once after each of them, also if the server
 * was off at that time, and for a new world.
 */
private fun Ctx.nestTimeCame(): Boolean {
    val local = Instant.ofEpochMilli(now).atZone(config.zone)
    val slot = "${local.toLocalDate()}/${local.hour / balance.spawn.nestEveryHours}"
    if (ServerMetaT.selectAll().where { ServerMetaT.key eq NEST_TIME_KEY }.firstOrNull()?.get(ServerMetaT.value) == slot) return false
    ServerMetaT.upsert {
        it[key] = NEST_TIME_KEY
        it[value] = slot
    }
    return true
}

/** Remains count towards the target number of their zone, so without this they keep fresh fields from appearing (E-119). */
private fun Ctx.removeRemnants() {
    val targets = MarchT.selectAll().where { MarchT.state eq MarchState.OUTBOUND }.mapNotNull { it[MarchT.targetId] }.toHashSet()
    MapObjectT.selectAll().where { MapObjectT.kind eq MapObjectKind.FIELD }.map { it.toMapObject() }
        .filter { it.occupiedBy == null && it.id !in targets && rules.isRemnant(it.level, it.resType!!, it.amount) }.forEach { o ->
            MapObjectT.deleteWhere { MapObjectT.id eq o.id }
            removedObjects += o.id
        }
}

private const val NEST_TIME_KEY = "nest_time"

/** Beginner protection and offline shield run out without anybody doing something. Open maps have to know (E-109). */
private fun Ctx.announceEndedProtection() {
    val since = now - balance.spawn.intervalSec * MS_PER_SEC
    PlayerT.selectAll().filter { row -> listOf(row[PlayerT.protectionUntil], row[PlayerT.offlineUntil]).any { it > since && it <= now } }
        .forEach { row -> changedObjects += listOfNotNull(baseOf(row[PlayerT.id])?.id) }
}

internal fun Ctx.zoneTiles(): Map<Int, List<Pair<Int, Int>>> = (1..3).associateWith { z ->
    buildList { for (x in 0 until balance.map.width) for (y in 0 until balance.map.height) if (rules.zoneOf(x, y) == z) add(x to y) }
}

/**
 * Part of the map objects moves every night. Whatever is hunted or gathered respawns anywhere in the zone, so without this
 * everything ends up out of reach of a small group of players after about two months (E-50). Targets of marches stay.
 */
private fun Ctx.moveMapObjects() {
    val targets = MarchT.selectAll().mapNotNull { it[MarchT.targetId] }.toHashSet()
    RallyT.selectAll().where { RallyT.state inList listOf(RallyState.WAITING, RallyState.MARCHING) }.forEach { targets += it[RallyT.targetId] }
    val objects = MapObjectT.selectAll().map { it.toMapObject() }
    val occupied = objects.map { it.x to it.y }.toHashSet()
    val zoneTiles = zoneTiles()
    objects.filter { it.kind !in STAYING && it.occupiedBy == null && it.id !in targets }
        .filter { random.nextDouble() < balance.spawn.nightlyMoveShare }.forEach { o ->
            val tiles = zoneTiles.getValue(o.zone)
            // Left over from a zone that no longer exists after a change of the balance file.
            if (tiles.isEmpty()) return@forEach
            val (nx, ny) = (1..balance.spawn.maxAttempts).firstNotNullOfOrNull { tiles[random.nextInt(tiles.size)].takeIf { it !in occupied } } ?: return@forEach
            MapObjectT.update({ MapObjectT.id eq o.id }) { it[x] = nx; it[y] = ny }
            occupied -= o.x to o.y
            occupied += nx to ny
            changedObjects += o.id
        }
}

private val STAYING = setOf(MapObjectKind.BASE, MapObjectKind.OUTPOST, MapObjectKind.BOSS)

// ---------------------------------------------------------------- Daily reset

fun Ctx.onDailyReset() {
    val ids = allPlayerIds()
    ids.forEach { settle(it) }
    // Offline shield after 7 days without login, until the next login, at most 60 days after it (E-37).
    val inactiveLimit = now - rules.daysMs(balance.protection.inactivityDays)
    PlayerT.selectAll().where { (PlayerT.lastActiveAt less inactiveLimit) and (PlayerT.offlineUntil eq 0L) }.forEach { row ->
        val until = row[PlayerT.lastActiveAt] + rules.daysMs(balance.protection.offlineShieldDays)
        if (until > now) PlayerT.update({ PlayerT.id eq row[PlayerT.id] }) { it[offlineUntil] = until }
    }
    transferInactiveLeaders()
    giveYearGift()
    moveMapObjects()
    planBoss()
    ids.forEach { dirty(it) }
    changedObjects += MapObjectT.selectAll().where { MapObjectT.kind eq MapObjectKind.BASE }.map { it[MapObjectT.id] }
}

// ---------------------------------------------------------------- Cleanup

fun Ctx.onCleanup() {
    val reportLimit = now - rules.daysMs(balance.reports.retentionDays)
    ReportT.deleteWhere { createdAt less reportLimit }
    val chatLimit = now - rules.daysMs(balance.chat.historyDays)
    ChatMessageT.deleteWhere { createdAt less chatLimit }
    SessionT.deleteWhere { expiresAt lessEq now }
    val requestLimit = now - rules.daysMs(balance.alliance.requestExpiryDays)
    AllianceRequestT.deleteWhere { createdAt less requestLimit }
    AllianceGiftT.deleteWhere { expiresAt lessEq now }
    ProcessedRequestT.deleteWhere { createdAt less (now - 24 * MS_PER_HOUR) }
    DefenseLossT.deleteWhere { at less (now - rules.hoursMs(balance.protection.recoveryWindowHours)) }
    val today = dayKey()
    DailyProgressT.deleteWhere { day neq today }
    // Kept for a day: an alliance has one attack per outpost and battle time.
    RallyT.deleteWhere { (state inList listOf(RallyState.DONE, RallyState.CANCELLED)) and (launchAt less (now - 24 * MS_PER_HOUR)) }
    deleteInactiveAccounts()
    game.lastChatAt.clear()
}

