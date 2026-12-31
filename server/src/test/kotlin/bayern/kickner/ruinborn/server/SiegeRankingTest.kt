package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.SiegePlayerT
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.profile
import bayern.kickner.ruinborn.server.engine.ranking
import bayern.kickner.ruinborn.server.engine.startSiege
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.Plot
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.jetbrains.exposed.v1.jdbc.upsert

/** One list: who has held the most waves in one run. */
class SiegeRankingTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, record: Int, hq: Int, at: Long): Long = w.register(name).also { pid ->
        w.run {
            SiegePlayerT.upsert {
                it[playerId] = pid
                it[SiegePlayerT.record] = record
                it[recordHq] = hq
                it[recordAt] = at
                it[kills] = 5
                it[found] = ""
            }
        }
    }

    @Test
    fun mostWavesFirstThenWhoeverHadThemFirst() {
        val anna = player("anna", 28, 12, at = 3_000)
        val bert = player("bert", 41, 30, at = 5_000)
        val carl = player("carl", 28, 9, at = 2_000)
        val dora = player("dora", 0, 0, at = 0)
        val emil = w.register("emil")
        w.setLevels(carl, Plot.HQ to 20)
        w.setLevels(anna, Plot.ALLIANZ to 1, Plot.HQ to 12)
        w.exec { createAlliance(anna, AllianceCreateRequest("Falken", "FLK", JoinMode.OPEN)) }

        val list = w.exec { ranking(anna, "siege") }
        assertEquals("siege", list.kind)
        assertEquals(listOf(bert to 41L, carl to 28L, anna to 28L), list.entries.map { it.id to it.value })
        assertEquals(listOf(1, 2, 3), list.entries.map { it.rank })
        assertEquals(listOf<Int?>(30, 9, 12), list.entries.map { it.hq }, "das HQ, mit dem der Rekord gelang, nicht das von heute")
        assertEquals("FLK", list.entries.last().allianceTag)
        assertEquals(3, list.own?.rank)
        listOf(dora, emil).forEach { assertNull(w.exec { ranking(it, "siege") }.own, "ohne Rekord kein Platz") }
    }

    /** The same as above, but with records that come from real reports. */
    @Test
    fun aRecordRemembersWhenItWasReached() {
        val (zoe, adam) = w.register("zoe") to w.register("adam")
        listOf(zoe, adam).forEach { pid ->
            w.clock.advance(1_000)
            val result = SiegePlayer(w, pid, w.exec { startSiege(pid, SiegeStartRequest()) }).hold(5).report()
            assertEquals(5, result.record)
        }
        assertEquals(listOf(zoe, adam), w.exec { ranking(zoe, "siege") }.entries.map { it.id })
    }

    /** Whoever was caught cheating does not stay at the top. After the ban the record is back, it belongs to the player. */
    @Test
    fun whoeverIsBannedDisappears() {
        val admin = w.register("admin")
        val bert = player("bert", 41, 30, at = 5_000)
        val anna = player("anna", 28, 12, at = 3_000)
        fun list() = w.exec { ranking(anna, "siege") }.let { r -> r.entries.map { it.id } to r.own?.rank }
        fun command(text: String) = w.exec { adminCommand(admin, AdminCommand.parse(text)!!, null) }
        assertEquals(listOf(bert, anna) to 2, list())
        command("/ban bert 1d Schummeln")
        assertEquals(listOf(anna) to 1, list(), "die anderen rücken auf")
        w.advance(24 * 60 * 60_000)
        assertEquals(listOf(bert, anna) to 2, list(), "die Sperre ist vorbei")
        command("/ban bert perm")
        assertEquals(listOf(anna) to 1, list())
        command("/unban bert")
        assertEquals(listOf(bert, anna) to 2, list())
        assertEquals(41, w.exec { profile(bert) }.siegeRecord)
    }

    @Test
    fun thereIsOnlyThisOneList() {
        val anna = player("anna", 28, 12, at = 1)
        listOf("siege-week", "alliance-siege", "alliance-siege-week").forEach { assertRefused(ErrorCode.NOT_FOUND, w.tryExec { ranking(anna, it) }, "Unbekannte Rangliste.") }
        assertNull(w.exec { ranking(anna, "player-power") }.entries.single().hq, "in den anderen Listen steht kein HQ")
    }

    @Test
    fun theProfileShowsTheRecord() {
        val anna = player("anna", 28, 12, at = 1)
        val emil = w.register("emil")
        assertEquals(28 to 12, w.exec { profile(anna) }.let { it.siegeRecord to it.siegeHq })
        assertEquals(0 to 0, w.exec { profile(emil) }.let { it.siegeRecord to it.siegeHq })
    }
}
