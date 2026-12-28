package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.Db
import bayern.kickner.ruinborn.server.db.Migrations
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.addReport
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.markActive
import bayern.kickner.ruinborn.server.engine.membership
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.player
import bayern.kickner.ruinborn.server.jobs.Backup
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.selectAll

/** A server that was switched off, ran out of space or got a database from somewhere else must not lose anything (E-118). */
class DowntimeTest {
    /** Every simulated day costs time, so the limits are a tenth of the real ones: deleted after 12 days instead of 120. */
    private val w = TestWorld(balance = BalanceCodec.default.let { it.copy(protection = it.protection.copy(inactivityDays = 3.0, offlineShieldDays = 6.0, deleteAfterDays = 12.0)) })

    @AfterTest
    fun tearDown() = w.close()

    private fun names(): Set<String> = w.exec { ok(AccountT.selectAll().map { it[AccountT.username] }.toSet()) }

    private fun switchedOff(days: Int) {
        runBlocking { w.app.stop() }
        w.clock.advance(days * MS_PER_DAY)
        w.restart()
        runBlocking { w.app.engine.tick() }
    }

    @Test
    fun timeWithoutAServerIsNoInactivity() {
        w.register("anna")
        val bert = w.register("bert")
        w.advance(8 * MS_PER_DAY)
        w.run { markActive(bert) }
        switchedOff(20)
        assertEquals(setOf("anna", "bert"), names())
        // Anna was away for 8 days before, so 4 more are left.
        w.advance(3 * MS_PER_DAY)
        assertEquals(setOf("anna", "bert"), names())
        w.advance(2 * MS_PER_DAY)
        assertEquals(setOf("bert"), names())
    }

    @Test
    fun aBanThatEndedDoesNotDeleteTheAccountEarlier() {
        val admin = w.register("admin")
        w.register("bert")
        w.exec { adminCommand(admin, AdminCommand.parse("/ban bert 3d")!!) }
        w.advance(4 * MS_PER_DAY)
        switchedOff(20)
        w.advance(10 * MS_PER_DAY)
        assertTrue("bert" in names(), "erst 11 von 12 Tagen seit dem Ende der Sperre")
        assertFalse(w.exec { ok(accountByName("bert")!!.bannedUntil > now) })
        w.advance(2 * MS_PER_DAY)
        assertFalse("bert" in names())
    }

    @Test
    fun aRunningBanKeepsItsEnd() {
        val admin = w.register("admin")
        w.register("bert")
        w.exec { adminCommand(admin, AdminCommand.parse("/ban bert 30d")!!) }
        val until = w.exec { ok(accountByName("bert")!!.bannedUntil) }
        switchedOff(10)
        assertEquals(until, w.exec { ok(accountByName("bert")!!.bannedUntil) })
    }

    @Test
    fun aPauseDoesNotChangeTheLeader() {
        val lena = w.register("lena")
        val otto = w.register("otto")
        w.setFixedLevels(lena, 5)
        w.exec { createAlliance(lena, AllianceCreateRequest("Falken", "FLK", JoinMode.OPEN)) }
        w.exec { joinAlliance(otto, allianceIdOf(lena)!!) }
        switchedOff(10)
        assertEquals(AllianceRank.LEADER, w.exec { ok(membership(lena)!!.rank) })
        assertEquals(0L, w.state(lena).offlineUntil)
    }

    @Test
    fun aShortRestartChangesNothing() {
        val anna = w.register("anna")
        val before = w.exec { ok(player(anna).lastActiveAt) }
        runBlocking { w.app.stop() }
        w.clock.advance(10 * 60_000L)
        w.restart()
        assertEquals(before, w.exec { ok(player(anna).lastActiveAt) })
    }

    // ---------------------------------------------------------------- Backup

    private fun backups() = File(w.config.backupDir).listFiles().orEmpty().map { it.name }.sorted()

    private fun accountsIn(f: File): Int = DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
        c.createStatement().use { st -> st.executeQuery("SELECT count(*) FROM account").use { it.next(); it.getInt(1) } }
    }

    /** A database that breaks off in the middle of the backup, like a full disk or a server that is stopped. */
    @Test
    fun anUnfinishedBackupIsNoBackup() {
        repeat(3) { w.register("spieler$it") }
        w.run { repeat(400) { i -> addReport(accountByName("spieler0")!!.id, SystemReport("T$i", "x".repeat(4000)), "T") } }
        runBlocking { w.app.stop() }
        val db = File(w.config.dbPath)
        DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c -> c.createStatement().use { it.execute("PRAGMA wal_checkpoint(TRUNCATE)") } }
        val whole = db.readBytes()
        RandomAccessFile(db, "rw").use { f -> f.seek(db.length() / 2 / 4096 * 4096); f.write(ByteArray(200 * 4096) { 0x55 }) }
        val backup = Backup(w.app)
        assertFailsWith<Exception> { backup.runNow(w.clock.now()) }
        assertEquals(emptyList(), backups(), "kein Rest, der später als Sicherung gilt")
        // Whatever is left of a server that was killed in the middle does not disturb the next one.
        File(w.config.backupDir, "unfinished.db").writeText("half")
        db.writeBytes(whole)
        val done = backup.runNow(w.clock.now())
        assertEquals(listOf(done.name), backups())
        assertEquals(3, accountsIn(done))
        w.restart()
    }

    // ---------------------------------------------------------------- Database of a newer server

    @Test
    fun aDatabaseOfANewerServerIsRefused() {
        val dir = Files.createTempDirectory("ruinborn-newer").toFile()
        val db = Db(File(dir, "newer.db").path)
        Migrations.migrate(db)
        db.newConnection().use { c -> c.createStatement().use { it.execute("UPDATE schema_version SET version = 900") } }
        val e = assertFailsWith<IllegalStateException> { Migrations.migrate(db) }
        assertTrue("neuer" in e.message.orEmpty(), e.message)
        dir.deleteRecursively()
    }
}
