package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import java.io.File
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking

/** Daily backups are the last resort, so making a new one must never cost an older one with other contents (E-90). */
class BackupTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    /** Backups run beside the engine. */
    private fun finishBackups() = runBlocking {
        w.app.engine.tick()
        w.app.scope.coroutineContext.job.children.toList().joinAll()
    }

    private fun day() {
        w.advance(MS_PER_DAY)
        finishBackups()
    }

    private fun files() = File(w.config.backupDir).listFiles()!!.sortedBy { it.name }

    /** Day of each backup and the number of accounts in it. */
    private fun backups(): Map<String, Int> = files().associate { f ->
        val accounts = DriverManager.getConnection("jdbc:sqlite:${f.path}").use { c ->
            c.createStatement().use { st -> st.executeQuery("SELECT count(*) FROM account").use { it.next(); it.getInt(1) } }
        }
        f.name.removePrefix("ruinborn-").removeSuffix(".db") to accounts
    }

    /** The steps from `docs/OPERATIONS.md`. */
    private fun restore(backup: File) {
        runBlocking { w.app.stop() }
        backup.copyTo(File(w.config.dbPath), overwrite = true)
        listOf("-wal", "-shm").forEach { File(w.config.dbPath + it).delete() }
        w.restart()
        finishBackups()
    }

    @Test
    fun restoringAnOldBackupKeepsTheNewerOnes() {
        repeat(6) {
            w.register("spieler$it")
            day()
        }
        val before = backups()
        assertEquals((1..6).associateBy { "2026-10-0${it + 1}" }, before)
        restore(files()[1])
        assertEquals(before, backups(), "Die Sicherungen nach dem 3.10. enthalten, was sonst nirgends mehr steht")
        // The next day the restored state gets a backup of its own.
        day()
        assertEquals(before + ("2026-10-08" to 2), backups())
    }

    @Test
    fun aLongDowntimeMakesOneBackup() {
        w.register("anna")
        repeat(3) { day() }
        val before = backups().keys
        runBlocking { w.app.stop() }
        w.clock.advance(16 * MS_PER_DAY)
        w.restart()
        finishBackups()
        assertEquals(before + "2026-10-20", backups().keys, "eine Sicherung von heute, nicht eine je verpasstem Tag")
        day()
        assertTrue("2026-10-21" in backups().keys, "danach wieder täglich")
    }
}
