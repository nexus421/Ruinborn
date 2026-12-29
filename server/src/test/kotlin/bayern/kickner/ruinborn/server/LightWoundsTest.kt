package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.engine.BattleOutcome
import bayern.kickner.ruinborn.server.engine.BattleSetup
import bayern.kickner.ruinborn.server.engine.Fighter
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.fight
import bayern.kickner.ruinborn.server.engine.homeFighter
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.toReport
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.StackReport
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Against zombies a clearly superior army keeps most of its fallen: they are only lightly wounded and march on (E-126). */
class LightWoundsTest {
    private val w = TestWorld()
    private val rules get() = w.app.game.rules

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, infantry: Int, shooters: Int = 0): Long {
        val id = w.register(name)
        w.setFixedLevels(id, 16)
        w.run {
            changeTroops(id, UnitType.INFANTRY, 1, infantry - 200, 0)
            changeTroops(id, UnitType.SHOOTER, 2, shooters, 0)
        }
        return id
    }

    private fun zombies(level: Int) = Fighter(null, "Zombies", null, 0, null, emptyList(), Bonuses.NONE, monster = rules.zombie(level), monsterLevel = level)

    /** Zombies of [level] attack the troops at home, like a horde does with a garrison. */
    private fun attacked(pid: Long, level: Int): BattleOutcome = w.exec {
        ok(fight(BattleSetup(vsMonsters = true, wallBonus = 0.0).apply { attackers += zombies(level); defenders += homeFighter(pid) }))
    }

    private fun lost(s: StackReport) = s.wounded + s.dead + s.light
    private fun wounded(pid: Long) = w.state(pid).troops.sumOf { it.wounded }
    private fun home(pid: Long) = w.state(pid).troops.sumOf { it.home }

    @Test
    fun theSmallerTheLossesTheFewerNeedTheHospital() {
        val pid = player("anna", 3_000, 1_000)
        val shares = mutableListOf<Double>()
        (1..14).forEach { level ->
            w.run { troops(pid).forEach { t -> changeTroops(pid, t.type, t.tier, (if (t.type == UnitType.INFANTRY) 3_000 else 1_000) - t.home, -t.wounded) } }
            val stacks = attacked(pid, level).defenders.single().toReport().stacks
            val all = stacks.sumOf { lost(it) }
            val share = rules.hospitalShare(all, 4_000)
            stacks.forEach { s ->
                assertTrue(abs(lost(s) * share - (s.wounded + s.dead)) <= 1.0, "Stufe $level: $s")
                assertEquals(s.before - s.wounded - s.dead, s.survived, "leicht Verletzte gehören zu den Überlebenden")
                assertTrue(s.light in 0..s.survived)
            }
            assertEquals(stacks.sumOf { it.wounded + it.dead }, wounded(pid), "Stufe $level: das Lazarett hat Platz für alle")
            assertEquals(4_000 - wounded(pid), home(pid))
            if (all > 0) shares += (stacks.sumOf { it.wounded + it.dead }).toDouble() / all
        }
        assertEquals(shares.sorted(), shares, "stärkere Zombies, größerer Anteil")
        assertTrue(shares.first() < 0.1 && shares.last() > 0.3, "$shares")
    }

    @Test
    fun whoeverLosesHasNobodyLightlyWounded() {
        val pid = player("anna", 200)
        val out = attacked(pid, 12)
        assertTrue(out.attackerWon)
        val s = out.defenders.single().toReport().stacks.single()
        assertEquals(listOf(200, 0, 0), listOf(s.wounded + s.dead, s.light, s.survived))
        assertEquals(0, home(pid))
    }

    @Test
    fun theReportAndTheMarchAgree() {
        val pid = player("anna", 2_500)
        val (x, y) = w.placeObject(pid, MapObjectKind.ZOMBIE, 1)
        w.exec { startMarch(pid, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 60)), x, y)) }
        w.advance(w.state(pid).marches.single().arriveAt - w.clock.now())
        val report = w.exec { ok(reportList(pid, null, 5)) }.map { r -> w.exec { openReport(pid, r.id) }.payload }.filterIsInstance<BattleReport>().single()
        val s = report.attackers.single().stacks.single()
        assertEquals(s.survived, w.state(pid).marches.single().troopCount)
        assertEquals(s.wounded + s.dead, wounded(pid) + s.dead)
        assertEquals(rules.hospitalShare(lost(s), 60).let { (lost(s) * it + 1e-9).toInt() }, s.wounded + s.dead)
    }

    /** In a joint fight everybody counts for themselves: the losses of the weak do not send the strong to the hospital. */
    @Test
    fun everybodyInAJointFightCountsForThemselves() {
        val a = player("anna", 3_000)
        val b = player("bert", 300)
        val out = w.exec { ok(fight(BattleSetup(vsMonsters = true, wallBonus = 0.0).apply { attackers += zombies(10); defenders += homeFighter(a); defenders += homeFighter(b) })) }
        out.defenders.zip(listOf(a to 3_000, b to 300)).forEach { (f, p) ->
            val s = f.toReport().stacks.single()
            assertTrue(lost(s) > 0 && s.light > 0, "$s")
            assertEquals((lost(s) * rules.hospitalShare(lost(s), p.second) + 1e-9).toInt(), s.wounded + s.dead)
            assertEquals(s.wounded, wounded(p.first))
        }
    }

    /** Losses between players must hurt, otherwise attacks would be free and the weaker ones pay for it. */
    @Test
    fun betweenPlayersNobodyIsSpared() {
        val a = player("anna", 3_000)
        val b = player("bert", 300)
        val out = w.exec { ok(fight(BattleSetup(vsMonsters = false, wallBonus = 0.0).apply { attackers += homeFighter(a); defenders += homeFighter(b) })) }
        assertTrue(out.attackerWon)
        val stacks = (out.attackers + out.defenders).flatMap { it.toReport().stacks }
        assertTrue(stacks.all { it.light == 0 } && stacks.first().let { it.wounded > 0 && it.wounded < it.before * 0.3 }, "$stacks")
    }

    @Test
    fun aFullHospitalStillKills() {
        val pid = player("anna", 3_000)
        w.setLevels(pid, Plot.LAZARETT to 1)
        val room = w.state(pid).limits.hospitalCapacity.toInt()
        w.run { changeTroops(pid, UnitType.INFANTRY, 1, 0, room - 5) }
        // A win that costs something: not everybody is spared, not everybody falls.
        val level = (1..20).first { rules.zombieForecast(listOf(TroopCount(UnitType.INFANTRY, 1, 3_000)), Bonuses.NONE, it)!!.rating == FightRating.GOOD }
        val s = attacked(pid, level).defenders.single().toReport().stacks.single()
        assertEquals(5, s.wounded)
        assertTrue(s.dead > 0 && s.light > 0, "$s")
    }
}
