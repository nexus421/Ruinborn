package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.Db
import bayern.kickner.ruinborn.server.engine.Ground
import bayern.kickner.ruinborn.server.engine.SPAWNED
import bayern.kickner.ruinborn.server.engine.allMarches
import bayern.kickner.ruinborn.server.engine.mapObjects
import bayern.kickner.ruinborn.server.engine.metaValue
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Stat
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A world the server of 0.3.0 has written itself, in the middle of the game: nine players, two alliances, 29 marches in all five states, rallies, a
 * garrison and 45 reports (`worlds/0.3.0.db.gz`). One start of this server brings it over, and everybody goes on playing.
 */
class OldWorldTest {
    /** When the old server was switched off. */
    private val stopped = 1_790_908_845_002L

    private fun Db.rows(sql: String): List<List<String?>> = newConnection().use { c ->
        c.createStatement().executeQuery(sql).use { rs -> buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) } }
    }

    private fun Db.units() = rows(
        "SELECT t.player_id, sum(t.home + t.wounded) FROM troop t GROUP BY t.player_id ORDER BY t.player_id",
    ).associate { it[0]!!.toLong() to it[1]!!.toLong() }

    @Test
    fun aWorldOf030GoesOnWithoutLosingAnything() {
        val dir = Files.createTempDirectory("ruinborn-old").toFile()
        val file = File(dir, "test.db")
        GZIPInputStream(javaClass.getResourceAsStream("/worlds/0.3.0.db.gz")!!).use { from -> file.outputStream().use { from.copyTo(it) } }
        val old = Db(file.path)
        assertEquals("2", old.rows("SELECT version FROM schema_version").single().single())
        val marches = old.rows("SELECT id, state, arrive_at, player_id, troops FROM march ORDER BY id")
        assertEquals(setOf("OUTBOUND", "GATHERING", "RETURNING", "STATIONED", "WAITING"), marches.map { it[1] }.toSet())
        val stock = old.rows("SELECT id, zombies_defeated, troops_trained, badges, skin FROM player ORDER BY id")
        val home = old.units()
        val reports = old.rows("SELECT id FROM report ORDER BY id")

        TestWorld(dir = dir, start = stopped).use { w ->
            assertEquals("6", old.rows("SELECT version FROM schema_version").single().single())
            assertEquals("1", w.exec { ok(metaValue("world_plan")!!) })
            // Every march is still there, does the same and arrives at the same time. Nobody has lost a unit or a report.
            assertEquals(marches, old.rows("SELECT id, state, arrive_at, player_id, troops FROM march ORDER BY id"))
            assertEquals(home, old.units())
            assertEquals(stock, old.rows("SELECT id, zombies_defeated, troops_trained, badges, skin FROM player ORDER BY id"))
            assertTrue(old.rows("SELECT id FROM report ORDER BY id").containsAll(reports))
            // Every march knows where its target stands now.
            assertEquals(emptyList(), old.rows("SELECT m.id FROM march m JOIN map_object o ON o.id = m.target_id WHERE m.state IN ('OUTBOUND', 'GATHERING', 'STATIONED') AND (o.x != m.to_x OR o.y != m.to_y)"))

            val all = w.exec { ok(mapObjects()) }
            val ground = Ground(all)
            assertTrue(all.filter { it.kind == MapObjectKind.BASE }.all { ground.suits(MapObjectKind.BASE, it.x, it.y) }, "keine Basis steht auf einer Straße")
            assertEquals(w.balance.outposts.sites.map { it.x to it.y }.toSet(), all.filter { it.kind == MapObjectKind.OUTPOST }.map { it.x to it.y }.toSet())
            val spawned = all.filter { it.kind in SPAWNED }
            assertTrue(spawned.count { ground.standsWrong(it) } <= marches.size, "nur um Ziele herum darf es noch eng sein")
            assertTrue(spawned.count { it.kind == MapObjectKind.ZOMBIE && it.zone == 3 } in 50..60)

            // Old fights open and are counted for the new rankings.
            val players = old.rows("SELECT id FROM player ORDER BY id").map { it[0]!!.toLong() }
            val fights = players.flatMap { p -> w.exec { ok(reportList(p, null, 100)) }.map { r -> w.exec { openReport(p, r.id) }.payload } }.filterIsInstance<BattleReport>()
            assertTrue(fights.any { r -> (r.attackers + r.defenders).mapNotNull { it.playerId }.distinct().size > 1 })
            assertTrue(old.rows("SELECT total FROM player_stat WHERE stat = '${Stat.KILLS}'").sumOf { it[0]!!.toLong() } > 0)

            // Everybody plays on: after three days all marches are over, except for those that guard something.
            w.advance(3 * MS_PER_DAY)
            assertEquals(emptyList(), w.exec { ok(allMarches().filter { it.state != MarchState.STATIONED }) })
            players.forEach { p -> assertTrue(w.state(p).resources.all { it.amount >= 0 }) }
        }
    }
}
