package bayern.kickner.ruinborn.server.engine

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.server.db.SiegeAlarmT
import bayern.kickner.ruinborn.server.db.SiegeRunT
import bayern.kickner.ruinborn.shared.combat.distributeByShare
import bayern.kickner.ruinborn.shared.dto.AlarmDto
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.MS_PER_SEC
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.alarmLives
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/*
 * The weekly alarm (concept section 8, E-160 to E-162): a horde stands before the gate, and whoever holds it off in the minigame gets a gift. The
 * week is rolled with the daily reset like that of the boss, but for a player nothing happens before the first tap of the day. An attempt is a run of
 * the minigame, see `Siege.kt`.
 */

/** The alarm of a week: [day] 1 = Monday, [plan] = index into `siege.alarm.list`. */
data class AlarmWeek(val day: Int, val plan: Int)

/** The latest alarm of a player. It keeps its [plan] and its 24 hours when a new week begins. */
class AlarmRow(val week: String, val plan: Int, val endsAt: Long, val attempts: Int, val outcome: SiegeEnd?, val wounded: Long)

fun alarmRow(pid: Long): AlarmRow? = SiegeAlarmT.selectAll().where { SiegeAlarmT.playerId eq pid }.firstOrNull()?.let {
    AlarmRow(it[SiegeAlarmT.week], it[SiegeAlarmT.plan], it[SiegeAlarmT.endsAt], it[SiegeAlarmT.attempts], it[SiegeAlarmT.outcome], it[SiegeAlarmT.wounded])
}

// ---------------------------------------------------------------- The week

private fun meta(key: String): String? = ServerMetaT.selectAll().where { ServerMetaT.key eq key }.firstOrNull()?.get(ServerMetaT.value)

private fun Ctx.thisMonday(): LocalDate = LocalDate.parse(dayKey()).let(::mondayOf)
private fun mondayOf(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** What was rolled for the week that begins on [monday], `null` if it has no alarm. */
fun Ctx.alarmWeek(monday: LocalDate = thisMonday()): AlarmWeek? {
    val (week, day, plan) = meta(ALARM_WEEK_KEY)?.split(":")?.takeIf { it.size == 3 } ?: return null
    return AlarmWeek(day.toInt(), plan.toInt()).takeIf { week == monday.toString() && it.day > 0 && it.plan in balance.siege.alarm.list.indices }
}

/** At the daily reset, once per week. The first week a server hears of alarms stays without one: nobody should get one in the middle of it. */
fun Ctx.rollAlarmWeek(monday: LocalDate = thisMonday()) {
    val known = meta(ALARM_WEEK_KEY)
    if (known?.substringBefore(":") == monday.toString()) return
    if (known == null) return setMeta(ALARM_WEEK_KEY, "$monday:0:0")
    val days = (1..7).toList()
    val day = (days - bossDays(monday)).ifEmpty { days }.random(random)
    // All plans in random order before one of them comes again.
    val left = meta(ALARM_ORDER_KEY).orEmpty().split(",").mapNotNull { it.toIntOrNull() }.filter { it in balance.siege.alarm.list.indices }
        .ifEmpty { balance.siege.alarm.list.indices.shuffled(random) }
    setMeta(ALARM_WEEK_KEY, "$monday:$day:${left.first()}")
    setMeta(ALARM_ORDER_KEY, left.drop(1).joinToString(","))
}

/** `monday:day:plan`, day 0 = none. */
internal const val ALARM_WEEK_KEY = "alarm_week"

/** Plans that are still to come. */
private const val ALARM_ORDER_KEY = "alarm_order"

// ---------------------------------------------------------------- Beginning

/** The alarm of this week that waits for the first tap of the player. */
private fun Ctx.waitingAlarm(pid: Long): AlarmWeek? {
    val a = alarmWeek() ?: return null
    if (LocalDate.parse(dayKey()).dayOfWeek.value < a.day || hqOf(pid) < balance.siege.alarm.fromHq) return null
    val last = alarmRow(pid) ?: return a
    return a.takeIf { last.outcome != null && last.week != thisMonday().toString() }
}

/** What the player sees of it. The state never tells beforehand when one comes, and which horde only after it began. */
fun Ctx.alarmDto(pid: Long): AlarmDto? {
    if (waitingAlarm(pid) != null) return AlarmDto(waiting = true)
    val a = alarmRow(pid)?.takeIf { it.outcome == null || it.week == thisMonday().toString() } ?: return null
    val plan = balance.siege.alarm.list.getOrNull(a.plan) ?: return null
    val lives = alarmLives(balance.siege, hqOf(pid), buildings(pid).levelOf(BuildingType.WALL))
    return AlarmDto(false, plan.theme, plan.seed, a.endsAt, lives, a.attempts, a.outcome, a.wounded)
}

/** The player is there. A tap that comes a moment too late or twice is no error, it just changes nothing. */
fun Ctx.openAlarm(pid: Long): Res<Unit> {
    settle(pid)
    waitingAlarm(pid)?.let { beginAlarm(pid, it.plan) }
    return OK
}

/** Begins an alarm right now, also in the middle of another one. */
internal fun Ctx.beginAlarm(pid: Long, plan: Int) {
    val end = now + (balance.siege.alarm.hours * MS_PER_HOUR).toLong()
    SiegeAlarmT.upsert {
        it[playerId] = pid
        it[week] = thisMonday().toString()
        it[SiegeAlarmT.plan] = plan
        it[startedAt] = now
        it[endsAt] = end
        it[attempts] = 0
        it[outcome] = null
        it[wounded] = 0
    }
    SiegeRunT.deleteWhere { (playerId eq pid) and (mode eq SiegeMode.ALARM) }
    scheduleAlarmEnd(pid, end)
    dirty(pid)
}

private fun Ctx.scheduleAlarmEnd(pid: Long, at: Long) {
    cancelEvents(EventType.ALARM_END) { it.playerId == pid }
    schedule(EventType.ALARM_END, at, EventPayload(playerId = pid))
}

/** How an attempt begins that is started right now, and counts it. `null` if there is no alarm to win any more. */
internal fun Ctx.nextAttempt(pid: Long, found: Set<SiegeFind>): SiegeConfig? {
    val a = alarmRow(pid)?.takeIf { it.outcome == null && now < it.endsAt } ?: return null
    val alarm = balance.siege.alarm
    val plan = alarm.list.getOrNull(a.plan) ?: return null
    val hq = hqOf(pid)
    val strengths = plan.strengths()
    SiegeAlarmT.update({ SiegeAlarmT.playerId eq pid }) { it[attempts] = a.attempts + 1 }
    dirty(pid)
    return SiegeConfig(
        plan.seed, hq, SiegeMode.ALARM, theme = plan.theme, found = found, strength = strengths[(hq - alarm.fromHq).coerceIn(strengths.indices)], wall = buildings(pid).levelOf(BuildingType.WALL),
    )
}

// ---------------------------------------------------------------- End

/** The 24 hours are over. Whoever began an attempt in time may finish it. */
fun Ctx.onAlarmEnd(pid: Long) {
    val a = alarmRow(pid)?.takeIf { it.outcome == null } ?: return
    val last = a.endsAt + graceMs
    val open = SiegeRunT.selectAll().where { (SiegeRunT.playerId eq pid) and (SiegeRunT.mode eq SiegeMode.ALARM) and SiegeRunT.result.isNull() }.any()
    if (open && now < last) scheduleAlarmEnd(pid, last) else settleAlarm(pid, won = false)
}

private val Ctx.graceMs: Long get() = (balance.siege.alarm.graceMin * 60 * MS_PER_SEC).toLong()

/** An attempt is over. A lost one only matters if there cannot be another one. Returns how the alarm ended, `null` = it goes on. */
internal fun Ctx.attemptOver(pid: Long, won: Boolean): SiegeEnd? {
    val a = alarmRow(pid) ?: return null
    if (won || now >= a.endsAt) settleAlarm(pid, won)
    return alarmRow(pid)?.outcome
}

/** The one place that decides about an alarm. Whatever comes second changes nothing. */
private fun Ctx.settleAlarm(pid: Long, won: Boolean) {
    val a = alarmRow(pid)?.takeIf { it.outcome == null } ?: return
    if (a.plan !in balance.siege.alarm.list.indices) {
        // The horde no longer exists since the admin has changed the list. Nobody could see or win it, so nobody loses it.
        cancelEvents(EventType.ALARM_END) { it.playerId == pid }
        SiegeAlarmT.deleteWhere { playerId eq pid }
        return dirty(pid)
    }
    settle(pid)
    val hurt = if (won) 0L else woundByAlarm(pid)
    SiegeAlarmT.update({ SiegeAlarmT.playerId eq pid }) {
        it[outcome] = if (won) SiegeEnd.WON else SiegeEnd.LOST
        it[wounded] = hurt
    }
    cancelEvents(EventType.ALARM_END) { it.playerId == pid }
    if (won) {
        grantRewards(pid, rules.alarmGift(hqOf(pid)))
        addReport(pid, SystemReport("Zombieangriff abgewehrt", "Du hast die Horde aufgehalten. Dein Geschenk liegt im Inventar."), "Zombieangriff abgewehrt")
    } else {
        val text = when (hurt) {
            0L -> "Verwundet wurde niemand."
            1L -> "Eine deiner Einheiten wurde verwundet und liegt im Lazarett. Niemand ist gestorben."
            else -> "$hurt deiner Einheiten wurden verwundet und liegen im Lazarett. Niemand ist gestorben."
        }
        addReport(pid, SystemReport("Die Horde war in deiner Basis", text), "Die Horde war in deiner Basis")
    }
    KLogger.info("Alarm") { "Spieler $pid: " + if (won) "geschafft" else "verloren, $hurt Verwundete" }
    dirty(pid)
}

/** Takes the wounded from home, by share of every type and tier. What rounding leaves over comes one by one from the largest groups. */
private fun Ctx.woundByAlarm(pid: Long): Long {
    val home = homeTroops(pid)
    val atHome = home.sumOf { it.count.toLong() }
    val healthy = atHome + marchesOf(pid).sumOf { m -> m.troops.sumOf { it.count.toLong() } } + upgrading(pid).sumOf { it.count.toLong() }
    val total = rules.alarmWounded(healthy, atHome, marchSizeOf(pid), hospitalCapacityOf(pid) - woundedTotal(pid))
    if (total <= 0) return 0
    val hurt = distributeByShare(total, home.map { it.count.toLong() }).toLongArray()
    var left = total - hurt.sum()
    val largestFirst = home.indices.sortedByDescending { home[it].count }
    while (left > 0) largestFirst.forEach { i ->
        if (left > 0 && hurt[i] < home[i].count) {
            hurt[i]++
            left--
        }
    }
    home.forEachIndexed { i, t -> changeTroops(pid, t.type, t.tier, -hurt[i].toInt(), hurt[i].toInt()) }
    return total
}

/** Nobody could play while the server was off for [ms], so every running alarm ends so much later. */
internal fun Ctx.delayAlarms(ms: Long) {
    if (ms <= 0) return
    val events = game.events.all().filter { it.type == EventType.ALARM_END }.associate { it.payload.playerId to it.dueAt }
    SiegeAlarmT.selectAll().where { SiegeAlarmT.outcome.isNull() }.toList().forEach { row ->
        val pid = row[SiegeAlarmT.playerId]
        val end = row[SiegeAlarmT.endsAt] + ms
        SiegeAlarmT.update({ SiegeAlarmT.playerId eq pid }) { it[endsAt] = end }
        scheduleAlarmEnd(pid, events[pid]?.plus(ms) ?: end)
        dirty(pid)
    }
}
