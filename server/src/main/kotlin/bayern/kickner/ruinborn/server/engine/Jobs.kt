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
        EventType.ALARM_END -> onAlarmEnd(e.payload.playerId!!)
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
 * zombies never die out for newcomers (E-50). The city and the fields come first, there is the least room for them. A round goes through all
 * tiles of the zone in random order, so it gets full whenever that is possible (E-133).
 */
fun Ctx.onSpawn() {
    placeOutposts()
    settleFinishedHqs()
    announceEndedProtection()
    val nestsDue = nestTimeCame()
    removeRemnants()
    val objects = mapObjects()
    // Most rounds have nothing to do. Then nobody has to know where there is room.
    val ground by lazy { groundFor(objects) }
    val levels = objects.groupBy({ it.kind to it.zone }, { it.level })
    balance.spawn.zones.sortedByDescending { it.zone }.forEach { zs ->
        fun fill(kind: MapObjectKind, range: SpawnRange) {
            if (range.count == 0) return
            val present = levels[kind to zs.zone].orEmpty()
            val perLevel = (range.minLevel..range.maxLevel).associateWith { l -> present.count { it == l } }.toMutableMap()
            // Every level gets its fair share even in a zone that is full, e.g. after an admin lowered the count.
            val fairShare = range.count / perLevel.size
            val need = maxOf(range.count - present.size, perLevel.values.sumOf { (fairShare - it).coerceAtLeast(0) })
            if (need <= 0) return
            val tiles = rules.zoneTiles.getValue(zs.zone).shuffled(random).iterator()
            repeat(need) {
                var spot: Spot? = null
                while (spot == null && tiles.hasNext()) spot = tiles.next().takeIf { (x, y) -> ground.fits(kind, x, y) }
                val (x, y) = spot ?: return
                val rarest = perLevel.values.min()
                val level = perLevel.filterValues { it == rarest }.keys.random(random)
                val res = if (kind == MapObjectKind.FIELD) Resource.entries[random.nextInt(Resource.entries.size)] else null
                changedObjects += MapObjectT.insert {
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
                ground.take(kind, x, y)
            }
        }
        fill(MapObjectKind.FIELD, zs.fields)
        if (nestsDue) fill(MapObjectKind.NEST, zs.nests)
        fill(MapObjectKind.ZOMBIE, zs.zombies)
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

/**
 * Part of the map objects moves every night. Whatever is hunted or gathered respawns anywhere in the zone, so without this
 * everything ends up out of reach of a small group of players after about two months (E-50). Targets of marches stay. Whatever stands wrong,
 * e.g. because somebody was on the way when the landscape changed, moves in any case.
 */
private fun Ctx.moveMapObjects() {
    moveMisplaced()
    val objects = mapObjects()
    val ground = groundFor(objects)
    val targets = marchTargets()
    objects.filter { it.kind in SPAWNED && it.occupiedBy == null && it.id !in targets }
        .filter { random.nextDouble() < balance.spawn.nightlyMoveShare }.forEach { o ->
            // No tiles: left over from a zone that no longer exists after a change of the balance file.
            val (x, y) = ground.randomSpot(o.kind, rules.zoneTiles[o.zone].orEmpty(), random) ?: return@forEach
            ground.free(o)
            ground.take(o.kind, x, y)
            moveObject(o, x, y)
        }
}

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
    rollAlarmWeek()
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

