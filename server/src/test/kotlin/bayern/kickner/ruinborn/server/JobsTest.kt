package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AllianceGiftT
import bayern.kickner.ruinborn.server.db.AllianceRequestT
import bayern.kickner.ruinborn.server.db.ChatMessageT
import bayern.kickner.ruinborn.server.db.DailyProgressT
import bayern.kickner.ruinborn.server.db.DefenseLossT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.ProcessedRequestT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.server.db.ReportT
import bayern.kickner.ruinborn.server.db.ScheduledEventT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.MapObjectRow
import bayern.kickner.ruinborn.server.engine.addReport
import bayern.kickner.ruinborn.server.engine.buildings
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.dayKey
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.items
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onCleanup
import bayern.kickner.ruinborn.server.engine.onDailyReset
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.toMapObject
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** What the server does on its own: filling the map, moving it at night, cleaning up. */
class JobsTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun objects() = w.exec { ok(MapObjectT.selectAll().map { it.toMapObject() }) }

    @Test
    fun mapIsFilledEvenlyAndRefills() {
        val rules = w.app.game.rules
        fun check(all: List<MapObjectRow>) {
            assertEquals(all.size, all.map { it.x to it.y }.toSet().size, "nie zwei Objekte auf einem Feld")
            w.balance.spawn.zones.forEach { z ->
                mapOf(MapObjectKind.ZOMBIE to z.zombies, MapObjectKind.NEST to z.nests, MapObjectKind.FIELD to z.fields).forEach { (kind, range) ->
                    val here = all.filter { it.kind == kind && it.zone == z.zone }
                    assertEquals(range.count, here.size, "$kind in Zone ${z.zone}")
                    assertTrue(here.all { rules.zoneOf(it.x, it.y) == z.zone && it.level in range.minLevel..range.maxLevel })
                    if (range.count > 0) (range.minLevel..range.maxLevel).map { l -> here.count { it.level == l } }.let { n -> assertTrue(n.max() - n.min() <= 1, "$kind je Stufe: $n") }
                }
            }
            val fields = all.filter { it.kind == MapObjectKind.FIELD }
            fields.forEach { assertEquals(rules.fieldStock(it.level, it.resType!!), it.amount) }
            assertEquals(Resource.entries.toSet(), fields.map { it.resType }.toSet())
            assertTrue(all.filter { it.kind != MapObjectKind.FIELD }.all { it.resType == null && it.amount == 0L })
        }
        check(objects())
        // Everything of the lowest zombie level and half of the fields are gone.
        val gone = objects().filter { it.kind == MapObjectKind.ZOMBIE && it.level == 1 || it.kind == MapObjectKind.FIELD && it.id % 2 == 0L }.map { it.id }
        w.run { MapObjectT.deleteWhere { MapObjectT.id inList gone } }
        w.advance(w.balance.spawn.intervalSec * 1_000L)
        check(objects())
    }

    @Test
    fun nightMovesOnlyWhatNobodyIsHeadingFor() {
        val pid = w.register("anna")
        w.setLevels(pid, Plot.HQ to 5, Plot.SAMMELPUNKT to 5, Plot.R1 to 5)
        val (x, y) = w.placeObject(pid, MapObjectKind.ZOMBIE, 1)
        w.exec { startMarch(pid, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 10)), x, y)) }
        val target = w.exec { ok(mapObjectAt(x, y)!!) }
        val before = objects().associateBy { it.id }
        w.run { onDailyReset() }
        val after = objects().associateBy { it.id }
        assertEquals(before.keys, after.keys)
        assertEquals(before.mapValues { it.value.copy(x = 0, y = 0) }, after.mapValues { it.value.copy(x = 0, y = 0) }, "nur der Ort ändert sich")
        val moved = after.values.filter { o -> before.getValue(o.id).let { it.x != o.x || it.y != o.y } }
        assertTrue(target.id !in moved.map { it.id })
        assertTrue(moved.none { it.kind == MapObjectKind.BASE || it.kind == MapObjectKind.OUTPOST })
        assertTrue(moved.all { w.app.game.rules.zoneOf(it.x, it.y) == it.zone })
        assertEquals(after.size, after.values.map { it.x to it.y }.toSet().size)
        val share = moved.size.toDouble() / after.values.count { it.kind != MapObjectKind.BASE && it.kind != MapObjectKind.OUTPOST }
        assertTrue(abs(share - w.balance.spawn.nightlyMoveShare) < 0.05, "Anteil $share")
    }

    @Test
    fun recurringJobsGoOnForever() {
        fun due() = w.exec { ok(ScheduledEventT.selectAll().map { EventType.valueOf(it[ScheduledEventT.type]) to it[ScheduledEventT.dueAt] }.filter { it.first.recurring }) }
        val all = EventType.entries.filter { it.recurring }.toSet()
        // Also after a long downtime: every job is planned exactly once and in the future.
        listOf(0L, MS_PER_DAY, 30 * MS_PER_DAY).forEach { ms ->
            w.advance(ms)
            assertEquals(all, due().map { it.first }.toSet())
            assertEquals(all.size, due().size)
            assertTrue(due().all { it.second > w.clock.now() }, "${due()}")
        }
    }

    @Test
    fun cleanupKeepsWhatIsStillNeeded() {
        val pid = w.register("anna")
        val now = w.clock.now()
        val b = w.balance
        fun days(d: Double) = (d * MS_PER_DAY).toLong()
        // Two alliances, so that the player can have a request at each.
        val alliances = listOf("berta", "carl").mapIndexed { i, n ->
            val leader = w.register(n)
            w.setLevels(leader, Plot.HQ to 5, Plot.ALLIANZ to 1)
            w.exec { createAlliance(leader, AllianceCreateRequest("Allianz $i", "AL$i", JoinMode.REQUEST)) }
        }
        // Each pair: just too old and just young enough.
        w.run {
            listOf(ReportT, ChatMessageT, SessionT, AllianceRequestT, AllianceGiftT, ProcessedRequestT, DefenseLossT, DailyProgressT, RallyT).forEach { it.deleteAll() }
            listOf(-1L, 0L).forEach { d ->
                addReport(pid, SystemReport("$d", ""), "$d")
                ReportT.update({ ReportT.id eq ReportT.selectAll().maxOf { it[ReportT.id] } }) { it[createdAt] = now - days(b.reports.retentionDays.toDouble()) + d }
                ChatMessageT.insert { it[channel] = "world"; it[senderId] = pid; it[text] = "$d"; it[createdAt] = now - days(b.chat.historyDays.toDouble()) + d; it[deleted] = false }
                SessionT.insert { it[tokenHash] = "$d"; it[accountId] = pid; it[createdAt] = 0; it[expiresAt] = now + 1 + d }
                AllianceRequestT.insert { it[allianceId] = alliances[(d + 1).toInt()]; it[playerId] = pid; it[createdAt] = now - days(b.alliance.requestExpiryDays.toDouble()) + d }
                AllianceGiftT.insert { it[playerId] = pid; it[level] = 1; it[createdAt] = 0; it[expiresAt] = now + 1 + d; it[claimed] = false }
                ProcessedRequestT.insert { it[playerId] = pid; it[requestId] = "$d"; it[createdAt] = now - MS_PER_DAY + d; it[status] = 200; it[response] = "" }
                DefenseLossT.insert { it[playerId] = pid; it[at] = now - (b.protection.recoveryWindowHours * MS_PER_HOUR).toLong() + d }
                DailyProgressT.insert { it[playerId] = pid; it[day] = if (d < 0) "2026-09-30" else dayKey(); it[task] = DailyTask.DRILL; it[progress] = 1; it[claimed] = false }
                RallyT.insert { it[allianceId] = alliances[0]; it[leaderId] = pid; it[targetId] = 1; it[launchAt] = now - MS_PER_DAY + d; it[state] = RallyState.DONE }
            }
            RallyT.insert { it[allianceId] = alliances[0]; it[leaderId] = pid; it[targetId] = 1; it[launchAt] = 0; it[state] = RallyState.MARCHING }
        }
        w.run { onCleanup() }
        val left = w.exec {
            ok(listOf(ReportT, ChatMessageT, SessionT, AllianceRequestT, AllianceGiftT, ProcessedRequestT, DefenseLossT, DailyProgressT, RallyT).associate { it.tableName to it.selectAll().count() })
        }
        assertEquals(left.mapValues { if (it.key == "rally") 2L else 1L }, left)
        assertEquals("0", w.exec { ok(ChatMessageT.selectAll().single()[ChatMessageT.text]) })
        assertEquals("0", w.exec { ok(ProcessedRequestT.selectAll().single()[ProcessedRequestT.requestId]) })
        assertEquals("0", w.exec { ok(reportList(pid, null, 5)) }.single().title)
    }

    @Test
    fun playersStartWithEverythingTheBalanceNames() {
        val pid = w.register("anna")
        val s = w.state(pid)
        val start = w.balance.start
        assertEquals(start.buildings + start.resourceBuildings.keys.associateWith { 1 }, s.buildings.associate { it.plot to it.level })
        assertEquals(listOf(start.food, start.wood, start.steel), Resource.entries.map { w.amount(pid, it) })
        assertEquals(start.items, s.items.filter { it.count > 0 }.associate { it.item to it.count })
        assertEquals(start.troops.map { TroopCount(it.type, it.tier, it.count) }, s.troops.filter { it.home > 0 }.map { TroopCount(it.type, it.tier, it.home) })
        assertEquals(start.heroes, s.heroes.filter { it.unlocked }.map { it.hero })
        assertEquals(w.clock.now() + (w.balance.protection.newbieHours * MS_PER_HOUR).toLong(), s.protectionUntil)
        assertEquals(start.spawnZone, w.app.game.rules.zoneOf(s.base.x, s.base.y))
        // Bases keep their distance.
        val bases = (1..15).map { w.register("spieler$it") }.map { w.state(it).base } + s.base
        bases.forEachIndexed { i, a -> bases.drop(i + 1).forEach { b -> assertTrue(w.app.game.rules.distance(a.x, a.y, b.x, b.y) >= start.minBaseDistance) } }
    }
}
