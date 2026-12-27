package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.AuditLogT
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.login
import bayern.kickner.ruinborn.server.engine.markActive
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.playerOrNull
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

/** After a new world an account has no game progress until its next login. Everything that concerns accounts has to work without it (E-91). */
class NewWorldAccountsTest {
    private val w = TestWorld(maxPlayers = 3)
    private val admin = w.register("admin")
    private val anna = w.register("anna")
    private val bert = w.register("bert")

    @AfterTest
    fun tearDown() = w.close()

    private fun newWorld() {
        runBlocking { w.app.stop() }
        assertTrue(NewWorld.run(w.config, { NewWorld.CONFIRMATION }, {}))
        w.restart()
        w.exec { login(admin) }
        assertNull(w.exec { ok(playerOrNull(bert)) })
    }

    private fun admin(text: String) = w.exec { adminCommand(admin, AdminCommand.parse(text)!!) }
    private fun exists(name: String) = w.exec { ok(accountByName(name)) } != null

    @Test
    fun banAndUnbanBeforeTheNextLogin() {
        newWorld()
        admin("/ban bert 7d Beleidigung")
        assertRefused(ErrorCode.BANNED, w.tryExec { login(bert) })
        admin("/unban bert")
        w.exec { login(bert) }
        assertEquals("bert", w.state(bert).name)
        assertEquals(0L, w.state(bert).shieldUntil)
    }

    @Test
    fun whoeverNeverComesBackIsDeletedAfter120Days() {
        newWorld()
        w.exec { login(anna) }
        w.advance(119 * MS_PER_DAY)
        assertTrue(exists("bert"))
        w.run { markActive(anna) }
        assertRefused(ErrorCode.SERVER_FULL, w.tryExec { register("carl", "v1\$x\$y") })
        w.advance(3 * MS_PER_DAY)
        assertFalse(exists("bert"))
        assertTrue(exists("anna") && exists("admin"))
        val entry = w.exec { ok(AuditLogT.selectAll().where { AuditLogT.action eq "delete" }.single()[AuditLogT.details]) }
        assertEquals("inaktiv, letzte Aktivität 01.10.2026 12:00", entry)
        w.register("carl")
    }

    /** Sessions renew themselves, so the last login can be much older than the last visit. The time starts over with the new world. */
    @Test
    fun nobodyIsDeletedRightAfterTheNewWorld() {
        repeat(4) {
            w.advance(40 * MS_PER_DAY)
            w.run { listOf(admin, anna, bert).forEach { markActive(it) } }
        }
        newWorld()
        w.advance(100 * MS_PER_DAY)
        assertTrue(exists("anna") && exists("bert"))
        w.advance(25 * MS_PER_DAY)
        assertFalse(exists("anna") || exists("bert"))
        // Another new world gives everybody the full time again.
        w.register("carl")
        newWorld()
        w.advance(100 * MS_PER_DAY)
        assertTrue(exists("carl"))
    }

    @Test
    fun aBanCountsFromItsEnd() {
        newWorld()
        admin("/ban bert 100d")
        w.advance(200 * MS_PER_DAY)
        assertNotNull(w.exec { ok(accountByName("bert")) }, "100 Tage nach Ende der Sperre")
        w.advance(25 * MS_PER_DAY)
        assertFalse(exists("bert"))
    }
}
