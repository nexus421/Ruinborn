package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.donate
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.helpAll
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObject
import bayern.kickner.ruinborn.server.engine.onHorde
import bayern.kickner.ruinborn.server.engine.outpost
import bayern.kickner.ruinborn.server.engine.requestHelp
import bayern.kickner.ruinborn.server.engine.setOutpostOwner
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Daily tasks and achievements a player can reach without anybody else on the server (E-95). */
class SoloGoalsTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 10, Plot.MAUER to 9, Plot.LAGER to 15, Plot.SAMMELPUNKT to 10, Plot.LAZARETT to 10)
        w.run {
            ensureHeroes(pid, 10)
            credit(pid, Cost(200_000, 200_000, 100_000))
            changeTroops(pid, UnitType.INFANTRY, 5, 3_000, 0)
        }
        w.placeBase(pid, x, 20)
        return pid
    }

    private fun alliance(vararg members: Long): Long {
        val aid = w.exec { createAlliance(members.first(), AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "")) }
        members.drop(1).forEach { m -> w.exec { joinAlliance(m, aid) } }
        return aid
    }

    private fun comrade(pid: Long) = w.state(pid).daily.single { it.task == DailyTask.COMRADE }.progress

    private fun defended(pid: Long) = w.state(pid).achievements.single { it.id == AchievementId.DEFENSE_WIN }.completed

    private fun station(pid: Long, units: Int) {
        w.exec { mapObject(outpost(1)!!.objectId)!!.let { o -> startMarch(pid, MarchRequest(MarchKind.GARRISON, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 5, units)), o.x, o.y)) } }
        w.advance(10 * 60_000)
        assertEquals(MarchState.STATIONED, w.state(pid).marches.single().state)
    }

    @Test
    fun donationsAloneCompleteTheComradeTask() {
        val a = player("anna", 24)
        alliance(a)
        val target = w.state(a).daily.single { it.task == DailyTask.COMRADE }.target
        repeat(target.toInt()) { i ->
            assertEquals(i.toLong(), comrade(a))
            w.exec { donate(a, AllianceTech.GATHER) }
        }
        assertEquals(target, comrade(a))
    }

    @Test
    fun helpsAndDonationsAddUpAndRefusedOnesDoNot() {
        val a = player("anna", 24)
        val b = player("bert", 28)
        alliance(a, b)
        w.exec { build(b, BuildRequest(Plot.MAUER)) }
        val timer = w.state(b).timers.single().id
        w.exec { requestHelp(b, timer) }
        assertEquals(1, w.exec { helpAll(a) })
        w.exec { donate(a, AllianceTech.GATHER) }
        assertEquals(2, comrade(a))
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[food] = 0.0 } }
        assertRefused(ErrorCode.NOT_ENOUGH_RESOURCES, w.tryExec { donate(a, AllianceTech.GATHER) })
        assertEquals(2 to 0L, comrade(a).toInt() to comrade(b))
    }

    @Test
    fun beatingOffAHordeIsAWonDefenseForTheGarrison() {
        val a = player("anna", 24)
        val b = player("bert", 28)
        val aid = alliance(a, b)
        w.run { setOutpostOwner(outpost(1)!!, aid) }
        station(a, 2_500)
        assertEquals(false, defended(a))
        w.run { onHorde() }
        assertEquals(true to false, defended(a) to defended(b), "nur wer mitgekämpft hat")
    }

    @Test
    fun aLostHordeIsNoWonDefense() {
        val a = player("anna", 24)
        val aid = alliance(a)
        w.run { setOutpostOwner(outpost(1)!!, aid) }
        station(a, 5)
        w.run { onHorde() }
        assertEquals(false, defended(a))
    }
}
