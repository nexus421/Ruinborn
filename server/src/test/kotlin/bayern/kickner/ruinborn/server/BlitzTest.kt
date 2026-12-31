package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.activateShield
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.formatTime
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObjects
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.setResearch
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The lightning attack: at the target within three seconds, once in 72 hours (E-165). */
class BlitzTest {
    private var w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int, y: Int, hq: Int = 15, infantry: Int = 1_000): Long {
        val pid = w.register(name)
        w.setFixedLevels(pid, hq)
        w.setLevels(pid, Plot.R1 to 1)
        w.run {
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
            ensureHeroes(pid, hq)
            changeTroops(pid, UnitType.INFANTRY, 1, infantry, 0)
        }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun request(to: Pair<Int, Int>, kind: MarchKind = MarchKind.ATTACK, n: Int = 500, hero: HeroId = HeroId.RHEA, type: UnitType = UnitType.INFANTRY) =
        MarchRequest(kind, hero, listOf(TroopCount(type, 1, n)), to.first, to.second, blitz = true)

    private fun blitz(pid: Long, req: MarchRequest) = w.exec { startMarch(pid, req) }
    private fun refused(pid: Long, req: MarchRequest, code: ErrorCode, text: String) {
        val before = w.state(pid)
        assertRefused(code, w.tryExec { startMarch(pid, req) }, text)
        val after = w.state(pid)
        assertEquals(before.blitzAt to before.troops, after.blitzAt to after.troops, "nothing is used up")
        assertEquals(before.marches, after.marches)
    }
    private fun left(pid: Long) = w.state(pid).marches.single().arriveAt - w.clock.now()

    @Test
    fun aBaseFarAwayIsHitInThreeSeconds() {
        val a = player("anna", 20, 20)
        val b = player("bert", 60, 20, infantry = 0)
        blitz(a, request(60 to 20, n = 1_000))
        assertEquals(3_000, left(a))
        assertEquals(listOf("anna"), w.state(b).incoming.map { it.attacker }, "the victim is warned like before every attack")
        w.advance(3_000)
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
        assertEquals(120_000, left(a), "the way back is the usual one")
        assertEquals(w.clock.now() - 3_000 + 72 * MS_PER_HOUR, w.state(a).blitzAt)
    }

    @Test
    fun gatheringMarchesAreTargetsForAttackAndForAttackAndGather() {
        val a = player("anna", 20, 20)
        val b = player("bert", 60, 20)
        for (kind in listOf(MarchKind.ATTACK, MarchKind.GATHER)) {
            val field = w.placeObject(b, MapObjectKind.FIELD, 1, 3, 0, Resource.WOOD, 100_000)
            w.exec { startMarch(b, MarchRequest(MarchKind.GATHER, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 10)), field.first, field.second)) }
            w.advance(60_000)
            blitz(a, request(field, kind))
            assertEquals(3_000, left(a))
            w.advance(3_000)
            assertEquals(MarchState.GATHERING, w.state(a).marches.single().state, "the winner gathers on")
            w.run { PlayerT.update({ PlayerT.id eq a }) { it[blitzAt] = 0 } }
            w.exec { emergencyRecall(a) }
            w.advance(3_000)
            w.run { PlayerT.update({ PlayerT.id eq a }) { it[emergencyRecallAt] = 0 } }
            w.advance(10 * 60_000)
        }
    }

    @Test
    fun theBossIsATargetToo() {
        w.close()
        w = BalanceCodec.default.let { b -> TestWorld(balance = b.copy(boss = b.boss.copy(daysPerWeek = 7))) }
        val a = player("anna", 5, 5, hq = 16)
        w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        repeat(24 * 12) { if (w.state(a).boss?.objectId == null) w.advance(10 * 60_000) }
        val boss = assertNotNull(w.state(a).boss)
        blitz(a, request(boss.x to boss.y))
        assertEquals(3_000, left(a))
        w.advance(3_000)
        assertTrue(w.state(a).boss!!.unitsLeft < boss.unitsLeft)
    }

    /** Nobody gets slower by it. */
    @Test
    fun whoeverIsThereSoonerAnywayIsNotSlower() {
        val a = player("anna", 20, 20)
        player("bert", 22, 20)
        w.run {
            setResearch(a, Tech.LOGISTICS, 50)
            changeTroops(a, UnitType.VEHICLE, 1, 100, 0)
        }
        blitz(a, request(22 to 20, n = 100, type = UnitType.VEHICLE))
        assertEquals(2_000, left(a))
    }

    @Test
    fun onceIn72Hours() {
        val a = player("anna", 20, 20)
        player("bert", 60, 20, infantry = 5_000)
        blitz(a, request(60 to 20, n = 100))
        val ready = w.clock.now() + 72 * MS_PER_HOUR
        w.advance(72 * MS_PER_HOUR - 60_000)
        val time = w.exec { ok(formatTime(ready)) }
        refused(a, request(60 to 20, n = 100), ErrorCode.REQUIREMENT_NOT_MET, "Der Blitzangriff ist erst ab $time wieder bereit.")
        w.advance(60_000)
        blitz(a, request(60 to 20, n = 100))
        assertEquals(3_000, left(a))
    }

    @Test
    fun aShieldRaisedInTimeStopsItAndItIsGoneAllTheSame() {
        val a = player("anna", 20, 20)
        val b = player("bert", 60, 20)
        val troops = w.state(b).troops
        blitz(a, request(60 to 20))
        w.advance(1_000)
        w.run { activateShield(b, MS_PER_HOUR, "Friedensschild") }
        w.advance(2_000)
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
        assertEquals(troops, w.state(b).troops)
        assertTrue(w.state(a).blitzAt!! > w.clock.now())
    }

    /** Three painful defeats start the recovery shield (E-102). A whole alliance cannot do more with it either. */
    @Test
    fun theFourthAttackInARowMeetsTheRecoveryShield() {
        val victim = player("vera", 60, 20, infantry = 100)
        val attackers = (1..4).map { player("held$it", 20, 10 + it * 3, infantry = 2_000) }
        attackers.forEachIndexed { i, a ->
            if (i < 3) w.run { changeTroops(victim, UnitType.INFANTRY, 1, 200, 0) }
            blitz(a, request(60 to 20, n = 1_500))
            // The last one sets out while the third is still on its way.
            if (i != 2) w.advance(3_000)
        }
        val fought = attackers.map { a -> w.exec { ok(reportList(a, null, 10)) }.count { it.kind == ReportKind.BATTLE } }
        assertEquals(listOf(1, 1, 1, 0), fought)
    }

    @Test
    fun theGameSpeedDoesNotMatter() {
        w.close()
        w = TestWorld(gameSpeed = 20.0)
        val a = player("anna", 5, 20)
        player("bert", 90, 20)
        blitz(a, request(90 to 20))
        assertEquals(3_000, left(a))
        assertEquals(w.clock.now() + 72 * MS_PER_HOUR, w.state(a).blitzAt)
    }

    @Test
    fun belowHq15ThereIsNone() {
        val a = player("anna", 20, 20, hq = 14)
        player("bert", 26, 20, hq = 14)
        assertNull(w.state(a).blitzAt)
        refused(a, request(26 to 20), ErrorCode.REQUIREMENT_NOT_MET, "Den Blitzangriff gibt es ab HQ 15.")
        w.setFixedLevels(a, 15)
        assertEquals(0L, w.state(a).blitzAt)
    }

    @Test
    fun onlyAgainstPlayersAndTheBoss() {
        val a = player("anna", 20, 20)
        val friend = player("bert", 24, 20)
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(friend, aid) }
        val text = "Der Blitzangriff geht nur gegen Spieler und den Boss."
        val zombies = w.placeObject(a, MapObjectKind.ZOMBIE, 1, 5)
        val field = w.placeObject(a, MapObjectKind.FIELD, 1, 0, 5, Resource.WOOD, 100_000)
        val outpost = w.exec { ok(mapObjects().first { it.kind == MapObjectKind.OUTPOST }) }
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[maxZombieLevel] = 30 } }
        refused(a, request(zombies), ErrorCode.TARGET_INVALID, text)
        refused(a, request(outpost.x to outpost.y), ErrorCode.TARGET_INVALID, text)
        refused(a, request(field, MarchKind.GATHER), ErrorCode.TARGET_INVALID, text)
        refused(a, request(24 to 20, MarchKind.REINFORCE), ErrorCode.TARGET_INVALID, text)
        player("carl", 30, 20)
        refused(a, MarchRequest(MarchKind.SCOUT, x = 30, y = 20, blitz = true), ErrorCode.TARGET_INVALID, text)
    }

    /** Whatever else is wrong does not cost the attack. */
    @Test
    fun aRefusedAttackIsNotUsedUp() {
        val a = player("anna", 20, 20)
        val b = player("bert", 60, 20)
        refused(a, request(60 to 20, n = 5_000), ErrorCode.NOT_ENOUGH_TROOPS, "Nicht genug Truppen zu Hause.")
        w.run { activateShield(b, MS_PER_HOUR, "Friedensschild") }
        refused(a, request(60 to 20), ErrorCode.TARGET_SHIELDED, "Die Basis ist geschützt.")
    }
}
