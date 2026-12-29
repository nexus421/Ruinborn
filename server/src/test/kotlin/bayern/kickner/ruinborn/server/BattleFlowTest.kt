package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.EventPayload
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.allMarches
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.heal
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.placeBase
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.combat.loot
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleParticipant
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/**
 * Battles between players down to the last unit: whoever falls is missing afterwards, whoever survives is still there,
 * and loot only changes hands.
 */
class BattleFlowTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** Player without protection at HQ 5 with exactly [infantry] infantry. */
    private fun player(name: String, infantry: Int, x: Int, y: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 5, Plot.MAUER to 4, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to 5, Plot.LAZARETT to 1)
        w.run {
            changeTroops(pid, UnitType.INFANTRY, 1, infantry - 200, 0)
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
        }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun ally(leader: Long, member: Long) {
        val aid = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(member, aid) }
    }

    private fun send(pid: Long, kind: MarchKind, target: Pair<Int, Int>, n: Int): Long =
        w.exec { startMarch(pid, MarchRequest(kind, HeroId.RHEA, inf(n), target.first, target.second)) }

    private fun arrival(pid: Long) = w.state(pid).marches.single().arriveAt

    private fun gatherEnd(pid: Long) = w.state(pid).marches.single().gatherEndAt!!
    private fun home(pid: Long) = w.state(pid).troops.sumOf { it.home }
    private fun wounded(pid: Long) = w.state(pid).troops.sumOf { it.wounded }
    private fun battle(pid: Long) = w.exec { openReport(pid, reportList(pid, null, 10).first { it.kind == ReportKind.BATTLE }.id) }
    private fun xp(pid: Long) = w.state(pid).heroes.single { it.hero == HeroId.RHEA }.let { it.level to it.xp }

    private val MarchDto.units get() = troops!!.sumOf { it.count }
    private fun BattleReport.of(pid: Long): BattleParticipant = (attackers + defenders).single { it.playerId == pid }
    private val BattleParticipant.lost get() = stacks.sumOf { it.wounded + it.dead }
    private val BattleParticipant.hurt get() = stacks.sumOf { it.wounded }
    private val BattleParticipant.left get() = stacks.sumOf { it.survived }

    @Test
    fun wonAttackAccountsForEveryUnitAndResource() {
        val a = player("anna", 900, 50, 40)
        val b = player("bert", 200, 53, 40)
        val c = player("carl", 200, 56, 40)
        ally(b, c)
        send(c, MarchKind.REINFORCE, 53 to 40, 60)
        w.advance(arrival(c) - w.clock.now())
        w.run { credit(b, Cost(8_000, 8_000, 8_000)) }
        send(a, MarchKind.ATTACK, 53 to 40, 700)
        w.advance(arrival(a) - w.clock.now() - 1)
        val before = Resource.entries.associateWith { w.amount(b, it) }
        w.advance(1)

        val r = battle(a).payload as BattleReport
        assertTrue(r.won && r.attackerWon && r.fought)
        assertEquals("Sieg gegen bert", battle(a).title)
        listOf(b, c).forEach {
            assertEquals("Basis verloren gegen anna", battle(it).title)
            assertFalse((battle(it).payload as BattleReport).won)
        }
        // Attacker: the march carries exactly the survivors and the loot.
        val march = w.state(a).marches.single()
        assertEquals(MarchState.RETURNING, march.state)
        assertTrue(r.of(a).lost > 0)
        assertEquals(700 - r.of(a).lost, march.units)
        assertEquals(r.loot, march.cargo)
        assertEquals(200, home(a))
        assertEquals(r.of(a).hurt, wounded(a))
        // Defender: the fallen are gone, the wounded are in the hospital, the loot is missing.
        assertTrue(r.of(b).lost > 0)
        assertEquals(200 - r.of(b).lost, home(b))
        assertEquals(r.of(b).hurt, wounded(b))
        assertTrue(r.loot.total > 0)
        Resource.entries.forEach { assertEquals(before.getValue(it) - r.loot[it], w.amount(b, it), "$it") }
        // Reinforcement: whoever is left stays, otherwise the hero goes home alone.
        assertTrue(r.of(c).lost > 0)
        val guard = w.state(c).marches.single()
        assertEquals(60 - r.of(c).lost, guard.units)
        assertEquals(if (r.of(c).left > 0) MarchState.STATIONED else MarchState.RETURNING, guard.state)
        assertEquals(w.balance.badges.perReinforcement.toLong(), w.state(c).badges)
        assertEquals(0L, w.state(a).badges, "eine einfache Attacke bringt keine Ehrenabzeichen")
        // Experience goes to the winner only.
        assertTrue(r.of(a).heroXp > 0)
        assertEquals(1 to 0L, xp(b))
        assertEquals(1 to 0L, xp(c))
        assertTrue(xp(a) != 1 to 0L)

        val stock = w.amount(a, Resource.FOOD)
        w.advance(march.arriveAt - w.clock.now())
        assertEquals(900 - r.of(a).lost, home(a))
        assertTrue(w.amount(a, Resource.FOOD) >= stock + r.loot.food)
        assertNull(w.state(a).heroes.single { it.hero == HeroId.RHEA }.marchId)
    }

    @Test
    fun repelledAttackRewardsTheDefenders() {
        val a = player("anna", 200, 50, 40)
        val b = player("bert", 400, 53, 40)
        val c = player("carl", 200, 56, 40)
        ally(b, c)
        send(c, MarchKind.REINFORCE, 53 to 40, 150)
        w.advance(arrival(c) - w.clock.now())
        val stock = w.amount(b, Resource.FOOD)
        send(a, MarchKind.ATTACK, 53 to 40, 100)
        w.advance(arrival(a) - w.clock.now())

        val r = battle(a).payload as BattleReport
        assertFalse(r.won)
        assertEquals("Niederlage gegen bert", battle(a).title)
        listOf(b, c).forEach {
            assertEquals("Verteidigung gegen anna", battle(it).title)
            assertTrue((battle(it).payload as BattleReport).won)
            assertTrue(xp(it) != 1 to 0L, "Erfahrung für beide Verteidiger")
        }
        assertEquals(1 to 0L, xp(a))
        assertEquals(Cost.ZERO, r.loot)
        assertTrue(w.amount(b, Resource.FOOD) >= stock)
        assertTrue(w.state(b).achievements.single { it.id == AchievementId.DEFENSE_WIN }.completed)
        assertEquals(0, w.state(a).marches.single().units, "niemand übrig")
        assertEquals(150 - r.of(c).lost, w.state(c).marches.single().units)
        w.advance(arrival(a) - w.clock.now())
        assertEquals(100, home(a))
        assertNull(w.state(a).heroes.single { it.hero == HeroId.RHEA }.marchId, "der Held kommt auch ohne Truppen heim")
    }

    /** Whoever helps does not have to be online: what is finished by then counts, like for everybody else in the battle (E-92). */
    @Test
    fun reinforcementsFightWithWhatTheirOwnerHasFinished() {
        val a = player("anna", 900, 50, 40)
        val b = player("bert", 200, 53, 40)
        val c = player("carl", 200, 56, 40)
        ally(b, c)
        send(c, MarchKind.REINFORCE, 53 to 40, 60)
        w.advance(arrival(c) - w.clock.now())
        // The hospital is full, but everybody in it will be healthy long before the attack.
        val beds = w.state(c).limits.hospitalCapacity.toInt()
        w.run {
            changeTroops(c, UnitType.INFANTRY, 1, 0, beds)
            credit(c, Cost(9_000_000, 9_000_000, 9_000_000))
        }
        w.exec { heal(c, HealRequest(inf(beds))) }
        w.advance(w.state(c).timers.single().endsAt - w.clock.now() + MS_PER_HOUR)
        send(a, MarchKind.ATTACK, 53 to 40, 700)
        w.advance(arrival(a) - w.clock.now())

        val r = battle(b).payload as BattleReport
        assertTrue(r.of(c).lost in 1..beds)
        assertEquals(r.of(c).lost, r.of(c).hurt, "das Lazarett war frei, also stirbt niemand")
        assertEquals(r.of(c).hurt, wounded(c))
    }

    @Test
    fun fullHospitalMeansDeath() {
        val a = player("anna", 1_000, 50, 40)
        val b = player("bert", 500, 53, 40)
        val beds = w.state(b).limits.hospitalCapacity
        w.run { changeTroops(b, UnitType.INFANTRY, 1, 0, beds.toInt() - 10) }
        send(a, MarchKind.ATTACK, 53 to 40, 700)
        w.advance(arrival(a) - w.clock.now())
        val r = battle(b).payload as BattleReport
        assertTrue(r.of(b).lost > 10)
        assertEquals(10, r.of(b).hurt)
        assertEquals(beds, wounded(b).toLong())
    }

    @Test
    fun rallyAgainstABaseSharesLootAndBadges() {
        val a = player("anna", 600, 50, 40)
        val c = player("carl", 600, 50, 43)
        val b = player("bert", 100, 53, 40)
        ally(a, c)
        w.run { credit(b, Cost(20_000, 20_000, 20_000)) }
        val rally = w.exec { createRally(a, RallyRequest(53, 40, w.balance.rally.waitMinutes.first(), HeroId.RHEA, inf(600))) }
        w.exec { joinRally(c, rally, RallyJoinRequest(HeroId.RHEA, inf(300))) }
        assertEquals("bert" to 2, w.exec { ok(alliRallies(c)) }.single().let { it.targetName to it.participants.size })
        w.advance(w.balance.rally.waitMinutes.first() * 60_000L)
        w.advance(w.state(a).marches.single().arriveAt - w.clock.now())
        val shares = listOf(a, c).map { (battle(it).payload as BattleReport).loot }
        // Shares are rounded down, so at most one unit per resource is lost on the way.
        val total = (battle(b).payload as BattleReport).loot
        assertTrue(Resource.entries.all { total[it] - shares[0][it] - shares[1][it] in 0..1 }, "$total: $shares")
        assertTrue(shares[0].total > shares[1].total && shares[1].total > 0, "Beute nach Traglast: $shares")
        listOf(a, c).zip(shares).forEach { (p, share) ->
            assertEquals(share, w.state(p).marches.single().cargo)
            assertEquals(w.balance.badges.perRally.toLong(), w.state(p).badges)
        }
        assertEquals(0L, w.state(b).badges)
    }

    @Test
    fun gatheringMarchThatWinsKeepsGathering() {
        val b = player("bert", 300, 53, 40)
        val a = player("anna", 200, 50, 40)
        val (x, y) = w.placeObject(b, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 30_000)
        send(b, MarchKind.GATHER, x to y, 300)
        w.advance(arrival(b) - w.clock.now())
        val end = gatherEnd(b)
        send(a, MarchKind.ATTACK, x to y, 100)
        w.advance(arrival(a) - w.clock.now())

        val r = battle(b).payload as BattleReport
        assertTrue(r.won && r.againstGatherer)
        assertEquals("Niederlage gegen Sammelmarsch von bert", battle(a).title)
        assertTrue(r.of(b).heroXp > 0)
        val march = w.state(b).marches.single()
        assertEquals(MarchState.GATHERING, march.state)
        assertTrue(r.of(b).lost > 0)
        assertEquals(300 - r.of(b).lost, march.units)
        assertTrue(gatherEnd(b) < end, "weniger Überlebende tragen weniger und sind früher voll")
        w.advance(gatherEnd(b) - w.clock.now())
        val back = w.state(b).marches.single()
        assertEquals(MarchState.RETURNING, back.state)
        val load = w.app.game.rules.load(back.troops!!, 0.0)
        assertEquals(load, back.cargo!!.food)
        assertEquals(30_000 - load, w.exec { ok(mapObjectAt(x, y)!!.amount) })
    }

    @Test
    fun fullGatheringMarchGoesHomeAfterItsVictory() {
        val b = player("bert", 300, 53, 40)
        val a = player("anna", 200, 50, 40)
        val (x, y) = w.placeObject(b, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 30_000)
        send(b, MarchKind.GATHER, x to y, 300)
        w.advance(arrival(b) - w.clock.now())
        send(a, MarchKind.ATTACK, x to y, 100)
        // The fight falls into the last second before the march would be full.
        val fight = gatherEnd(b) - 1_000
        w.run {
            MarchT.update({ MarchT.playerId eq a }) { it[arriveAt] = fight }
            cancelEvents(EventType.MARCH_ARRIVE) { true }
            schedule(EventType.MARCH_ARRIVE, fight, EventPayload(marchId = allMarches().single { it.playerId == a }.id))
        }
        w.advance(fight - w.clock.now())
        val march = w.state(b).marches.single()
        assertTrue((battle(b).payload as BattleReport).won)
        assertEquals(MarchState.RETURNING, march.state)
        assertEquals(w.app.game.rules.load(march.troops!!, 0.0), march.cargo!!.food)
    }

    @Test
    fun beatenGathererGoesHomeEmptyAndTheAttackerPaysToo() {
        val b = player("bert", 200, 53, 40)
        val a = player("anna", 400, 50, 40)
        val field = w.placeObject(b, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 30_000)
        send(b, MarchKind.GATHER, field, 200)
        w.advance(arrival(b) - w.clock.now() + 10 * 60_000)
        val before = xp(a)
        send(a, MarchKind.ATTACK, field, 400)
        w.advance(arrival(a) - w.clock.now())
        val r = battle(a).payload as BattleReport
        assertEquals("Sieg gegen Sammelmarsch von bert" to "Sammelmarsch angegriffen von anna", battle(a).title to battle(b).title)
        assertTrue(r.won && r.of(a).lost > 0)
        val stays = w.state(a).marches.single()
        assertEquals(MarchState.GATHERING to r.of(a).left, stays.state to stays.units)
        assertTrue(stays.cargo!!.food > 0)
        assertTrue(xp(a) != before)
        assertEquals(MarchState.RETURNING to 0L, w.state(b).marches.single().let { it.state to it.cargo!!.total })
        assertEquals(r.of(b).left, w.state(b).marches.single().units)
        assertEquals(30_000 - stays.cargo!!.food, w.exec { ok(mapObjectAt(field.first, field.second)!!.amount) })
        w.exec { recall(a, stays.id) }
        w.advance(MS_PER_HOUR)
        assertEquals(r.of(a).left, home(a))
        assertEquals(r.of(b).left, home(b))
    }

    /** Bert loses three times, the attacks are [gap] apart. */
    private fun shieldAfterThreeLosses(gap: Long): Boolean {
        val b = player("bert", 200, 53, 40)
        val attackers = listOf("anna", "carl", "dora", "emil").mapIndexed { i, n -> player(n, 900, 50, 38 + i * 2) }
        val p = w.balance.protection
        attackers.take(3).forEachIndexed { i, a ->
            assertTrue(w.state(b).shieldUntil <= w.clock.now(), "noch kein Schild vor Niederlage ${i + 1}")
            send(a, MarchKind.ATTACK, 53 to 40, 700)
            w.advance(arrival(a) - w.clock.now())
            assertEquals("Basis verloren gegen " + listOf("anna", "carl", "dora")[i], battle(b).title)
            if (i < 2) w.advance(gap - (w.clock.now() - T0) % gap)
        }
        val until = w.state(b).shieldUntil
        if (until <= w.clock.now()) return false
        assertEquals(w.clock.now() + (p.recoveryShieldHours * MS_PER_HOUR).toLong(), until)
        val attack = MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(700), 53, 40)
        assertRefused(ErrorCode.TARGET_SHIELDED, w.tryExec { startMarch(attackers[3], attack) })
        // Counting starts over: one more loss after the shield does not bring the next one.
        w.advance(until - w.clock.now() + 1)
        send(attackers[3], MarchKind.ATTACK, 53 to 40, 700)
        w.advance(arrival(attackers[3]) - w.clock.now())
        assertEquals("Basis verloren gegen emil", battle(b).title)
        assertTrue(w.state(b).shieldUntil <= w.clock.now())
        return true
    }

    @Test
    fun threeLossesInAShortTimeGiveARecoveryShield() = assertTrue(shieldAfterThreeLosses(MS_PER_HOUR))

    @Test
    fun lossesFarApartGiveNoShield() = assertFalse(shieldAfterThreeLosses((w.balance.protection.recoveryWindowHours * MS_PER_HOUR).toLong()))
}
