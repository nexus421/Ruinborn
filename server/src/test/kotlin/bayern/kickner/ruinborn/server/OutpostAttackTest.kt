package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.mapObject
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.outpost
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.setOutpostOwner
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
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
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** A single march takes an outpost from the zombies, no rally and no second player needed (E-93). */
class OutpostAttackTest {
    /** 30 seconds per tile: 3 minutes from the bases of these tests to the first outpost, whatever pace the real balance has. */
    private val w = TestWorld(balance = BalanceCodec.default.let { b -> b.copy(units = b.units.mapValues { it.value.copy(secPerTile = 30.0) }) })

    @AfterTest
    fun tearDown() = w.close()

    /** HQ 15 with 3,000 strong infantry, 6 tiles from the first outpost. */
    private fun near(name: String, dy: Int = 0): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 15, Plot.MAUER to 14, Plot.SAMMELPUNKT to 15, Plot.LAZARETT to 10)
        w.run {
            ensureHeroes(pid, 15)
            changeTroops(pid, UnitType.INFANTRY, 5, 3_000, 0)
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
        }
        w.placeBase(pid, 26, 20 + dy)
        return pid
    }

    private fun alliance(tag: String, vararg members: Long): Long {
        val aid = w.exec { createAlliance(members.first(), AllianceCreateRequest("Allianz $tag", tag, JoinMode.OPEN, "")) }
        members.drop(1).forEach { m -> w.exec { joinAlliance(m, aid) } }
        return aid
    }

    private fun holder(site: Int) = w.exec { ok(outpost(site)!!) }.allianceId
    private fun give(site: Int, allianceId: Long?) = w.run { setOutpostOwner(outpost(site)!!, allianceId) }
    private fun place(site: Int) = w.exec { ok(mapObject(outpost(site)!!.objectId)!!) }
    private fun infantry(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 5, n))

    private fun tryAttack(pid: Long, site: Int, n: Int = 1_500, hero: HeroId = HeroId.RHEA): Res<Long> =
        place(site).let { o -> w.tryExec { startMarch(pid, MarchRequest(MarchKind.ATTACK, hero, infantry(n), o.x, o.y)) } }

    private fun attack(pid: Long, site: Int, n: Int = 1_500, hero: HeroId = HeroId.RHEA): Long =
        place(site).let { o -> w.exec { startMarch(pid, MarchRequest(MarchKind.ATTACK, hero, infantry(n), o.x, o.y)) } }

    private fun tryRally(pid: Long, site: Int): Res<Long> = place(site).let { o -> w.tryExec { createRally(pid, RallyRequest(o.x, o.y, 5, HeroId.VIKTOR, infantry(10))) } }

    private fun minutes(n: Int) = w.advance(n * 60_000L)

    private fun reports(pid: Long, kind: ReportKind) =
        w.exec { ok(reportList(pid, null, 30)) }.filter { it.kind == kind }.map { r -> w.exec { openReport(pid, r.id) }.payload }

    private fun battles(pid: Long) = reports(pid, ReportKind.BATTLE).map { it as BattleReport }

    /** The march is on its way home without a battle, and the player knows why. */
    private fun assertTurnedBack(pid: Long, reason: String) {
        assertEquals(listOf(MarchState.RETURNING), w.state(pid).marches.map { it.state })
        assertEquals(emptyList(), battles(pid))
        val texts = reports(pid, ReportKind.SYSTEM).map { (it as SystemReport).text }
        assertTrue(texts.any { "kehrt um" in it && it.endsWith(reason) }, texts.toString())
        minutes(4)
        assertEquals(3_000, w.state(pid).troops.single { it.tier == 5 }.home, "alle wieder zu Hause")
    }

    @Test
    fun aPlayerAloneTakesAnOutpostAndStaysThere() {
        val a = near("anna")
        val aid = alliance("AAA", a)
        val xp = w.state(a).heroes.first { it.hero == HeroId.RHEA }.xp
        val chests = w.state(a).items.filter { it.item.isChest }
        attack(a, 1)
        minutes(4)
        assertEquals(aid, holder(1))
        val battle = battles(a).single()
        assertEquals(Triple(MarchKind.ATTACK, "Großfarm", true), Triple(battle.marchKind, battle.targetName, battle.won))
        val s = w.state(a)
        val march = s.marches.single()
        assertEquals(MarchKind.GARRISON to MarchState.STATIONED, march.kind to march.state)
        assertEquals(battle.attackers.single().stacks.sumOf { it.survived }, march.troopCount)
        assertEquals(0.05, s.allianceBonuses[BonusKind.PROD_FOOD])
        assertTrue(s.achievements.single { it.id == AchievementId.OUTPOST }.completed)
        // The land is the reward. Badges and the achievement for rallies stay with rallies.
        assertFalse(s.achievements.single { it.id == AchievementId.RALLY_FIGHT }.completed)
        assertEquals(0L, s.badges)
        assertEquals(xp, s.heroes.first { it.hero == HeroId.RHEA }.xp)
        assertEquals(chests, s.items.filter { it.item.isChest })
        w.exec { recall(a, march.id) }
        assertEquals(aid, holder(1), "auch ohne Besatzung gehört er der Allianz")
    }

    @Test
    fun theGuardsAreAtFullStrengthForEveryAttack() {
        val a = near("anna")
        alliance("AAA", a)
        val guards = w.app.game.rules.nest(1).count
        repeat(2) {
            attack(a, 1, 200)
            minutes(8)
        }
        assertEquals(null, holder(1))
        val battles = battles(a)
        assertEquals(listOf(false, false), battles.map { it.won })
        battles.forEach { b ->
            val stack = b.defenders.single().stacks.single()
            assertEquals(guards, stack.before)
            assertTrue(stack.survived < guards, "der Angriff hat Zombies getötet")
        }
        assertTrue(w.state(a).marches.isEmpty())
    }

    @Test
    fun theFirstOfTwoAttacksStaysAndTheSecondTurnsBack() {
        val a = near("anna")
        val aid = alliance("AAA", a)
        attack(a, 1, 1_500)
        minutes(1)
        attack(a, 1, 1_000, HeroId.VIKTOR)
        minutes(3)
        assertEquals(aid, holder(1))
        assertEquals(1, battles(a).size)
        assertEquals(setOf(HeroId.RHEA to MarchState.STATIONED, HeroId.VIKTOR to MarchState.RETURNING), w.state(a).marches.map { it.heroId to it.state }.toSet())
        val texts = reports(a, ReportKind.SYSTEM).map { (it as SystemReport).text }
        assertTrue(texts.any { it.endsWith("Der Außenposten gehört bereits deiner Allianz.") }, texts.toString())
    }

    @Test
    fun turnsBackIfAnotherAllianceWasFaster() {
        val a = near("anna")
        val f = near("fred", 4)
        alliance("AAA", a)
        val other = alliance("FFF", f)
        attack(a, 1)
        minutes(1)
        give(1, other)
        assertEquals(emptyList(), w.state(f).incoming, "keine Warnung, der Marsch kehrt um")
        minutes(3)
        assertEquals(other, holder(1))
        assertTurnedBack(a, "Der Außenposten gehört inzwischen einer Allianz.")
    }

    @Test
    fun turnsBackIfThePlayerLeftTheAlliance() {
        val a = near("anna")
        val b = near("bert", 2)
        alliance("AAA", b, a)
        attack(a, 1)
        w.exec { leaveAlliance(a) }
        minutes(4)
        assertEquals(null, holder(1))
        assertTurnedBack(a, "Du bist in keiner Allianz mehr.")
    }

    @Test
    fun turnsBackIfTheAllianceLostTheOutpostMeanwhile() {
        val a = near("anna")
        val aid = alliance("AAA", a)
        attack(a, 1)
        give(1, aid)
        give(1, null)
        minutes(4)
        assertEquals(null, holder(1))
        assertTurnedBack(a, "Deine Allianz hat den Außenposten gerade erst verloren.")
    }

    @Test
    fun marchesOnTheirWayCountTowardsTheLimit() {
        val a = near("anna")
        val b = near("bert", 2)
        val aid = alliance("AAA", a, b)
        listOf(2, 3).forEach { give(it, aid) }
        val first = attack(a, 1) // the third outpost, if it works
        val full = "Eine Allianz kann höchstens 3 Außenposten halten."
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, tryAttack(b, 4), full)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, tryRally(b, 4), full)
        val second = attack(b, 1, 10) // the same one is fine
        w.exec { recall(a, first) }
        w.exec { recall(b, second) }
        minutes(1)
        attack(b, 4, 10, HeroId.VIKTOR)
    }

    @Test
    fun turnsBackIfTheAllianceHasEnoughOutpostsByThen() {
        val a = near("anna")
        val aid = alliance("AAA", a)
        listOf(2, 3).forEach { give(it, aid) }
        attack(a, 1)
        give(5, aid)
        minutes(4)
        assertEquals(null, holder(1))
        assertTurnedBack(a, "Eine Allianz kann höchstens 3 Außenposten halten.")
    }

    @Test
    fun everyMemberMayAttackButOnlyZombies() {
        val a = near("anna")
        val b = near("bert", 2)
        val f = near("fred", 4)
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, tryAttack(b, 1), "Außenposten kann nur eine Allianz einnehmen.")
        val aid = alliance("AAA", a, b)
        val other = alliance("FFF", f)
        give(1, aid)
        assertRefused(ErrorCode.TARGET_INVALID, tryAttack(b, 1), "Der Außenposten gehört bereits deiner Allianz.")
        give(2, other)
        // Not even the leader, and not even in the battle time.
        w.advance(6 * 3_600_000L)
        assertRefused(ErrorCode.TARGET_INVALID, tryAttack(a, 2), "Außenposten einer anderen Allianz sind nur per Sammelangriff angreifbar.")
        give(1, null)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, tryAttack(b, 1))
        attack(b, 3) // an ordinary member
        assertTrue(w.state(a).marches.isEmpty() && w.state(f).marches.isEmpty())
    }

    @Test
    fun ownProtectionStays() {
        val a = near("anna")
        alliance("AAA", a)
        val until = w.clock.now() + 3_600_000
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[shieldUntil] = until } }
        attack(a, 1)
        minutes(4)
        assertIs<BattleReport>(battles(a).single())
        assertEquals(until, w.state(a).shieldUntil)
    }
}
