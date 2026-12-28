package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AllianceTechT
import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.allianceDetail
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.donate
import bayern.kickner.ruinborn.server.engine.homeFighter
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.jdbc.upsert
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Alliance progress through donations (E-39) and the badges it gives (E-40). */
class AllianceTechTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun expectError(code: ErrorCode, r: Res<*>) {
        assertIs<ResultOf2.Failure<*>>(r, "Fehler $code erwartet, war $r")
        assertEquals(code, (r.value as GameError).code)
    }

    private fun player(name: String): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 10, Plot.MAUER to 9, Plot.LAGER to 15)
        w.run { credit(pid, Cost(200_000, 200_000, 100_000)) }
        return pid
    }

    private fun alliance(leader: Long): Long = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "")) }

    private fun tech(viewer: Long, aid: Long, t: AllianceTech) = w.exec { allianceDetail(viewer, aid) }.tech.single { it.tech == t }

    private fun setTech(aid: Long, t: AllianceTech, level: Int, progress: Int) = w.run {
        AllianceTechT.upsert {
            it[allianceId] = aid
            it[category] = t
            it[AllianceTechT.level] = level
            it[AllianceTechT.progress] = progress
        }
    }

    @Test
    fun donatePaysCostAndCounts() {
        val a = player("anna")
        val aid = alliance(a)
        val food = w.amount(a, Resource.FOOD)
        w.exec { donate(a, AllianceTech.GATHER) }
        assertEquals(food - 750, w.amount(a, Resource.FOOD))
        val s = w.state(a)
        assertEquals(19, s.donationsLeft)
        assertEquals(1L, s.badges)
        assertEquals(1, tech(a, aid, AllianceTech.GATHER).progress)
        assertEquals(Cost(food = 750), tech(a, aid, AllianceTech.GATHER).nextCost)
    }

    @Test
    fun twentyDonationsPerDayNotWithoutAlliance() {
        val a = player("anna")
        expectError(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { donate(a, AllianceTech.GATHER) })
        alliance(a)
        repeat(20) { w.exec { donate(a, AllianceTech.MEMBERS) } }
        expectError(ErrorCode.VALIDATION, w.tryExec { donate(a, AllianceTech.MEMBERS) })
        w.advance(MS_PER_DAY)
        assertEquals(20, w.state(a).donationsLeft)
        w.exec { donate(a, AllianceTech.MEMBERS) }
    }

    @Test
    fun levelUpAtThresholdExactlyOnce() {
        val a = player("anna")
        val b = player("bert")
        val aid = alliance(a)
        w.exec { joinAlliance(b, aid) }
        setTech(aid, AllianceTech.ATTACK, 0, 79)
        w.exec { donate(b, AllianceTech.ATTACK) }
        assertEquals(1, tech(a, aid, AllianceTech.ATTACK).level)
        assertEquals(0, tech(a, aid, AllianceTech.ATTACK).progress)
        assertEquals(140, tech(a, aid, AllianceTech.ATTACK).needed)
        listOf(a, b).forEach { p -> assertTrue(w.exec { ok(reportList(p, null, 5)) }.any { it.title.startsWith("Allianz-Fortschritt") }) }
        w.exec { donate(a, AllianceTech.ATTACK) }
        assertEquals(1, tech(a, aid, AllianceTech.ATTACK).level)
        assertEquals(1, tech(a, aid, AllianceTech.ATTACK).progress)
    }

    @Test
    fun maxedCategoryTakesDonationsWithoutProgress() {
        val a = player("anna")
        val aid = alliance(a)
        setTech(aid, AllianceTech.DEFENSE, 5, 0)
        w.run { credit(a, Cost(0, 100_000, 100_000)) }
        w.exec { donate(a, AllianceTech.DEFENSE) }
        assertEquals(5 to 0, tech(a, aid, AllianceTech.DEFENSE).let { it.level to it.progress })
        assertEquals(null, tech(a, aid, AllianceTech.DEFENSE).nextCost)
    }

    @Test
    fun memberLimitGrowsWithMembersLevel() {
        val a = player("anna")
        val aid = alliance(a)
        listOf("bea", "ben", "bob", "bud").map { player(it) }.forEach { p -> w.exec { joinAlliance(p, aid) } }
        val sixth = player("sechs")
        expectError(ErrorCode.ALLIANCE_FULL, w.tryExec { joinAlliance(sixth, aid) })
        assertEquals(5, w.exec { allianceDetail(a, aid) }.memberLimit)
        setTech(aid, AllianceTech.MEMBERS, 1, 0)
        w.exec { joinAlliance(sixth, aid) }
        assertEquals(6, w.exec { allianceDetail(a, aid) }.memberLimit)
    }

    @Test
    fun productionBonusSettledBeforeChange() {
        val a = player("anna")
        val b = player("bert")
        val aid = alliance(a)
        w.exec { joinAlliance(b, aid) }
        val perHour = w.state(a).resources.single { it.resource == Resource.FOOD }.perHour
        val start = w.amount(a, Resource.FOOD)
        w.advance(MS_PER_HOUR)
        setTech(aid, AllianceTech.PRODUCTION, 0, 79)
        // Bert's donation raises the level: Anna's hour before must be counted with the old bonus.
        w.exec { donate(b, AllianceTech.PRODUCTION) }
        assertEquals(start + perHour, w.amount(a, Resource.FOOD), "die Stunde davor zählt ohne neuen Bonus")
        val boosted = w.state(a).resources.single { it.resource == Resource.FOOD }.perHour
        assertTrue(boosted > perHour, "+2 % Produktion: $perHour -> $boosted")
    }

    @Test
    fun combatBonusApplies() {
        val a = player("anna")
        val aid = alliance(a)
        val before = w.exec { ok(homeFighter(a).bonuses[BonusKind.INFANTRY_ATK]) }
        setTech(aid, AllianceTech.ATTACK, 2, 0)
        setTech(aid, AllianceTech.DEFENSE, 1, 0)
        val f = w.exec { ok(homeFighter(a)) }
        assertEquals(before + 0.02, f.bonuses[BonusKind.INFANTRY_ATK], 1e-9)
        assertEquals(0.01, f.bonuses[BonusKind.SHOOTER_DEF] - 0.0, 1e-9)
    }

    @Test
    fun leaverKeepsBadgesAllianceKeepsLevels() {
        val a = player("anna")
        val b = player("bert")
        val aid = alliance(a)
        w.exec { joinAlliance(b, aid) }
        setTech(aid, AllianceTech.GATHER, 1, 0)
        w.exec { donate(b, AllianceTech.GATHER) }
        w.exec { leaveAlliance(b) }
        assertEquals(1L, w.state(b).badges)
        assertEquals(1, tech(a, aid, AllianceTech.GATHER).level)
        assertEquals(1, tech(a, aid, AllianceTech.GATHER).progress)
    }
}
