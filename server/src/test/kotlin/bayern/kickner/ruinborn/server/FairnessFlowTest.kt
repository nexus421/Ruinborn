package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.TimerPayload
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.achievementValue
import bayern.kickner.ruinborn.server.engine.addBadges
import bayern.kickner.ruinborn.server.engine.addCombatBadges
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.claimAchievement
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.insertTimer
import bayern.kickner.ruinborn.server.engine.isProtected
import bayern.kickner.ruinborn.server.engine.itemCount
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.markActive
import bayern.kickner.ruinborn.server.engine.membership
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onCleanup
import bayern.kickner.ruinborn.server.engine.onHqLevel
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.Drop
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Server flows of the fairness package (E-36 to E-43). */
class FairnessFlowTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun expectError(code: ErrorCode, r: Res<*>) {
        assertIs<ResultOf2.Failure<*>>(r, "Fehler $code erwartet, war $r")
        assertEquals(code, (r.value as GameError).code)
    }

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** A player with the given HQ, rally point, alliance center and heroes, without newbie protection. */
    private fun player(name: String, hq: Int): Long {
        val pid = w.register(name)
        setHq(pid, hq)
        w.run {
            ensureHeroes(pid, hq)
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
        }
        return pid
    }

    private fun setHq(pid: Long, hq: Int) = w.setLevels(pid, Plot.HQ to hq, Plot.MAUER to hq - 1, Plot.ALLIANZ to 1, Plot.SAMMELPUNKT to hq)

    private fun moveBase(pid: Long, x: Int, y: Int) = w.run {
        mapObjectAt(x, y)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } }
        MapObjectT.update({ MapObjectT.id eq baseOf(pid)!!.id }) {
            it[MapObjectT.x] = x
            it[MapObjectT.y] = y
        }
    }

    /** Puts [pid]'s base [dx] tiles next to [target]'s base. */
    private fun near(pid: Long, target: Long, dx: Int = 3) {
        val t = w.state(target).base
        moveBase(pid, t.x + if (t.x < 50) dx else -dx, t.y)
    }

    private fun titles(pid: Long) = w.exec { ok(reportList(pid, null, 20)) }.map { it.title }

    // ---------------------------------------------------------------- Attack limit (E-36)

    @Test
    fun attackOnWeakBaseBlockedByLevelGap() {
        val a = player("anna", 15)
        val b = player("bert", 9)
        near(a, b)
        val bb = w.state(b).base
        expectError(ErrorCode.LEVEL_GAP, w.tryExec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), bb.x, bb.y)) })
        expectError(ErrorCode.LEVEL_GAP, w.tryExec { startMarch(a, MarchRequest(MarchKind.SCOUT, x = bb.x, y = bb.y)) })
        setHq(a, 14)
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), bb.x, bb.y)) }
    }

    @Test
    fun openFromHq15() {
        val a = player("anna", 20)
        val b = player("bert", 15)
        near(a, b)
        val bb = w.state(b).base
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), bb.x, bb.y)) }
    }

    @Test
    fun weakerMayAttackSlightlyStronger() {
        val a = player("anna", 7)
        val b = player("bert", 12)
        near(a, b)
        val bb = w.state(b).base
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), bb.x, bb.y)) }
    }

    @Test
    fun gatheringMarchUsesOwnerHq() {
        val a = player("anna", 15)
        val b = player("bert", 9)
        val (x, y) = w.placeObject(b, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 30_000)
        w.exec { startMarch(b, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(100), x, y)) }
        w.advance(5 * 60_000)
        near(a, b, dx = 5)
        expectError(ErrorCode.LEVEL_GAP, w.tryExec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), x, y)) })
    }

    /** Finishes the next HQ level of [pid] in a minute, while the player is away. */
    private fun hqInAMinute(pid: Long, level: Int) = w.run {
        insertTimer(pid, TimerKind.BUILD, Plot.HQ.name, TimerPayload(plot = Plot.HQ, type = BuildingType.HQ, level = level), Cost.ZERO, now, 60_000)
    }

    /** Between two rounds of the spawn job, so that only the command itself can notice the new level. */
    @Test
    fun anHqLevelReachedOfflineCountsForTheAttack() {
        val a = player("anna", 20)
        val b = player("bert", 14)
        near(a, b)
        val bb = w.state(b).base
        val scout = MarchRequest(MarchKind.SCOUT, x = bb.x, y = bb.y)
        hqInAMinute(b, 15)
        expectError(ErrorCode.LEVEL_GAP, w.tryExec { startMarch(a, scout) })
        w.advance(61_000)
        w.exec { startMarch(a, scout) }
    }

    @Test
    fun anHqLevelReachedOfflineCountsForTheGatheringMarch() {
        val a = player("anna", 20)
        val b = player("bert", 14)
        val (x, y) = w.placeObject(b, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 30_000)
        w.exec { startMarch(b, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(100), x, y)) }
        w.advance(5 * 60_000 + 1_000)
        near(a, b, dx = 5)
        val attack = MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), x, y)
        hqInAMinute(b, 15)
        expectError(ErrorCode.LEVEL_GAP, w.tryExec { startMarch(a, attack) })
        w.advance(61_000)
        w.exec { startMarch(a, attack) }
    }

    @Test
    fun newbieProtectionEndsWithHq10AlsoOffline() {
        val a = player("anna", 10)
        val b = player("bert", 9)
        near(a, b)
        val bb = w.state(b).base
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[protectionUntil] = now + MS_PER_DAY } }
        hqInAMinute(b, 10)
        w.advance(61_000)
        w.exec { startMarch(a, MarchRequest(MarchKind.SCOUT, x = bb.x, y = bb.y)) }
    }

    /** The app only offers an attack if the map says it is possible. */
    @Test
    fun theMapShowsAnHqLevelReachedOffline() {
        val a = player("anna", 20)
        val b = player("bert", 14)
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[protectionUntil] = now + MS_PER_DAY } }
        val events = mutableListOf<WsEvent>()
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) = Unit
            override fun broadcast(event: WsEvent) { events += event }
            override fun endSessions(playerId: Long, reason: String) = Unit
        }
        hqInAMinute(b, 15)
        w.advance(w.balance.spawn.intervalSec * 1_000L + 60_000)
        val base = w.exec { ok(mapSnapshot(a)) }.objects.single { it.playerId == b }
        assertEquals(15 to false, base.hq to base.shielded)
        val sent = events.filterIsInstance<WsEvent.MapChanged>().flatMap { it.objects }.filter { it.playerId == b }
        assertEquals(listOf(15), sent.map { it.hq }, "einmal an alle, die die Karte offen haben")
    }

    @Test
    fun arrivalChecksAgain() {
        val a = player("anna", 14)
        val b = player("bert", 9)
        near(a, b)
        val bb = w.state(b).base
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), bb.x, bb.y)) }
        setHq(a, 15)
        val arrive = w.state(a).marches.single().arriveAt
        w.advance(arrive - w.clock.now())
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
        assertTrue(titles(a).contains("Ziel nicht verfügbar"))
        assertTrue(titles(b).none { it.contains("angegriffen") }, "kein Kampf")
    }

    @Test
    fun rallyUsesStrongestParticipant() {
        val a = player("anna", 10)
        val c = player("carl", 16)
        val d = player("dora", 10)
        val b = player("bert", 9)
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "")) }
        w.exec { joinAlliance(c, aid) }
        w.exec { joinAlliance(d, aid) }
        listOf(a, c, d).forEach { p -> w.run { changeTroops(p, UnitType.INFANTRY, 1, 300, 0) } }
        near(a, b)
        val ab = w.state(a).base
        moveBase(c, ab.x, ab.y + if (ab.y < 50) 2 else -2)
        moveBase(d, ab.x, ab.y + if (ab.y < 50) 4 else -4)
        val bb = w.state(b).base
        val rallyId = w.exec { createRally(a, RallyRequest(bb.x, bb.y, 5, HeroId.RHEA, inf(100))) }
        expectError(ErrorCode.LEVEL_GAP, w.tryExec { joinRally(c, rallyId, RallyJoinRequest(HeroId.RHEA, inf(100))) })
        w.exec { joinRally(d, rallyId, RallyJoinRequest(HeroId.RHEA, inf(100))) }
        // Dora levels to HQ 15 while waiting: at departure the strongest participant counts.
        w.advance(60_000)
        setHq(d, 15)
        w.advance(5 * 60_000)
        assertTrue(w.state(a).marches.none { it.state == MarchState.OUTBOUND && it.toX == bb.x && it.toY == bb.y }, "Sammelangriff abgebrochen")
        assertTrue(titles(b).none { it.contains("angegriffen") })
    }

    // ---------------------------------------------------------------- Offline shield and deletion (E-37)

    /** Sets the clock and processes everything due on the way (daily resets and cleanups included). */
    private fun at(time: Long) {
        w.clock.time = time
        w.advance(0)
    }

    private fun offlineMarked(pid: Long): Boolean =
        w.exec { ok(mapSnapshot(pid).objects.single { it.playerId == pid }.offline) }

    @Test
    fun offlineShieldAfterSevenDaysAndFallsAfterSixty() {
        val p = player("schlaf", 5)
        val o = player("wach", 5)
        at(T0 + 8 * MS_PER_DAY)
        assertEquals(T0 + 60 * MS_PER_DAY, w.state(p).offlineUntil)
        assertTrue(w.exec { ok(isProtected(p)) })
        assertTrue(offlineMarked(p))
        at(T0 + 61 * MS_PER_DAY)
        assertFalse(w.exec { ok(isProtected(p)) }, "Offline-Schild nach 60 Tagen gefallen")
        assertNotNull(w.exec { ok(accountByName("wach")) }, "nicht vor 120 Tagen gelöscht")
        assertTrue(o > 0)
    }

    @Test
    fun loginEndsOfflineShield() {
        val p = player("schlaf", 5)
        at(T0 + 8 * MS_PER_DAY)
        w.run { markActive(p) }
        assertEquals(0L, w.state(p).offlineUntil)
        assertFalse(offlineMarked(p))
    }

    @Test
    fun accountDeletedAfter120DaysAdminsKept() {
        w.register("admin")
        val p = player("weg", 5)
        val baseId = w.exec { ok(baseOf(p)!!.id) }
        at(T0 + 119 * MS_PER_DAY)
        assertNotNull(w.exec { ok(accountByName("weg")) })
        at(T0 + 121 * MS_PER_DAY)
        assertNull(w.exec { ok(accountByName("weg")) })
        assertNull(w.exec { ok(MapObjectT.selectAll().where { MapObjectT.id eq baseId }.firstOrNull()) }, "Basis entfernt")
        assertNotNull(w.exec { ok(accountByName("admin")) }, "Admins werden nie gelöscht")
        w.register("weg") // name is free again
    }

    @Test
    fun deletionCleansMarchesRalliesAndAlliances() {
        val leader = player("anna", 10)
        val member = player("bert", 10)
        val aid = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "")) }
        w.exec { joinAlliance(member, aid) }
        w.run { changeTroops(leader, UnitType.INFANTRY, 1, 300, 0) }
        near(leader, member)
        val mb = w.state(member).base
        w.exec { startMarch(leader, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(50), mb.x, mb.y)) }
        w.advance(10 * 60_000)
        val (nx, ny) = w.placeObject(leader, MapObjectKind.NEST, 1, dx = 6)
        w.run { ensureHeroes(leader, 15) }
        w.exec { createRally(leader, RallyRequest(nx, ny, 30, HeroId.VIKTOR, inf(100))) }
        val (zx, zy) = w.placeObject(leader, MapObjectKind.ZOMBIE, 1, dx = 9, dy = 9)
        w.exec { startMarch(leader, MarchRequest(MarchKind.ATTACK, HeroId.KAYA, inf(10), zx, zy)) }
        // Anna has been gone for 121 days, Bert is active.
        w.run { PlayerT.update({ PlayerT.id eq leader }) { it[lastActiveAt] = w.clock.now() - 121 * MS_PER_DAY } }
        w.run { onCleanup() }
        assertNull(w.exec { ok(accountByName("anna")) })
        assertEquals(AllianceRank.LEADER, w.exec { ok(membership(member)!!.rank) })
        assertEquals(0, w.exec { ok(MarchT.selectAll().where { MarchT.playerId eq leader }.count().toInt()) })
        assertTrue(w.state(member).marches.isEmpty(), "keine fremden Märsche mehr bei Bert")
        w.restart()
        w.advance(2 * 60 * 60_000)
        assertEquals(member, w.exec { ok(membership(member)!!.playerId) })
    }

    @Test
    fun temporaryBanCountsFromBanEnd() {
        val admin = w.register("admin")
        player("frech", 5)
        w.exec { adminCommand(admin, AdminCommand.parse("/ban frech 200d")!!) }
        at(T0 + 130 * MS_PER_DAY)
        assertNotNull(w.exec { ok(accountByName("frech")) }, "Sperre läuft noch")
        at(T0 + 319 * MS_PER_DAY)
        assertNotNull(w.exec { ok(accountByName("frech")) }, "119 Tage nach Sperrende")
        at(T0 + 321 * MS_PER_DAY)
        assertNull(w.exec { ok(accountByName("frech")) })
    }

    @Test
    fun permanentBanDeletedAfter120DaysFromBan() {
        val admin = w.register("admin")
        player("raus", 5)
        at(T0 + 10 * MS_PER_DAY)
        w.exec { adminCommand(admin, AdminCommand.parse("/ban raus perm")!!) }
        at(T0 + 125 * MS_PER_DAY)
        assertNotNull(w.exec { ok(accountByName("raus")) }, "erst 115 Tage seit der Sperre")
        at(T0 + 131 * MS_PER_DAY)
        assertNull(w.exec { ok(accountByName("raus")) })
    }

    @Test
    fun shieldCommandRemoved() {
        val admin = w.register("admin")
        player("max", 5)
        expectError(ErrorCode.VALIDATION, w.tryExec { adminCommand(admin, AdminCommand.parse("/shield max 12h")!!) })
    }

    // ---------------------------------------------------------------- Shields and year gift (E-38)

    @Test
    fun rareDropFromZombie() {
        val b = BalanceCodec.default
        TestWorld(balance = b.copy(zombies = b.zombies.copy(drops = listOf(Drop(ItemId.SHIELD_1H, 1.0))))).use { t ->
            val pid = t.register("max")
            val (x, y) = t.placeObject(pid, MapObjectKind.ZOMBIE, 1, dx = 3, dy = 4)
            t.exec { startMarch(pid, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(200), x, y)) }
            t.advance(150_000)
            assertEquals(1, t.exec { ok(itemCount(pid, ItemId.SHIELD_1H)) })
            val report = t.exec { openReport(pid, reportList(pid, null, 1).first().id) }.payload as BattleReport
            assertEquals(listOf(ItemId.SHIELD_1H), report.drops.map { it.item })
        }
    }

    @Test
    fun newShieldsWork() {
        val p = player("max", 5)
        w.run { addItem(p, ItemId.SHIELD_7D, 1); addItem(p, ItemId.SHIELD_3D, 1) }
        w.exec { useItem(p, ItemUseRequest(ItemId.SHIELD_7D)) }
        val until = w.clock.now() + 168 * MS_PER_HOUR
        assertEquals(until, w.state(p).shieldUntil)
        w.exec { useItem(p, ItemUseRequest(ItemId.SHIELD_3D)) }
        assertEquals(until, w.state(p).shieldUntil, "kürzerer Schild verkürzt nicht")
    }

    @Test
    fun yearGiftOncePerYear() {
        val p = w.register("admin") // admins are never deleted, so the test can span two years
        at(Instant.parse("2026-12-31T12:00:00Z").toEpochMilli())
        assertEquals(0, w.exec { ok(itemCount(p, ItemId.SHIELD_7D)) }, "kein Geschenk im Startjahr")
        at(Instant.parse("2027-01-01T03:30:00Z").toEpochMilli()) // 04:30 in Berlin, after the reset
        assertEquals(2, w.exec { ok(itemCount(p, ItemId.SHIELD_7D)) })
        assertTrue(titles(p).contains("Neujahrsgeschenk"))
        w.restart()
        at(Instant.parse("2027-01-05T12:00:00Z").toEpochMilli())
        assertEquals(2, w.exec { ok(itemCount(p, ItemId.SHIELD_7D)) }, "nur einmal pro Jahr")
        at(Instant.parse("2028-01-01T03:30:00Z").toEpochMilli())
        assertEquals(4, w.exec { ok(itemCount(p, ItemId.SHIELD_7D)) })
    }

    @Test
    fun hq15GivesSevenDayShield() {
        val p = player("max", 5)
        w.run { onHqLevel(p, 15, now) }
        assertEquals(1, w.exec { ok(itemCount(p, ItemId.SHIELD_7D)) })
    }

    // ---------------------------------------------------------------- Fixes from the final review

    @Test
    fun unbanDoesNotDeleteRightAway() {
        val admin = w.register("admin")
        player("frech", 5)
        w.exec { adminCommand(admin, AdminCommand.parse("/ban frech 200d")!!) }
        at(T0 + 125 * MS_PER_DAY)
        w.exec { adminCommand(admin, AdminCommand.parse("/unban frech")!!) }
        at(T0 + 127 * MS_PER_DAY)
        assertNotNull(w.exec { ok(accountByName("frech")) }, "gerade entsperrt, nicht löschen")
        at(T0 + 246 * MS_PER_DAY)
        assertNull(w.exec { ok(accountByName("frech")) }, "120 Tage nach der Entsperrung")
    }

    @Test
    fun ownAttackEndsOfflineShield() {
        val a = player("anna", 9)
        val b = player("bert", 9)
        near(a, b)
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[offlineUntil] = w.clock.now() + 30 * MS_PER_DAY } }
        val bb = w.state(b).base
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(50), bb.x, bb.y)) }
        assertEquals(0L, w.state(a).offlineUntil, "wer angreift, ist nicht offline")
    }

    @Test
    fun rallyWithoutFightGivesNoBadges() {
        val a = player("anna", 10)
        val d = player("dora", 10)
        val b = player("bert", 9)
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "")) }
        w.exec { joinAlliance(d, aid) }
        w.run { changeTroops(b, UnitType.INFANTRY, 1, -200, 0) }
        near(a, b)
        val ab = w.state(a).base
        moveBase(d, ab.x, ab.y + if (ab.y < 50) 2 else -2)
        val bb = w.state(b).base
        val rallyId = w.exec { createRally(a, RallyRequest(bb.x, bb.y, 5, HeroId.RHEA, inf(100))) }
        w.exec { joinRally(d, rallyId, RallyJoinRequest(HeroId.RHEA, inf(100))) }
        w.advance(5 * 60_000)
        w.advance(10 * 60_000)
        assertTrue(titles(b).any { it.contains("anna") }, titles(b).toString())
        assertEquals(0L, w.state(a).badges, "kein Kampf, keine Abzeichen")
        assertEquals(0L, w.state(d).badges)
    }

    @Test
    fun combatBadgesCappedPerDay() {
        val p = player("max", 5)
        val cap = w.app.balance.badges.combatPerDay
        repeat(10) { w.run { addCombatBadges(p, 10) } }
        assertEquals(cap, w.state(p).badges)
        w.run { addBadges(p, 5) } // help and donations are not capped
        assertEquals(cap + 5, w.state(p).badges)
        w.advance(MS_PER_DAY)
        w.run { addCombatBadges(p, 10) }
        assertEquals(cap + 15, w.state(p).badges)
    }
}
