package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.Db
import bayern.kickner.ruinborn.server.db.Migrations
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Reached zombie levels and the groups on the map move to the new level of the same strength (E-122). */
class ZombieMigrationTest {
    private val dir = Files.createTempDirectory("ruinborn-zombies").toFile()
    private val db = Db(File(dir, "old.db").path)

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** The table of the design: old level to new level. */
    private val table = (0..20).associateWith { it } + mapOf(21 to 20, 22 to 21) +
        listOf(23..24 to 22, 25..26 to 23, 27..28 to 24, 29..31 to 25, 32..34 to 26, 35..39 to 27, 40..44 to 28, 45..49 to 29, 50..50 to 30).flatMap { (old, new) -> old.map { it to new } }

    private fun run(vararg sql: String) = db.newConnection(false).use { c -> sql.forEach { s -> c.createStatement().use { it.execute(s) } } }

    private fun levels(sql: String): Map<Int, Int> = db.newConnection().use { c ->
        c.createStatement().executeQuery(sql).use { rs -> buildMap { while (rs.next()) put(rs.getInt(1), rs.getInt(2)) } }
    }

    @Test
    fun playersAndGroupsKeepTheirStrength() {
        Migrations.migrate(db, upTo = 4)
        run(*(0..50).flatMap { l ->
            listOf(
                "INSERT INTO account (id, username, pw_hash, role, created_at) VALUES (${l + 1}, 'p$l', 'x', 'PLAYER', 0)",
                "INSERT INTO player (id, food, wood, steel, res_at, last_active_at, max_zombie_level) VALUES (${l + 1}, 0, 0, 0, 0, 0, $l)",
                "INSERT INTO map_object (id, kind, x, y, zone, level) VALUES (${l + 1}, 'ZOMBIE', $l, 1, 3, $l)",
                "INSERT INTO map_object (id, kind, x, y, zone, level) VALUES (${l + 101}, 'NEST', $l, 2, 3, $l)",
            )
        }.toTypedArray())
        Migrations.migrate(db)
        assertEquals(table, levels("SELECT id - 1, max_zombie_level FROM player"))
        assertEquals(table, levels("SELECT id - 1, level FROM map_object WHERE kind = 'ZOMBIE'"))
        assertEquals((0..50).associateWith { it }, levels("SELECT id - 101, level FROM map_object WHERE kind = 'NEST'"), "Nester bleiben")
    }

    /** A running world of 0.4.0: nothing is lost, and the boss comes with the next days. */
    @Test
    fun aWorldOfTheLastVersionGoesOn() = TestWorld(dir = dir).use { w ->
        val a = w.register("anna")
        w.setLevels(a, Plot.HQ to 12, Plot.SAMMELPUNKT to 10)
        val at = w.placeObject(a, MapObjectKind.ZOMBIE, 1, dx = 20)
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 150)), at.first, at.second)) }
        val before = w.state(a)
        runBlocking { w.app.stop() }
        Db(w.config.dbPath).newConnection(false).use { c ->
            listOf("DROP TABLE boss", "DROP TABLE boss_trophy", "ALTER TABLE player DROP COLUMN blitz_at", "UPDATE schema_version SET version = 4", "UPDATE player SET max_zombie_level = 40").forEach { s -> c.createStatement().use { it.execute(s) } }
        }
        w.restart()
        assertEquals(before.copy(maxZombieLevel = 28), w.state(a).let { it.copy(limits = before.limits, achievements = before.achievements) })
        assertEquals(29, w.state(a).limits.maxZombieAttackLevel)
        val days = (1..8).count {
            w.advance(w.state(a).nextDailyResetAt - w.clock.now())
            w.run { PlayerT.update({ PlayerT.id eq a }) { it[lastActiveAt] = now } }
            w.state(a).boss != null
        }
        assertTrue(days in 2..5, "$days Bosse in acht Tagen")
        assertTrue(w.state(a).marches.isEmpty() && w.state(a).zombiesDefeated == 1L)
    }
}
