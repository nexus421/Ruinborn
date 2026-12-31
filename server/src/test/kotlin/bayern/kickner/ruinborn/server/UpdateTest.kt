package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.Db
import bayern.kickner.ruinborn.server.db.Migrations
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.login
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Update of a server with players from version 0.1.1 (schema 1). */
class UpdateTest {
    private fun Db.lines(sql: String): List<String> = newConnection().use { c ->
        c.createStatement().executeQuery(sql).use { rs -> buildList { while (rs.next()) add((1..rs.metaData.columnCount).joinToString("|") { i -> rs.getString(i) ?: "null" }) } }
    }

    private fun Db.tables() = lines("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
    private fun Db.columns(table: String) = lines("SELECT name || ' ' || type || ' ' || \"notnull\" || ' ' || coalesce(dflt_value, '-') FROM pragma_table_info('$table') ORDER BY cid")

    @Test
    fun aRunningWorldSurvivesTheUpdate() {
        val dir = Files.createTempDirectory("ruinborn-update").toFile()
        TestWorld(dir = dir).use { w ->
            val anna = w.register("anna")
            val bert = w.register("bert")
            w.setLevels(anna, Plot.HQ to 7, Plot.MAUER to 6)
            w.exec { build(bert, BuildRequest(Plot.HQ)) }
            val at = w.placeObject(anna, MapObjectKind.ZOMBIE, 1, dx = 20)
            w.exec { startMarch(anna, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 150)), at.first, at.second)) }
            val before = listOf(anna, bert).map { w.state(it) }
            runBlocking { w.app.stop() }

            // Back to exactly the schema of 0.1.1, with all rows.
            val db = Db(w.config.dbPath)
            db.newConnection(false).use { c ->
                listOf(
                    "DROP TABLE invite_code", "ALTER TABLE account DROP COLUMN invite_code", "ALTER TABLE player DROP COLUMN last_attack_at",
                    "ALTER TABLE player DROP COLUMN hq_gift_seen", "ALTER TABLE player DROP COLUMN emergency_recall_at",
                    "ALTER TABLE player DROP COLUMN help_badges", "ALTER TABLE player DROP COLUMN blitz_at", "DROP TABLE boss", "DROP TABLE boss_trophy", "DROP TABLE player_stat", "DROP TABLE alliance_stat",
                    "DROP TABLE siege_player", "DROP TABLE siege_run", "DROP TABLE siege_alarm", "UPDATE schema_version SET version = 1",
                ).forEach { sql -> c.createStatement().use { it.execute(sql) } }
            }
            val old = Db(File(dir, "old.db").path).also { assertEquals(1, Migrations.migrate(it, upTo = 1)) }
            assertEquals(old.tables(), db.tables())
            old.tables().forEach { assertEquals(old.columns(it), db.columns(it), it) }

            w.restart()
            assertEquals(listOf("8"), db.lines("SELECT version FROM schema_version"))
            assertEquals(listOf("7", "1"), db.lines("SELECT hq_gift_seen FROM player ORDER BY id"), "Geschenke beginnen mit der nächsten Stufe")
            // The levels were set directly, without their gifts.
            assertEquals(before.map { it.copy(newHqGifts = emptyList()) }, listOf(anna, bert).map { w.state(it) })
            w.exec { login(anna) }
            // Everything that was running goes on.
            w.advance(60 * 60_000)
            assertEquals(2, w.state(bert).buildings.single { it.plot == Plot.HQ }.level)
            assertEquals(listOf(2), w.state(bert).newHqGifts)
            assertTrue(w.state(anna).marches.isEmpty() && w.state(anna).achievements.any { it.completed })
        }
    }

    @Test
    fun updatedAndNewDatabasesHaveTheSameSchema() {
        val dir = Files.createTempDirectory("ruinborn-schema").toFile()
        val (updated, fresh) = listOf("updated", "fresh").map { Db(File(dir, "$it.db").path) }
        assertEquals(1, Migrations.migrate(updated, upTo = 1))
        assertEquals(8, Migrations.migrate(updated))
        assertEquals(8, Migrations.migrate(fresh))
        assertEquals(fresh.tables(), updated.tables())
        fresh.tables().forEach { assertEquals(fresh.columns(it), updated.columns(it), it) }
        dir.deleteRecursively()
    }
}
