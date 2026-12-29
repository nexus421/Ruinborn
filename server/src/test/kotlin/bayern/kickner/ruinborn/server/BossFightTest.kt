package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.BossT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.deleteAccount
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.isProtected
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onSpawn
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.playerBonuses
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Fights against the boss: damage stays, everybody is paid for it, and the last hit takes the trophy (E-124). */
class BossFightTest {
    /** A boss every day with 110 % of the strongest march, so one march is never enough. */
    private val w = BalanceCodec.default.let { b -> TestWorld(balance = b.copy(boss = b.boss.copy(daysPerWeek = 7, minShare = 1.1, maxShare = 1.1))) }

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** A player at HQ 16 with four heroes that give infantry no bonus, so numbers alone decide. */
    private fun player(name: String, infantry: Int): Long {
        val id = w.register(name)
        w.setFixedLevels(id, 16)
        w.run {
            ensureHeroes(id, 16)
            changeTroops(id, UnitType.INFANTRY, 1, infantry - 200, 0)
        }
        return id
    }

    private fun boss(pid: Long): BossDto? = w.state(pid).boss
    private fun until(at: Long) = w.advance(at - w.clock.now())

    /** Waits for the next boss and puts the bases three tiles beside it, in this order from near to far. */
    private fun appear(vararg pids: Long): BossDto {
        until(w.state(pids[0]).nextDailyResetAt)
        until(boss(pids[0])!!.startsAt)
        val b = boss(pids[0])!!
        pids.forEachIndexed { i, p -> w.placeBase(p, b.x + if (b.x < 50) -3 - i else 3 + i, b.y) }
        return b
    }

    private fun tryAttack(pid: Long, b: BossDto, n: Int, hero: HeroId = HeroId.KAYA): Res<Long> {
        inAlliance(pid)
        return w.tryExec { startMarch(pid, MarchRequest(MarchKind.ATTACK, hero, inf(n), b.x, b.y)) }
    }

    private fun attack(pid: Long, b: BossDto, n: Int, hero: HeroId = HeroId.KAYA): Long {
        inAlliance(pid)
        return w.exec { startMarch(pid, MarchRequest(MarchKind.ATTACK, hero, inf(n), b.x, b.y)) }
    }

    /** The boss is only for alliances (E-128): whoever has none yet founds one alone. */
    private fun inAlliance(pid: Long) = w.run {
        if (allianceIdOf(pid) == null) createAlliance(pid, AllianceCreateRequest("Allein $pid", "X" + pid.toString().padStart(2, '0'), JoinMode.OPEN))
    }

    private fun marches(pid: Long): List<MarchDto> = w.state(pid).marches
    private fun arrive(pid: Long) = until(marches(pid).filter { it.state == MarchState.OUTBOUND }.minOf { it.arriveAt })
    private fun home(pid: Long) { while (marches(pid).isNotEmpty()) w.advance(5_000) }

    private fun reports(pid: Long) = w.exec { ok(reportList(pid, null, 50)) }.map { r -> w.exec { openReport(pid, r.id) } }
    private fun fights(pid: Long) = reports(pid).filter { it.kind == ReportKind.BATTLE }.sortedBy { it.id }
    private fun fight(pid: Long) = fights(pid).last().payload as BattleReport
    private fun items(pid: Long) = w.state(pid).items.associate { it.item to it.count }
    private fun List<ItemCount>.minutes() = sumOf { if (it.item.isSpeedup) w.balance.items.speedups.getValue(it.item) / 60 * it.count else 0L }

    private fun alliance(leader: Long, vararg members: Long) {
        w.exec { createAlliance(leader, AllianceCreateRequest("Allianz", "AAA", JoinMode.OPEN)) }
        members.forEach { m -> w.exec { joinAlliance(m, allianceIdOf(leader)!!) } }
    }

    private fun trophies() = w.exec { ok(mapSnapshot(1)) }.objects.filter { it.trophy }.map { it.playerName }

    // ---------------------------------------------------------------- Who may attack

    @Test
    fun onlyAlliancesFightTheBossButOnePlayerIsEnough() {
        val a = player("anna", 3_000)
        val boss = appear(a)
        val request = MarchRequest(MarchKind.ATTACK, HeroId.KAYA, inf(1_000), boss.x, boss.y)
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { startMarch(a, request) }, "Den Boss kann nur angreifen, wer in einer Allianz ist.")
        assertTrue(marches(a).isEmpty())
        alliance(a)
        w.exec { startMarch(a, request) }
        arrive(a)
        assertTrue(fight(a).boss!!.share > 0)
    }

    @Test
    fun whoeverLeavesTheAllianceOnTheWayTurnsBackUnharmed() {
        val a = player("anna", 3_000)
        val boss = appear(a)
        alliance(a)
        attack(a, boss, 1_000)
        w.exec { leaveAlliance(a) }
        arrive(a)
        assertEquals(MarchState.RETURNING to 1_000, marches(a).single().let { it.state to it.troopCount })
        assertTrue(fights(a).isEmpty())
        assertTrue(reports(a).any { r -> (r.payload as? SystemReport)?.text?.contains("wer in einer Allianz ist") == true }, "mit dem Grund")
        assertEquals(boss.unitsAtStart, boss(a)!!.unitsLeft)
    }

    /** The same for a rally: whoever has left turns back, the others fight. */
    @Test
    fun whoeverLeavesTheAllianceDoesNotFightInItsRally() {
        val a = player("anna", 1_000)
        val b = player("bert", 900)
        alliance(a, b)
        val boss = appear(a, b)
        val rally = w.exec { createRally(a, RallyRequest(boss.x, boss.y, 5, HeroId.KAYA, inf(300))) }
        w.exec { joinRally(b, rally, RallyJoinRequest(HeroId.KAYA, inf(900))) }
        w.advance(5 * 60_000)
        w.exec { leaveAlliance(b) }
        arrive(a)
        assertEquals(listOf("anna"), fight(a).attackers.map { it.name })
        assertTrue(fights(b).isEmpty())
        assertEquals(MarchState.RETURNING to 900, marches(b).single().let { it.state to it.troopCount })
        assertTrue(reports(b).any { r -> (r.payload as? SystemReport)?.text?.contains("wer in einer Allianz ist") == true })
        home(b)
        assertEquals(900, w.state(b).troops.sumOf { it.home })
    }

    // ---------------------------------------------------------------- Damage and loot

    @Test
    fun damageStaysAndIsPaidAtOnce() {
        val a = player("anna", 1_000)
        val b = player("bert", 600)
        val boss = appear(a, b)
        assertEquals(1_100 to 1_100, boss.unitsLeft to boss.unitsAtStart)
        attack(b, boss, 600)
        arrive(b)
        val r = fight(b)
        val killed = r.defenders.single().stacks.single().let { it.before - it.survived }
        assertTrue(killed in 100..400, "$killed")
        assertEquals(MapObjectKind.BOSS to false, r.targetKind to r.won)
        assertEquals(killed / 1_100.0, r.boss!!.share, 1e-9)
        assertEquals(listOf(1_100 - killed, 1_100), listOf(r.boss!!.unitsLeft, r.boss!!.unitsAtStart))
        assertFalse(r.boss!!.lastHit || r.boss!!.trophy)
        val loot = w.app.game.rules.bossLoot(1, killed / 1_100.0)
        assertEquals(w.app.game.rules.chestValue(loot.value), r.rewards)
        assertEquals(loot.speedupMinutes, r.drops.minutes())
        assertEquals(loot.heroXp, r.attackers.single().heroXp)
        r.drops.forEach { assertTrue(items(b).getValue(it.item) >= it.count, "${it.item}") }
        assertEquals("Boss geschwächt, noch ${kotlin.math.ceil((1_100 - killed) / 11.0).toInt()} %", fights(b).single().title)
        listOf(a, b).forEach { assertEquals(1_100 - killed, boss(it)!!.unitsLeft, "alle sehen den Rest") }
        // Neither time nor the spawn job heals it.
        w.run { onSpawn() }
        w.advance(20 * 60_000)
        assertEquals(1_100 - killed, boss(a)!!.unitsLeft)
        attack(a, boss, 1_000)
        arrive(a)
        assertEquals(1_100 - killed, fight(a).defenders.single().stacks.single().before)
    }

    @Test
    fun theLastHitTakesTheBonusWhoeverDidTheWork() {
        val a = player("anna", 1_000)
        val b = player("bert", 900)
        val boss = appear(a, b)
        val before = items(b)
        attack(a, boss, 1_000)
        arrive(a)
        val work = fight(a).boss!!
        assertTrue(work.share > 0.5 && work.lastHit.not(), "$work")
        attack(b, boss, 900)
        arrive(b)
        val r = fight(b)
        assertEquals("Boss besiegt", fights(b).single().title)
        assertTrue(r.won && r.boss!!.lastHit && r.boss!!.trophy)
        assertEquals(1.0, work.share + r.boss!!.share, 1e-9)
        val gained = items(b).mapValues { (i, n) -> n - (before[i] ?: 0) }
        assertEquals(listOf(1, 1, 3), listOf(ItemId.SPEED_8H, ItemId.RELOCATE, ItemId.HERO_XP_L).map { gained[it] ?: 0 })
        assertEquals(0, items(a)[ItemId.SPEED_8H] ?: 0)
        assertEquals(listOf("bert"), trophies())
        assertEquals(listOf(false, true), listOf(a, b).map { p -> w.state(p).achievements.single { it.id == AchievementId.BOSS_1 }.completed })
        listOf(a, b).forEach { assertNull(boss(it)) }
        assertNull(w.exec { ok(mapObjectAt(boss.x, boss.y)) })
        // Nothing happens at the end of the hour any more.
        until(boss.endsAt + 60_000)
        assertEquals(listOf("bert"), trophies())
    }

    /** Alone it takes two marches, and everything goes to the one player. */
    @Test
    fun aloneItTakesTwoMarches() {
        val a = player("anna", 1_000)
        val boss = appear(a)
        w.run { changeTroops(a, UnitType.INFANTRY, 1, 1_000, 0) }
        attack(a, boss, 1_000)
        attack(a, boss, 1_000, HeroId.VIKTOR)
        val times = marches(a).map { it.arriveAt }
        assertEquals(1, times.distinct().size, "beide kommen in derselben Millisekunde an")
        arrive(a)
        val (first, second) = fights(a).map { it.payload as BattleReport }
        assertEquals(1_100, first.defenders.single().stacks.single().before)
        assertEquals(first.boss!!.unitsLeft, second.defenders.single().stacks.single().before, "der zweite trifft auf den Rest")
        assertTrue(second.won)
        assertTrue((first.drops + second.drops).minutes() in 598L + 480..600L + 480, "rund 18 Stunden")
        home(a)
    }

    @Test
    fun itFallsTogetherWithItsLastAttacker() {
        val a = player("anna", 1_000)
        val boss = appear(a)
        w.run { BossT.update({ BossT.units eq 1_100 }) { it[atk] = 1e6; it[hp] = 0.01 } }
        attack(a, boss, 1_000)
        arrive(a)
        val r = fight(a)
        assertTrue(r.attackerWon.not(), "alle Einheiten sind gefallen")
        assertTrue(r.won && r.boss!!.lastHit)
        assertNull(boss(a))
    }

    // ---------------------------------------------------------------- Trophy

    @Test
    fun theTrophyStaysUntilTheNextBossIsBeaten() {
        val a = player("anna", 1_000)
        val b = player("bert", 900)
        val trophy = w.balance.boss.trophy
        fun bonus(p: Long) = trophy.keys.associateWith { k -> w.exec { ok(playerBonuses(p)[k]) } }
        val none = bonus(b)
        fun weaken(boss: BossDto) = w.run { MapObjectT.update({ MapObjectT.id eq boss.objectId!! }) { it[amount] = 10 } }

        val first = appear(a, b)
        weaken(first)
        attack(b, first, 100)
        arrive(b)
        assertEquals(none.mapValues { (k, v) -> v + trophy.getValue(k) }, bonus(b))
        assertEquals(mapOf(BonusKind.BUILD_SPEED to 0.1, BonusKind.GATHER_SPEED to 0.1), w.state(b).trophyBonuses)
        assertEquals(emptyMap(), w.state(a).trophyBonuses)

        val second = appear(a, b)
        until(second.endsAt)
        assertNull(boss(a))
        assertEquals(listOf("bert"), trophies(), "der zweite Boss ist unbesiegt gegangen")

        val third = appear(a, b)
        weaken(third)
        attack(a, third, 100)
        arrive(a)
        assertEquals(listOf("anna"), trophies())
        assertEquals(none, bonus(b))
    }

    // ---------------------------------------------------------------- Rally

    @Test
    fun aRallySharesEverythingByPower() {
        val a = player("anna", 1_000)
        val b = player("bert", 500)
        val c = player("carl", 200)
        alliance(a, b, c)
        val boss = appear(a, b, c)
        val before = listOf(a, b, c).associateWith { items(it) }
        val rally = w.exec { createRally(a, RallyRequest(boss.x, boss.y, 5, HeroId.KAYA, inf(1_000))) }
        w.exec { joinRally(b, rally, RallyJoinRequest(HeroId.KAYA, inf(500))) }
        w.exec { joinRally(c, rally, RallyJoinRequest(HeroId.KAYA, inf(100))) }
        w.advance(5 * 60_000)
        arrive(a)
        val r = listOf(a, b, c).associateWith { fight(it) }
        assertTrue(r.values.all { it.won && it.boss!!.lastHit && it.boss!!.share == 1.0 }, "gemeinsam auf einmal")
        val all = w.app.game.rules.bossLoot(1, 1.0)
        fun near(expected: Long, actual: Long) = assertTrue(actual in expected - 40..expected, "$actual statt $expected")
        listOf(a to 10, b to 5, c to 1).forEach { (p, part) ->
            near(all.value.food * part / 16, r.getValue(p).rewards.food)
            assertEquals(600L * part / 16 + 480L * part / 16, r.getValue(p).drops.minutes(), "Beschleuniger")
        }
        fun gained(p: Long, i: ItemId) = (items(p)[i] ?: 0) - (before.getValue(p)[i] ?: 0)
        assertEquals(listOf(1, 0, 0), listOf(a, b, c).map { gained(it, ItemId.RELOCATE) }, "der Umzugsgutschein geht an die stärkste Armee")
        assertEquals(listOf(7, 3, 0), listOf(a, b, c).map { gained(it, ItemId.HERO_XP_S) }, "6.000 Erfahrung in kleinen Handbüchern")
        assertEquals(listOf(true, true, false), listOf(a, b, c).map { r.getValue(it).boss!!.trophy }, "ein Zehntel reicht nicht")
        assertEquals(setOf("anna", "bert"), trophies().toSet())
        assertEquals(listOf(true, true, false), listOf(a, b, c).map { p -> w.state(p).achievements.single { it.id == AchievementId.BOSS_1 }.completed })
        assertEquals(List(3) { w.balance.badges.perRally.toLong() }, listOf(a, b, c).map { w.state(it).badges })
    }

    @Test
    fun aRallyAloneGetsTheWholeBonusInOnePiece() {
        val a = player("anna", 1_000)
        alliance(a)
        val boss = appear(a)
        w.run { MapObjectT.update({ MapObjectT.id eq boss.objectId!! }) { it[amount] = 10 } }
        w.exec { createRally(a, RallyRequest(boss.x, boss.y, 5, HeroId.KAYA, inf(500))) }
        w.advance(5 * 60_000)
        arrive(a)
        assertEquals(1, items(a)[ItemId.SPEED_8H])
    }

    @Test
    fun aRallyIsCalledOffWhenTheBossIsGone() {
        val a = player("anna", 1_000)
        val b = player("bert", 900)
        val c = player("carl", 300)
        alliance(a, c)
        val boss = appear(b, a, c)
        w.run { MapObjectT.update({ MapObjectT.id eq boss.objectId!! }) { it[amount] = 10 } }
        val rally = w.exec { createRally(a, RallyRequest(boss.x, boss.y, 30, HeroId.KAYA, inf(1_000))) }
        w.exec { joinRally(c, rally, RallyJoinRequest(HeroId.KAYA, inf(300))) }
        attack(b, boss, 200)
        arrive(b)
        assertNull(boss(a))
        assertTrue(marches(a).isEmpty(), "der Marsch des Starters stand noch zu Hause")
        assertEquals(1_000, w.state(a).troops.sumOf { it.home })
        home(c)
        assertEquals(300, w.state(c).troops.sumOf { it.home })
        listOf(a, c).forEach { p -> assertTrue(reports(p).any { r -> (r.payload as? SystemReport)?.title == "Sammelangriff abgebrochen" }, "Nachricht an $p") }
    }

    // ---------------------------------------------------------------- Too late

    @Test
    fun nobodyStartsTooLate() {
        val a = player("anna", 1_000)
        val b = player("bert", 100)
        alliance(a, b)
        val boss = appear(a, b)
        until(boss.endsAt - 6 * 60_000)
        val rally = w.exec { createRally(a, RallyRequest(boss.x, boss.y, 5, HeroId.KAYA, inf(100))) }
        assertRefused(ErrorCode.VALIDATION, w.tryExec { createRally(b, RallyRequest(boss.x, boss.y, 10, HeroId.KAYA, inf(10))) }, "Der Sammelangriff käme zu spät an.")
        assertNotNull(rally)
        until(boss.endsAt - 10_000)
        assertRefused(ErrorCode.VALIDATION, tryAttack(b, boss, 50, HeroId.VIKTOR), "Dein Marsch käme zu spät an.")
        assertEquals(100, w.state(b).troops.sumOf { it.home })
    }

    /** Somebody who joins with slow troops could make the whole rally late. */
    @Test
    fun nobodyMakesARallyLate() {
        val a = player("anna", 1_000)
        val b = player("bert", 100)
        alliance(a, b)
        w.run { changeTroops(a, UnitType.VEHICLE, 1, 100, 0) }
        val boss = appear(b, a)
        val vehicles = listOf(TroopCount(UnitType.VEHICLE, 1, 100))
        val spt = w.balance.units.getValue(UnitType.VEHICLE).secPerTile
        until(boss.endsAt - 5 * 60_000 - (4 * spt * 1_000).toLong() - 2_000)
        val rally = w.exec { createRally(a, RallyRequest(boss.x, boss.y, 5, HeroId.KAYA, vehicles)) }
        assertRefused(ErrorCode.VALIDATION, w.tryExec { joinRally(b, rally, RallyJoinRequest(HeroId.KAYA, inf(100))) }, "Mit diesen Truppen käme der Sammelangriff zu spät an.")
    }

    @Test
    fun whoeverComesTooLateTurnsBackUnharmed() {
        val a = player("anna", 1_000)
        val b = player("bert", 900)
        val boss = appear(b, a)
        w.run { MapObjectT.update({ MapObjectT.id eq boss.objectId!! }) { it[amount] = 10 } }
        attack(a, boss, 1_000)
        attack(b, boss, 200)
        arrive(b)
        assertNull(boss(a))
        arrive(a)
        assertEquals(MarchState.RETURNING to 1_000, marches(a).single().let { it.state to it.troopCount })
        assertTrue(fights(a).isEmpty())
        assertTrue(reports(a).any { it.title == "Ziel nicht verfügbar" })
    }

    // ---------------------------------------------------------------- Everything around it

    @Test
    fun aFightAgainstTheBossEndsNoProtection() {
        val a = player("anna", 1_000)
        w.setLevels(a, Plot.HQ to 5)
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[protectionUntil] = now + 30 * 86_400_000L } }
        val boss = appear(a)
        attack(a, boss, 100)
        arrive(a)
        assertTrue(w.exec { ok(isProtected(a)) })
        assertEquals(0L, w.state(a).badges, "Abzeichen gibt es nur für Sammelangriffe")
        assertEquals(0L, w.state(a).zombiesDefeated)
    }

    /** Its strength is fixed once it is there. */
    @Test
    fun itStaysAsStrongAsItWas() {
        val a = player("anna", 1_000)
        val b = player("bert", 300)
        val boss = appear(b, a)
        w.run { deleteAccount(a, "Test") }
        assertEquals(boss, boss(b))
        attack(b, boss, 300)
        arrive(b)
        assertEquals(1_100, fight(b).defenders.single().stacks.single().before)
        assertTrue(fight(b).rewards != Cost.ZERO)
    }

    @Test
    fun theHolderOfTheTrophyMayDeleteTheAccount() {
        val a = player("anna", 1_000)
        val b = player("bert", 300)
        val boss = appear(b, a)
        w.run { MapObjectT.update({ MapObjectT.id eq boss.objectId!! }) { it[amount] = 1 } }
        attack(a, boss, 500)
        arrive(a)
        assertEquals(listOf("anna"), trophies())
        w.run { deleteAccount(a, "Test") }
        assertEquals(emptyList(), trophies())
    }

    @Test
    fun aLostMarchFillsTheHospitalAndTheRestDies() {
        val a = player("anna", 2_000)
        val boss = appear(a)
        w.run { changeTroops(a, UnitType.INFANTRY, 1, 0, rules.hospitalCapacity(16).toInt() - 400) }
        val places = w.state(a).let { s -> s.limits.hospitalCapacity - s.troops.sumOf { it.wounded.toLong() } }
        attack(a, boss, 1_500)
        arrive(a)
        val s = fight(a).attackers.single().stacks.single()
        assertEquals(1_500, s.wounded + s.dead)
        assertEquals(places, s.wounded.toLong())
        assertEquals(1_500 - places, s.dead.toLong())
    }
}
