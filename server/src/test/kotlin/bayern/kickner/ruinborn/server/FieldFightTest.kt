package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.isProtected
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.setBuilding
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Two gathering marches fight over a field, the winner gathers on (E-120). */
class FieldFightTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** A player at ([x], 40) without protection and with [troops] infantry. */
    private fun player(name: String, x: Int, hq: Int = 16, troops: Int = 2_000): Long {
        val id = w.register(name)
        w.setFixedLevels(id, hq)
        w.placeBase(id, x, 40)
        w.run {
            ensureHeroes(id, hq)
            changeTroops(id, UnitType.INFANTRY, 1, troops - 200, 0)
            PlayerT.update({ PlayerT.id eq id }) { it[protectionUntil] = 0 }
        }
        return id
    }

    private fun alliance(leader: Long, member: Long) {
        w.exec { createAlliance(leader, AllianceCreateRequest("Allianz", "AAA", JoinMode.OPEN)) }
        w.exec { joinAlliance(member, allianceIdOf(leader)!!) }
    }

    /** Two tiles from the first player, so everybody else arrives later. */
    private fun field(near: Long, amount: Long = 30_000): Pair<Int, Int> = w.placeObject(near, MapObjectKind.FIELD, 1, dx = 1, res = Resource.FOOD, amount = amount)

    private fun tryGather(pid: Long, to: Pair<Int, Int>, units: Int, hero: HeroId = HeroId.RHEA, kind: MarchKind = MarchKind.GATHER) =
        w.tryExec { startMarch(pid, MarchRequest(kind, hero, inf(units), to.first, to.second)) }

    private fun gather(pid: Long, to: Pair<Int, Int>, units: Int, hero: HeroId = HeroId.RHEA, kind: MarchKind = MarchKind.GATHER) =
        w.exec { startMarch(pid, MarchRequest(kind, hero, inf(units), to.first, to.second)) }

    private fun march(pid: Long): MarchDto = w.state(pid).marches.single()
    private fun until(at: Long) = w.advance(at - w.clock.now())
    private fun arrive(pid: Long) = until(march(pid).arriveAt)
    private fun load(m: MarchDto) = w.app.game.rules.load(m.troops!!, 0.0)
    private fun stock(f: Pair<Int, Int>) = w.exec { ok(mapObjectAt(f.first, f.second)?.amount) }

    private fun reports(pid: Long, kind: ReportKind) = w.exec { ok(reportList(pid, null, 50)) }.filter { it.kind == kind }.map { r -> w.exec { openReport(pid, r.id) } }
    private fun battle(pid: Long) = reports(pid, ReportKind.BATTLE).first()

    @Test
    fun theWinnerTakesTheCargoAndGathersOnUntilFull() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        gather(a, f, 1_500)
        w.advance(1)
        assertEquals(listOf("anna"), w.state(b).incoming.map { it.attacker }, "der Sammler wird gewarnt")
        assertEquals(f, w.state(b).incoming.single().field!!.let { it.x to it.y })
        arrive(a)

        val r = battle(a)
        assertEquals("Sieg gegen Sammelmarsch von bert", r.title)
        assertTrue((r.payload as BattleReport).let { it.won && it.againstGatherer && it.marchKind == MarchKind.GATHER })
        val taken = (r.payload as BattleReport).loot.food
        assertTrue(taken > 0)
        val mine = march(a)
        assertEquals(MarchState.GATHERING to taken, mine.state to mine.cargo!!.food)
        assertEquals(MarchState.RETURNING to 0L, march(b).let { it.state to it.cargo!!.total })
        assertEquals(30_000 - taken, stock(f))
        assertTrue(w.state(a).relocationLockedUntil > w.clock.now(), "wie nach jedem Angriff auf einen Spieler")

        until(mine.gatherEndAt!!)
        val full = march(a)
        assertEquals(MarchState.RETURNING, full.state)
        assertEquals(load(full), full.cargo!!.food, "voll beladen, die Beute zählt mit")
        assertEquals(30_000 - full.cargo!!.food, stock(f))
        val before = w.amount(a, Resource.FOOD)
        arrive(a)
        assertTrue(w.amount(a, Resource.FOOD) >= before + full.cargo!!.food)
    }

    @Test
    fun aWinnerWhoIsFullGoesHomeAtOnce() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(b, f, 1_000)
        arrive(b)
        w.advance(2 * 3_600_000L)
        // Few survivors: they cannot even carry what is there already.
        w.run { changeTroops(a, UnitType.INFANTRY, 3, 60, 0) }
        w.exec { startMarch(a, MarchRequest(MarchKind.GATHER, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 3, 60), TroopCount(UnitType.INFANTRY, 1, 990)), f.first, f.second)) }
        arrive(a)
        val m = march(a)
        assertTrue((battle(a).payload as BattleReport).won)
        assertEquals(MarchState.RETURNING, m.state)
        assertEquals(load(m), m.cargo!!.food)
    }

    @Test
    fun theLastOfTheFieldGoesHomeWithTheWinner() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b, 700)
        gather(b, f, 100)
        arrive(b)
        gather(a, f, 1_500)
        val end = march(b).gatherEndAt!!
        assertTrue(march(a).arriveAt < end)
        arrive(a)
        until(march(a).gatherEndAt!!)
        assertEquals(MarchState.RETURNING to 700L, march(a).let { it.state to it.cargo!!.food })
        assertEquals(null, stock(f), "das leere Feld ist weg")
    }

    @Test
    fun whoeverGathersMayWinTooAndThenGathersOn() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(b, f, 1_500)
        arrive(b)
        val end = march(b).gatherEndAt!!
        gather(a, f, 300)
        arrive(a)
        assertEquals("Niederlage gegen Sammelmarsch von bert", battle(a).title)
        val m = march(b)
        assertEquals(MarchState.GATHERING, m.state)
        assertTrue(m.troopCount < 1_500 && m.gatherEndAt!! < end, "Verwundete tragen nichts mehr")
        until(m.gatherEndAt!!)
        assertEquals(load(march(b)), march(b).cargo!!.food)
    }

    /** What the winner took over is part of the load, also when he is attacked himself. */
    @Test
    fun takenCargoNeverExceedsWhatTheSurvivorsCarry() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val c = player("carl", 34)
        val f = field(b)
        gather(b, f, 600)
        arrive(b)
        w.advance(3_600_000)
        gather(a, f, 1_000)
        arrive(a)
        val taken = march(a).cargo!!.food
        assertTrue(taken > 3_000, "Ladung $taken")
        // Carl loses, but leaves only a few of Anna's units.
        gather(c, f, march(a).troopCount - 40)
        arrive(c)
        val left = march(a)
        assertTrue((battle(c).payload as BattleReport).won.not())
        assertTrue(left.cargo!!.food <= load(left), "${left.cargo} bei Traglast ${load(left)}")
        assertEquals(if (load(left) <= taken) MarchState.RETURNING else MarchState.GATHERING, left.state)
        while (march(a).state == MarchState.GATHERING) until(march(a).gatherEndAt!!)
        assertEquals(load(march(a)), march(a).cargo!!.food)
    }

    /** The cargo changes hands completely, with everything the loser had taken over before. */
    @Test
    fun aSecondWinnerGetsTheCargoOfTheFirst() {
        val b = player("bert", 20)
        val a = player("anna", 30, troops = 3_000)
        val c = player("carl", 34, troops = 6_000)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        w.advance(1_800_000)
        gather(a, f, 1_500)
        arrive(a)
        val first = march(a).cargo!!.food
        gather(c, f, 5_000)
        w.advance(march(c).arriveAt - w.clock.now())
        val second = (battle(c).payload as BattleReport).loot.food
        assertTrue(second > first, "$second nach $first")
        assertEquals(second, march(c).cargo!!.food)
        assertEquals(30_000 - second, stock(f))
        assertEquals(0L, march(a).cargo!!.total)
    }

    /** The field was free at the start, Bert was faster. */
    @Test
    fun aMarchThatStartedForAFreeFieldFightsToo() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(a, f, 1_500)
        assertTrue(w.state(b).incoming.isEmpty())
        gather(b, f, 300)
        arrive(b)
        assertEquals(listOf("anna"), w.state(b).incoming.map { it.attacker }, "ab jetzt ist sie eine Gefahr")
        arrive(a)
        assertEquals(MarchState.GATHERING to MarchState.RETURNING, march(a).state to march(b).state)
    }

    @Test
    fun aShieldUsedOnTheWayStaysAndTheMarchTurnsBack() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(a, f, 1_500)
        gather(b, f, 300)
        w.run { addItem(a, ItemId.SHIELD_8H, 1) }
        w.exec { useItem(a, ItemUseRequest(ItemId.SHIELD_8H, 1)) }
        arrive(b)
        assertTrue(w.state(b).incoming.isEmpty(), "von ihr droht nichts")
        arrive(a)
        assertEquals(MarchState.RETURNING to 1_500, march(a).let { it.state to it.troopCount })
        assertEquals(MarchState.GATHERING, march(b).state)
        assertTrue(w.exec { ok(isProtected(a)) })
        assertTrue(reports(a, ReportKind.SYSTEM).any { "geschützt" in (it.payload as SystemReport).text })
    }

    @Test
    fun alliesTurnBackWithoutAFight() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        alliance(b, a)
        gather(a, f, 1_500)
        gather(b, f, 300)
        arrive(b)
        assertTrue(w.state(b).incoming.isEmpty())
        arrive(a)
        assertEquals(MarchState.GATHERING to MarchState.RETURNING, march(b).state to march(a).state)
        assertTrue(reports(a, ReportKind.SYSTEM).any { "Allianz" in (it.payload as SystemReport).text })
    }

    @Test
    fun theAttackLimitCountsOnTheFieldToo() {
        val small = player("klein", 20, hq = 8)
        val big = player("gross", 30, hq = 20)
        val f = field(small)
        gather(big, f, 1_500)
        gather(small, f, 300)
        arrive(small)
        assertTrue(w.state(small).incoming.isEmpty())
        arrive(big)
        assertEquals(MarchState.GATHERING to MarchState.RETURNING, march(small).state to march(big).state)
        assertTrue(reports(big, ReportKind.SYSTEM).any { "HQ-Abstand" in (it.payload as SystemReport).text })
    }

    /** Whoever would not fight does not have to walk there first. */
    @Test
    fun theStartIsRefusedWhereNobodyWouldFight() {
        val b = player("bert", 20)
        val a = player("anna", 24)
        val small = player("klein", 28, hq = 8)
        val ally = player("carl", 32)
        alliance(b, ally)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        assertRefused(ErrorCode.TARGET_INVALID, tryGather(b, f, 100, HeroId.VIKTOR), "Das Feld wird bereits besammelt.")
        assertRefused(ErrorCode.TARGET_INVALID, tryGather(ally, f, 100), "Hier sammelt ein Mitglied deiner Allianz.")
        assertRefused(ErrorCode.LEVEL_GAP, tryGather(small, f, 100))
        w.run { addItem(a, ItemId.SHIELD_8H, 1) }
        w.exec { useItem(a, ItemUseRequest(ItemId.SHIELD_8H, 1)) }
        assertRefused(ErrorCode.TARGET_INVALID, tryGather(a, f, 100), "Hier sammelt schon jemand. Solange du geschützt bist, kämpft dein Marsch nicht darum.")
        assertTrue(w.exec { ok(isProtected(a)) }, "Sammeln beendet keinen Schutz")
    }

    /** The deliberate attack stays as it is: take the cargo and go home. */
    /** A deliberate attack does the same as a gathering march that finds somebody (E-127). */
    @Test
    fun theWinnerOfAnAttackGathersOnToo() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        gather(a, f, 1_500, kind = MarchKind.ATTACK)
        arrive(a)
        val m = march(a)
        val taken = (battle(a).payload as BattleReport).loot.food
        assertTrue(taken > 0)
        assertEquals(listOf(MarchState.GATHERING, MarchKind.GATHER, taken), listOf(m.state, m.kind, m.cargo!!.food))
        assertEquals(m.id, w.exec { ok(mapObjectAt(f.first, f.second)!!.occupiedBy) })
        until(m.gatherEndAt!!)
        assertEquals(MarchState.RETURNING to load(march(a)), march(a).let { it.state to it.cargo!!.food })
    }

    /** Whoever lacks the machines for a big field may drive others away from it, but not gather there (E-49). */
    @Test
    fun withoutTheMachinesTheWinnerTakesTheCargoHome() {
        val b = player("bert", 20, hq = 30, troops = 500)
        val a = player("anna", 30, hq = 29)
        w.run { setBuilding(b, Plot.R1, BuildingType.FARM, 30) }
        val f = w.placeObject(b, MapObjectKind.FIELD, 5, dx = 1, res = Resource.FOOD, amount = 100_000)
        gather(b, f, 300)
        arrive(b)
        w.advance(60_000)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, tryGather(a, f, 1_500))
        gather(a, f, 1_500, kind = MarchKind.ATTACK)
        arrive(a)
        assertEquals(MarchState.RETURNING, march(a).state)
        assertTrue(march(a).cargo!!.food > 0)
        assertEquals(null, w.exec { ok(mapObjectAt(f.first, f.second)!!.occupiedBy) })
    }

    @Test
    fun anAttackOnAFieldThatBecameFreeGathersThere() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        gather(a, f, 500, kind = MarchKind.ATTACK)
        val back = march(b).id
        w.exec { recall(b, back) }
        arrive(a)
        assertEquals(MarchState.GATHERING to MarchKind.GATHER, march(a).let { it.state to it.kind })
        assertTrue(reports(a, ReportKind.BATTLE).isEmpty() && reports(a, ReportKind.SYSTEM).isEmpty(), "weder Kampf noch Umkehr")
        until(march(a).gatherEndAt!!)
        assertEquals(load(march(a)), march(a).cargo!!.food)
    }

    /** A field that is gone, or one where an ally gathers now, is still no target for an attack. */
    @Test
    fun anAttackTurnsBackWhereItMayNotGather() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val c = player("carl", 23)
        alliance(a, c)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        gather(a, f, 500, kind = MarchKind.ATTACK)
        val back = march(b).id
        w.exec { recall(b, back) }
        gather(c, f, 100)
        arrive(c)
        arrive(a)
        assertEquals(MarchState.RETURNING, march(a).state)
        assertEquals(MarchState.GATHERING, march(c).state)
        assertEquals("Ziel nicht verfügbar", reports(a, ReportKind.SYSTEM).first().title)
    }

    /** Shields protect the base. Whoever gathers can always be attacked, and the shield stays (concept section 8). */
    @Test
    fun aShieldDoesNotProtectWhoeverGathers() {
        val b = player("bert", 20)
        val a = player("anna", 30)
        val f = field(b)
        gather(b, f, 300)
        arrive(b)
        val shield = w.clock.now() + 8 * 3_600_000L
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[shieldUntil] = shield } }
        assertRefused(ErrorCode.TARGET_SHIELDED, tryGather(a, w.state(b).base.let { it.x to it.y }, 100, kind = MarchKind.ATTACK))
        gather(a, f, 1_500, kind = MarchKind.ATTACK)
        arrive(a)
        assertTrue((battle(a).payload as BattleReport).won)
        assertEquals(shield, w.state(b).shieldUntil, "der Angriff kostet den Angegriffenen keinen Schild")
    }
}
