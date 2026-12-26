package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AchievementT
import bayern.kickner.ruinborn.server.db.HeroT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.cancelTimer
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.insertHero
import bayern.kickner.ruinborn.server.engine.itemCount
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.markHqGiftsSeen
import bayern.kickner.ruinborn.server.engine.marchSizeOf
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onHqLevel
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.travelMs
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Version 0.2.0: gifts for HQ levels, first wins, luck in battle, relocation lock and heroes who lead a march. */
class GiftsAndLuckTest {
    private val w = TestWorld()
    private val events = mutableListOf<WsEvent.Battle>()

    init {
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) = Unit
            override fun broadcast(event: WsEvent) { (event as? WsEvent.Battle)?.let { events += it } }
            override fun endSessions(playerId: Long, reason: String) = Unit
        }
    }

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))
    private fun items(pid: Long) = w.state(pid).items.associate { it.item to it.count }

    /** HQ 5 without protection, [n] infantry in total. */
    private fun player(name: String, x: Int, y: Int, n: Int = 1_000): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 5, Plot.MAUER to 1, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to 5, Plot.LAZARETT to 5)
        w.run {
            changeTroops(pid, UnitType.INFANTRY, 1, n - 200, 0)
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
        }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun send(pid: Long, kind: MarchKind, to: Pair<Int, Int>, n: Int = 100) = w.exec {
        startMarch(pid, MarchRequest(kind, if (kind == MarchKind.SCOUT) null else HeroId.RHEA, if (kind == MarchKind.SCOUT) emptyList() else inf(n), to.first, to.second))
    }

    private fun arrive(pid: Long) = w.advance(w.state(pid).marches.single().arriveAt - w.clock.now())
    private fun report(pid: Long) = w.exec { openReport(pid, reportList(pid, null, 20).first { it.kind == ReportKind.BATTLE }.id) }.payload as BattleReport

    // ---------------------------------------------------------------- Gifts for HQ levels (E-67)

    @Test
    fun everyHqLevelPutsItsGiftIntoTheInventory() {
        val pid = w.register("max")
        assertEquals(emptyList(), w.state(pid).newHqGifts, "die Startstufe ist kein Geschenk")
        val expected = items(pid).toMutableMap()
        val cosmetics = w.state(pid).cosmetics.unlocked.toMutableSet()
        for (level in 2..100) {
            w.setLevels(pid, Plot.HQ to level)
            w.run { onHqLevel(pid, level, now) }
            w.app.game.rules.hqGift(level).forEach { r ->
                r.item?.let { expected.merge(it, r.count, Int::plus) }
                r.cosmetic?.let { cosmetics += it }
            }
        }
        val s = w.state(pid)
        // Chests arrive as items as well, they are compared by their content.
        assertEquals(expected.filterKeys { it.isChest.not() }, items(pid).filterKeys { it.isChest.not() })
        assertEquals(cosmetics, s.cosmetics.unlocked.toSet())
        val chests = s.items.filter { it.item.isChest }.sumOf { w.balance.items.chests.getValue(it.item).amount * it.count }
        assertEquals((2..100).sumOf { l -> w.app.game.rules.hqGift(l).sumOf { it.chestAmount ?: 0L } }, chests)
        assertEquals((2..100).toList(), s.newHqGifts)
        assertTrue(s.achievements.filter { it.id.name.startsWith("HQ_") }.all { it.completed && it.claimed })
        w.exec { markHqGiftsSeen(pid) }
        assertEquals(emptyList(), w.state(pid).newHqGifts)
    }

    @Test
    fun theGiftComesOnceAndOnlyWithTheFinishedLevel() {
        val pid = w.register("max")
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        val timer = w.state(pid).timers.single().id
        w.exec { cancelTimer(pid, timer) }
        w.advance(MS_PER_HOUR)
        assertEquals(5, items(pid)[ItemId.SPEED_5M], "abgebrochen: kein Geschenk")
        w.run { credit(pid, Cost(5_000, 5_000, 5_000)) }
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        w.advance(MS_PER_HOUR)
        assertEquals(7, items(pid)[ItemId.SPEED_5M])
        assertEquals(listOf(2), w.state(pid).newHqGifts)
        val before = items(pid)
        w.restart()
        assertEquals(before, items(pid), "ein Neustart schenkt nichts noch einmal")
        assertEquals(listOf(2), w.state(pid).newHqGifts, "das Fenster kommt auch nach einem Neustart")
    }

    @Test
    fun unclaimedHqRewardsFromBeforeArePaidOnce() {
        val pid = w.register("max")
        val other = w.register("anna")
        w.run {
            listOf(AchievementId.HQ_10, AchievementId.HQ_15, AchievementId.FIRST_ZOMBIE).forEach { a ->
                AchievementT.insert { it[playerId] = pid; it[achievement] = a; it[completedAt] = now; it[claimedAt] = 0 }
            }
            AchievementT.insert { it[playerId] = other; it[achievement] = AchievementId.HQ_10; it[completedAt] = now; it[claimedAt] = now }
        }
        val (before, untouched) = items(pid) to items(other)
        repeat(2) {
            w.restart()
            val have = items(pid)
            assertEquals((before[ItemId.RELOCATE] ?: 0) + 2, have[ItemId.RELOCATE])
            assertEquals(1, have[ItemId.SHIELD_7D])
            assertEquals(1, have[ItemId.SPEED_8H])
            assertEquals(null, have[ItemId.HERO_XP_S], "andere Erfolge holt man weiter selbst ab")
            assertEquals(1, w.exec { ok(reportList(pid, null, 50)) }.count { it.title == "Belohnungen im Inventar" })
            assertEquals(untouched, items(other))
        }
        assertFalse(w.state(pid).achievements.single { it.id == AchievementId.FIRST_ZOMBIE }.claimed)
    }

    // ---------------------------------------------------------------- First win (E-65)

    @Test
    fun theFirstWinOfALevelPaysOnce() {
        val pid = player("max", 40, 40)
        fun fight(level: Int, n: Int): BattleReport {
            val at = w.placeObject(pid, MapObjectKind.ZOMBIE, level)
            send(pid, MarchKind.ATTACK, at, n)
            arrive(pid)
            return report(pid).also { w.advance(MS_PER_HOUR) }
        }
        val first = fight(1, 600)
        assertEquals(w.app.game.rules.firstWinReward(1).map { it.item to it.count }, first.firstWin.map { it.item to it.count })
        assertTrue(first.firstWin.isNotEmpty())
        first.firstWin.forEach { assertTrue(w.exec { ok(itemCount(pid, it.item)) } >= it.count) }
        assertEquals(emptyList(), fight(1, 600).firstWin, "dieselbe Stufe zahlt nur einmal")
        val lost = fight(2, 1)
        assertTrue(lost.attackerWon.not() && lost.firstWin.isEmpty(), "eine Niederlage zahlt nichts")
        assertTrue(fight(2, 600).firstWin.isNotEmpty(), "danach gibt es den Bonus immer noch")
    }

    // ---------------------------------------------------------------- Luck (E-63)

    @Test
    fun bothSidesRollTheirLuckWithinTheLimit() {
        val luck = w.balance.combat.luck
        val pid = player("max", 40, 40, 5_000)
        w.run { onHqLevel(pid, 15, now) }
        val rolls = (1..12).flatMap {
            val at = w.placeObject(pid, MapObjectKind.ZOMBIE, 1)
            send(pid, MarchKind.ATTACK, at, 300)
            arrive(pid)
            report(pid).let { r -> w.advance(MS_PER_HOUR); listOf(r.attackerLuck, r.defenderLuck) }
        }
        assertTrue(rolls.all { it in 1 - luck..1 + luck }, "$rolls")
        assertTrue(rolls.toSet().size > 20, "jeder Kampf würfelt neu")
        assertTrue(rolls.any { it > 1 } && rolls.any { it < 1 })
    }

    @Test
    fun anUndefendedBaseNeedsNoLuck() {
        val a = player("anna", 40, 40)
        val b = player("bert", 43, 40, 200)
        w.run { changeTroops(b, UnitType.INFANTRY, 1, -200, 0) }
        send(a, MarchKind.ATTACK, 43 to 40)
        arrive(a)
        report(a).let { r -> assertTrue(r.attackerWon && r.fought.not()); assertEquals(1.0 to 1.0, r.attackerLuck to r.defenderLuck) }
    }

    // ---------------------------------------------------------------- Battle on the map (E-73)

    @Test
    fun everyoneHearsAboutABattle() {
        val a = player("anna", 40, 40)
        val b = player("bert", 43, 40, 200)
        send(a, MarchKind.SCOUT, 43 to 40)
        arrive(a)
        assertTrue(events.isEmpty(), "Aufklärung ist kein Kampf")
        w.advance(MS_PER_HOUR)
        val march = send(a, MarchKind.ATTACK, 43 to 40, 900)
        arrive(a)
        assertEquals(WsEvent.Battle(43, 40, MapObjectKind.BASE, events.single().targetLevel, a, b, listOf(march), true), events.single())
        w.run { changeTroops(b, UnitType.INFANTRY, 1, 10, 0) }
        val zombie = w.placeObject(b, MapObjectKind.ZOMBIE, 1)
        events.clear()
        send(b, MarchKind.ATTACK, zombie, 1)
        arrive(b)
        events.single().let { e -> assertEquals(Triple(MapObjectKind.ZOMBIE, 1, false), Triple(e.targetKind, e.targetLevel, e.attackerWon)); assertEquals(null, e.defenderId) }
    }

    // ---------------------------------------------------------------- Relocation lock (E-65)

    private fun move(pid: Long, x: Int, y: Int) = w.tryExec { useItem(pid, ItemUseRequest(ItemId.RELOCATE, x = x, y = y)) }

    private fun free(vararg tiles: Pair<Int, Int>) = w.run {
        tiles.forEach { (px, py) -> MapObjectT.deleteWhere { (MapObjectT.x eq px) and (MapObjectT.y eq py) } }
    }

    @Test
    fun attackingAPlayerLocksRelocationForFiveMinutes() {
        val a = player("anna", 5, 5)
        val b = player("bert", 6, 5, 200)
        free(5 to 8, 9 to 9)
        send(a, MarchKind.ATTACK, 6 to 5, 900)
        arrive(a)
        val until = w.state(a).relocationLockedUntil
        assertEquals(w.clock.now() + 5 * 60_000, until)
        assertEquals(0L, w.state(b).relocationLockedUntil, "wer angegriffen wird, darf weg")
        arrive(a)
        assertTrue(w.state(a).marches.isEmpty() && w.clock.now() < until)
        val before = w.exec { ok(itemCount(a, ItemId.RELOCATE)) }
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, move(a, 5, 8))
        assertEquals(before, w.exec { ok(itemCount(a, ItemId.RELOCATE)) }, "der Gutschein bleibt")
        assertIs<ResultOf2.Success<*>>(move(b, 9, 9))
        w.advance(until - w.clock.now() - 1)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, move(a, 5, 8))
        w.advance(1)
        assertIs<ResultOf2.Success<*>>(move(a, 5, 8))
    }

    @Test
    fun scoutsZombiesAndRecalledAttacksDoNotLock() {
        val a = player("anna", 5, 5)
        player("bert", 8, 5, 200)
        free(5 to 8)
        send(a, MarchKind.SCOUT, 8 to 5)
        arrive(a)
        w.advance(MS_PER_HOUR)
        send(a, MarchKind.ATTACK, w.placeObject(a, MapObjectKind.ZOMBIE, 1), 600)
        arrive(a)
        arrive(a)
        val attack = send(a, MarchKind.ATTACK, 8 to 5)
        w.advance(1_000)
        w.exec { recall(a, attack) }
        arrive(a)
        assertEquals(0L, w.state(a).relocationLockedUntil)
        assertIs<ResultOf2.Success<*>>(move(a, 5, 8))
    }

    @Test
    fun everyoneInARallyAgainstAPlayerIsLocked() {
        val a = player("anna", 10, 10)
        val b = player("bert", 10, 12)
        player("carl", 13, 10, 200)
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(b, aid) }
        val rally = w.exec { createRally(a, RallyRequest(13, 10, 5, HeroId.RHEA, inf(500))) }
        w.exec { joinRally(b, rally, RallyJoinRequest(HeroId.RHEA, inf(500))) }
        w.advance(5 * 60_000)
        assertEquals(0L, w.state(b).relocationLockedUntil)
        arrive(a)
        assertEquals(events.single().marchIds.size, 2)
        listOf(a, b).forEach { assertEquals(w.clock.now() + 5 * 60_000, w.state(it).relocationLockedUntil) }
    }

    // ---------------------------------------------------------------- Heroes and queues (E-62, E-66, E-68)

    private fun hero(pid: Long, h: HeroId, level: Int) = w.run {
        if (HeroT.selectAll().where { (HeroT.playerId eq pid) and (HeroT.hero eq h) }.empty()) insertHero(pid, h)
        HeroT.update({ (HeroT.playerId eq pid) and (HeroT.hero eq h) }) { it[HeroT.level] = level }
    }

    @Test
    fun hermesMakesMarchesFasterAndZeusLarger() {
        val pid = player("max", 40, 40)
        hero(pid, HeroId.HERMES, 20)
        hero(pid, HeroId.ZEUS, 20)
        fun time(h: HeroId?) = w.exec { ok(travelMs(pid, h, 0.0, 0.0, 10, 0, 12.0)) }
        assertEquals(listOf(120_000L, 120_000L, 100_000L), listOf(null, HeroId.RHEA, HeroId.HERMES).map { time(it) })
        fun size(h: HeroId?) = w.exec { ok(marchSizeOf(pid, h)) }
        assertEquals(listOf(2_100L, 2_100L, 2_520L), listOf(null, HeroId.HERMES, HeroId.ZEUS).map { size(it) })
        // The limit counts with the hero who leads this march, also on the way home.
        w.run { changeTroops(pid, UnitType.INFANTRY, 1, 5_000, 0) }
        val at = w.placeObject(pid, MapObjectKind.ZOMBIE, 1)
        fun go(h: HeroId, n: Int) = w.tryExec { startMarch(pid, MarchRequest(MarchKind.ATTACK, h, inf(n), at.first, at.second)) }
        assertRefused(ErrorCode.MARCH_SIZE, go(HeroId.HERMES, 2_101))
        assertRefused(ErrorCode.MARCH_SIZE, go(HeroId.ZEUS, 2_521))
        assertIs<ResultOf2.Success<*>>(go(HeroId.HERMES, 1_000))
        val out = w.state(pid).marches.single().let { it.arriveAt - it.departAt }
        arrive(pid)
        assertEquals(20_000L to 20_000L, out to w.state(pid).marches.single().let { it.arriveAt - it.departAt })
    }

    @Test
    fun aRallyMarchesWithTheHeroOfItsLeader() {
        val a = player("anna", 10, 10)
        val b = player("bert", 10, 12)
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(b, aid) }
        val nest = w.placeObject(a, MapObjectKind.NEST, 1, dx = 5)
        hero(b, HeroId.HERMES, 20)
        val rally = w.exec { createRally(a, RallyRequest(nest.first, nest.second, 5, HeroId.RHEA, inf(100))) }
        w.exec { joinRally(b, rally, RallyJoinRequest(HeroId.HERMES, inf(100))) }
        assertEquals(20_000L, w.state(b).marches.single().let { it.arriveAt - it.departAt }, "zum Treffpunkt führt sein eigener Held")
        w.advance(5 * 60_000)
        w.state(a).marches.single().let { assertEquals(60_000L, it.arriveAt - w.clock.now(), "danach zählt nur der Held der Anführerin") }
    }

    @Test
    fun theThirdBuildQueueOpensAtHqTen() {
        val pid = w.register("max")
        w.setLevels(pid, Plot.HQ to 9, Plot.MAUER to 5, Plot.LAGER to 15)
        w.run { credit(pid, Cost(500_000, 500_000, 500_000)) }
        assertEquals(2, w.state(pid).limits.buildQueues)
        val plots = listOf(Plot.MAUER, Plot.LAZARETT, Plot.KASERNE, Plot.SAMMELPUNKT)
        plots.take(2).forEach { p -> w.exec { build(pid, BuildRequest(p)) } }
        assertRefused(ErrorCode.QUEUE_FULL, w.tryExec { build(pid, BuildRequest(plots[2])) })
        w.setLevels(pid, Plot.HQ to 10)
        assertEquals(3, w.state(pid).limits.buildQueues)
        w.exec { build(pid, BuildRequest(plots[2])) }
        assertRefused(ErrorCode.QUEUE_FULL, w.tryExec { build(pid, BuildRequest(plots[3])) })
    }
}
