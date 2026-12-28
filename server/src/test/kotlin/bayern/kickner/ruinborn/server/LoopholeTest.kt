package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AllianceTechT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.cancelRally
import bayern.kickner.ruinborn.server.engine.cancelTimer
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.dailyRows
import bayern.kickner.ruinborn.server.engine.defenseHero
import bayern.kickner.ruinborn.server.engine.donate
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.helpAll
import bayern.kickner.ruinborn.server.engine.homeTroops
import bayern.kickner.ruinborn.server.engine.isProtected
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.requestHelp
import bayern.kickner.ruinborn.server.engine.setHeroLevel
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.techState
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update

/** Ways to get something out of nothing or to hide behind a rule, found in the review of 28.12.2026 (E-101 to E-106). */
class LoopholeTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** A player at ([x], [y]) without beginner protection and with [troops] infantry at home. */
    private fun player(name: String, hq: Int, x: Int, y: Int, troops: Int = 1000): Long {
        val id = w.register(name)
        w.setFixedLevels(id, hq)
        w.placeBase(id, x, y)
        w.run {
            ensureHeroes(id, hq)
            changeTroops(id, UnitType.INFANTRY, 1, troops - 200, 0)
            PlayerT.update({ PlayerT.id eq id }) { it[protectionUntil] = 0 }
        }
        return id
    }

    private fun alliance(tag: String, leader: Long, vararg members: Long) {
        w.exec { createAlliance(leader, AllianceCreateRequest("Allianz $tag", tag, JoinMode.OPEN)) }
        val id = w.exec { ok(allianceIdOf(leader)!!) }
        members.forEach { m -> w.exec { joinAlliance(m, id) } }
    }

    private fun attack(from: Long, x: Int, y: Int, troops: Int, hero: HeroId = HeroId.RHEA) =
        w.exec { startMarch(from, MarchRequest(MarchKind.ATTACK, hero, inf(troops), x, y)) }

    /** Advances until all marches of the player are home. */
    private fun home(pid: Long) {
        while (w.state(pid).marches.isNotEmpty()) w.advance(10_000)
    }

    // ---------------------------------------------------------------- Badges for help (E-101)

    private fun startHelpCancel(owner: Long, helpers: List<Long>) {
        w.exec { build(owner, BuildRequest(Plot.MAUER)) }
        val t = w.exec { ok(timers(owner).first().id) }
        w.exec { requestHelp(owner, t) }
        helpers.forEach { h -> w.run { helpAll(h) } }
        w.exec { cancelTimer(owner, t) }
    }

    @Test
    fun badgesForHelpAreLimitedPerDay() {
        val a = player("anna", 20, 10, 10)
        val b = player("bert", 20, 12, 10)
        alliance("AAA", a, b)
        w.setLevels(a, Plot.MAUER to 15)
        w.run { credit(a, Cost(90_000_000, 90_000_000, 90_000_000)) }
        repeat(35) { startHelpCancel(a, listOf(b)) }
        assertEquals(30, w.state(b).badges)
        assertEquals(35, w.exec { ok(dailyRows(b).getValue(DailyTask.COMRADE).progress) }, "geholfen werden darf weiter")
        // Combat badges and donations have limits of their own.
        w.run { credit(b, Cost(10_000, 10_000, 10_000)) }
        w.exec { donate(b, AllianceTech.GATHER) }
        assertEquals(31, w.state(b).badges)
        w.advance(MS_PER_DAY)
        startHelpCancel(a, listOf(b))
        assertEquals(32, w.state(b).badges, "am nächsten Tag wieder")
    }

    // ---------------------------------------------------------------- Recovery shield (E-102)

    @Test
    fun aDefeatWithoutDamageGivesNoRecoveryShield() {
        val a = player("anna", 16, 10, 10)
        val f = player("fred", 16, 11, 10)
        alliance("AAA", a)
        w.run { credit(a, Cost(200_000, 200_000, 200_000)) }
        // The whole army waits in a rally, the base is empty.
        val (x, y) = w.placeObject(a, MapObjectKind.NEST, 1, dx = 0, dy = 5)
        val rally = w.exec { createRally(a, RallyRequest(x, y, 30, HeroId.RHEA, inf(1000))) }
        repeat(3) { attack(f, 10, 10, 1); home(f) }
        assertEquals(0, w.state(a).shieldUntil)
        w.exec { cancelRally(a, rally) }
        assertFalse(w.exec { ok(isProtected(a)) })
    }

    @Test
    fun threeDefeatsThatHurtGiveARecoveryShieldEveryTime() {
        val a = player("anna", 16, 10, 10, troops = 0)
        val raiders = listOf(player("rita", 16, 11, 10, 6000), player("rolf", 16, 10, 12, 6000))
        repeat(2) { round ->
            w.run { PlayerT.update({ PlayerT.id eq a }) { it[food] = 400_000.0; it[wood] = 400_000.0; it[steel] = 400_000.0 } }
            repeat(3) { i ->
                assertFalse(w.exec { ok(isProtected(a)) }, "Runde $round, Angriff $i")
                raiders[i % 2].let { attack(it, 10, 10, 6000); home(it) }
            }
            assertTrue(w.state(a).shieldUntil > w.clock.now(), "drei Plünderungen in Runde $round")
            // An own attack ends the shield, the counting starts at zero again and needs no waiting time.
            w.run { changeTroops(a, UnitType.INFANTRY, 1, 1, 0) }
            attack(a, 11, 10, 1)
            home(a)
            w.run { changeTroops(a, UnitType.INFANTRY, 1, -homeTroops(a).sumOf { it.count }, 0) }
        }
    }

    @Test
    fun lostTroopsCountAsDamage() {
        val a = player("anna", 16, 10, 10, troops = 300)
        val r = player("rita", 16, 11, 10, 9000)
        // Nothing to loot, but every attack costs a third of the army or more.
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[food] = 0.0; it[wood] = 0.0; it[steel] = 0.0 } }
        repeat(3) {
            w.run { changeTroops(a, UnitType.INFANTRY, 1, 100, 0) }
            attack(r, 10, 10, 3000)
            home(r)
        }
        assertTrue(w.state(a).shieldUntil > w.clock.now())
    }

    // ---------------------------------------------------------------- Shield and own attack (E-103)

    private fun shield(pid: Long) = w.tryExec { useItem(pid, ItemUseRequest(ItemId.SHIELD_8H, 1)) }

    @Test
    fun noShieldWhileTheOwnAttackIsOnItsWay() {
        val a = player("anna", 16, 10, 10)
        player("bert", 16, 20, 10, troops = 0)
        w.run { addItem(a, ItemId.SHIELD_8H, 2) }
        attack(a, 20, 10, 500)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, shield(a))
        assertEquals(2, w.state(a).items.first { it.item == ItemId.SHIELD_8H }.count, "das Schild bleibt im Inventar")
        while (w.state(a).marches.first().state == MarchState.OUTBOUND) w.advance(5_000)
        w.exec { useItem(a, ItemUseRequest(ItemId.SHIELD_8H, 1)) }
        assertTrue(w.exec { ok(isProtected(a)) }, "auf dem Rückweg wieder erlaubt")
    }

    @Test
    fun noShieldWhileAnAttackOnAGatheringMarchIsOnItsWay() {
        val a = player("anna", 16, 10, 10)
        val b = player("bert", 16, 20, 10)
        val (x, y) = w.placeObject(b, MapObjectKind.FIELD, 1, dx = 1, res = Resource.FOOD, amount = 30_000)
        w.exec { startMarch(b, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(100), x, y)) }
        w.advance(20_000)
        w.run { addItem(a, ItemId.SHIELD_8H, 1) }
        attack(a, x, y, 500)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, shield(a))
    }

    @Test
    fun noShieldWhileARallyAgainstAPlayerIsWaitingOrMarching() {
        val a = player("anna", 16, 10, 10)
        val c = player("carl", 16, 11, 10)
        player("bert", 16, 20, 10, troops = 0)
        alliance("AAA", a, c)
        w.run { listOf(a, c).forEach { addItem(it, ItemId.SHIELD_8H, 1) } }
        val rally = w.exec { createRally(a, RallyRequest(20, 10, 5, HeroId.RHEA, inf(500))) }
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, shield(a))
        w.exec { useItem(c, ItemUseRequest(ItemId.SHIELD_8H, 1)) }
        w.exec { joinRally(c, rally, RallyJoinRequest(HeroId.RHEA, inf(500))) }
        w.run { addItem(c, ItemId.SHIELD_8H, 1) }
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, shield(c))
        w.advance(5 * 60_000 + 10_000)
        assertEquals(MarchState.OUTBOUND, w.state(c).marches.first().state)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, shield(c))
    }

    @Test
    fun zombiesNestsAndGatheringDoNotBlockTheShield() {
        val a = player("anna", 16, 10, 10)
        alliance("AAA", a)
        w.run { addItem(a, ItemId.SHIELD_8H, 1) }
        val (zx, zy) = w.placeObject(a, MapObjectKind.ZOMBIE, 1, dx = 8)
        val (fx, fy) = w.placeObject(a, MapObjectKind.FIELD, 1, dx = 0, dy = 8, res = Resource.FOOD, amount = 30_000)
        val (nx, ny) = w.placeObject(a, MapObjectKind.NEST, 1, dx = 8, dy = 8)
        attack(a, zx, zy, 100)
        w.exec { startMarch(a, MarchRequest(MarchKind.GATHER, HeroId.VIKTOR, inf(100), fx, fy)) }
        w.exec { createRally(a, RallyRequest(nx, ny, 5, HeroId.KAYA, inf(100))) }
        w.exec { useItem(a, ItemUseRequest(ItemId.SHIELD_8H, 1)) }
        assertTrue(w.exec { ok(isProtected(a)) })
    }

    // ---------------------------------------------------------------- Attack limit both ways (E-104)

    private fun tryAttack(from: Long, x: Int, y: Int) = w.tryExec { startMarch(from, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(10), x, y)) }

    @Test
    fun belowHq15NobodyMayAttackSomebodyMuchStronger() {
        val small = player("klein", 12, 10, 10)
        player("gross", 45, 20, 10)
        player("mittel", 17, 20, 14)
        assertRefused(ErrorCode.LEVEL_GAP, tryAttack(small, 20, 10), "Dieses Ziel ist zu stark für dich (HQ-Abstand).")
        assertRefused(ErrorCode.LEVEL_GAP, w.tryExec { startMarch(small, MarchRequest(MarchKind.SCOUT, x = 20, y = 10)) })
        w.exec { startMarch(small, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(10), 20, 14)) }
        val open = player("offen", 15, 10, 20)
        w.exec { startMarch(open, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(10), 20, 10)) }
    }

    @Test
    fun gatheringMarchesOfTheStrongAreSafeFromTheSmallToo() {
        val small = player("klein", 14, 10, 10)
        val big = player("gross", 20, 20, 10)
        val (x, y) = w.placeObject(big, MapObjectKind.FIELD, 1, dx = 1, res = Resource.FOOD, amount = 30_000)
        w.exec { startMarch(big, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(100), x, y)) }
        w.advance(20_000)
        assertRefused(ErrorCode.LEVEL_GAP, tryAttack(small, x, y))
    }

    @Test
    fun smallMembersMayJoinARallyAgainstTheStrongButNotStartIt() {
        val lead = player("lena", 40, 10, 10)
        val small = player("klein", 12, 11, 10)
        val big = player("gross", 45, 20, 10, troops = 0)
        w.run { credit(big, Cost(900_000_000, 900_000_000, 900_000_000)) }
        alliance("AAA", lead, small)
        assertRefused(ErrorCode.LEVEL_GAP, w.tryExec { createRally(small, RallyRequest(20, 10, 5, HeroId.RHEA, inf(10))) })
        val rally = w.exec { createRally(lead, RallyRequest(20, 10, 5, HeroId.RHEA, inf(100))) }
        w.exec { joinRally(small, rally, RallyJoinRequest(HeroId.RHEA, inf(100))) }
        w.advance(5 * 60_000 + 1_000)
        assertEquals(MarchState.OUTBOUND, w.state(small).marches.first().state, "der Sammelangriff ist gestartet")
        while (w.state(small).marches.firstOrNull()?.state == MarchState.OUTBOUND) w.advance(5_000)
        assertTrue(w.state(small).marches.first().cargo!!.total > 0, "und hat gekämpft")
    }

    // ---------------------------------------------------------------- Badges for real fights only (E-105)

    @Test
    fun aHopelessRallyGivesNoBadges() {
        val a = player("anna", 16, 10, 10)
        alliance("AAA", a)
        val (x, y) = w.placeObject(a, MapObjectKind.NEST, 10, dx = 3)
        w.exec { createRally(a, RallyRequest(x, y, 5, HeroId.RHEA, inf(1))) }
        w.advance(10 * 60_000)
        assertEquals(0, w.state(a).badges)
    }

    @Test
    fun aRallyThatLosesNarrowlyGivesBadges() {
        val a = player("anna", 16, 10, 10, troops = 5000)
        alliance("AAA", a)
        val (x, y) = w.placeObject(a, MapObjectKind.NEST, 1, dx = 3)
        // A third of the combat power of the nest: 3,000 zombies of 58 against 2,000 infantry of 32.
        w.exec { createRally(a, RallyRequest(x, y, 5, HeroId.RHEA, inf(2000))) }
        w.advance(10 * 60_000)
        assertEquals(w.balance.badges.perRally, w.state(a).badges)
    }

    @Test
    fun reinforcementsGetNoBadgesForAPinprick() {
        val a = player("anna", 16, 10, 10)
        val c = player("carl", 16, 11, 10)
        val f = player("fred", 16, 12, 10, 3000)
        alliance("AAA", a, c)
        w.exec { startMarch(c, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(500), 10, 10)) }
        w.advance(60_000)
        attack(f, 10, 10, 1)
        home(f)
        assertEquals(0, w.state(c).badges)
        attack(f, 10, 10, 2000)
        home(f)
        assertEquals(w.balance.badges.perReinforcement, w.state(c).badges)
    }

    // ---------------------------------------------------------------- Donations of a finished alliance (E-106)

    @Test
    fun aFinishedAllianceStillTakesDonations() {
        val a = player("anna", 20, 10, 10)
        alliance("AAA", a)
        w.run {
            val id = allianceIdOf(a)!!
            AllianceTech.entries.forEach { t -> AllianceTechT.insert { it[allianceId] = id; it[category] = t; it[level] = 5; it[progress] = 0 } }
            credit(a, Cost(1_000_000, 1_000_000, 1_000_000))
        }
        val before = w.amount(a, Resource.FOOD)
        repeat(5) { w.exec { donate(a, AllianceTech.GATHER) } }
        val s = w.state(a)
        assertTrue(s.daily.first { it.task == DailyTask.COMRADE }.let { it.progress >= it.target }, "„Kamerad“ geht auch allein")
        assertEquals(5, s.badges)
        assertEquals(before - 5 * w.app.game.rules.donationCost(AllianceTech.GATHER, 5).food, w.amount(a, Resource.FOOD))
        assertEquals(5 to 0, w.exec { ok(techState(allianceIdOf(a)!!).getValue(AllianceTech.GATHER)) })
    }

    // ---------------------------------------------------------------- Defense hero (E-107)

    @Test
    fun theHeroWhoHelpsTheTroopsDefends() {
        val a = player("anna", 50, 10, 10, troops = 1000)
        fun hero() = w.exec { ok(defenseHero(a)!!.hero) }
        w.run { setHeroLevel(a, HeroId.VIKTOR, 30, 0); setHeroLevel(a, HeroId.RHEA, 10, 0); setHeroLevel(a, HeroId.NOVA, 20, 0) }
        assertEquals(HeroId.RHEA, hero(), "Infanterie zu Hause, Herakles hilft nur gegen Zombies")
        w.run { changeTroops(a, UnitType.INFANTRY, 1, -1000, 0); changeTroops(a, UnitType.SHOOTER, 1, 1000, 0) }
        assertEquals(HeroId.NOVA, hero(), "Schützen zu Hause")
        w.run { changeTroops(a, UnitType.SHOOTER, 1, -1000, 0) }
        assertEquals(HeroId.VIKTOR, hero(), "ohne Truppen zählt die Stufe")
    }
}
