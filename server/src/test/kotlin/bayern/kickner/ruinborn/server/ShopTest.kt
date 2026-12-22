package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.AuditLogT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.addBadges
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.buy
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.itemCount
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.weekKey
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Badges, shop and admin gift (E-40, E-41). */
class ShopTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun expectError(code: ErrorCode, r: Res<*>) {
        assertIs<ResultOf2.Failure<*>>(r, "Fehler $code erwartet, war $r")
        assertEquals(code, (r.value as GameError).code)
    }

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    private fun badges(pid: Long) = w.state(pid).badges

    @Test
    fun reinforcementThatFightsGivesBadges() {
        val a = w.register("anna")
        val b = w.register("bert")
        val e = w.register("emil")
        listOf(a, b, e).forEach { w.setLevels(it, Plot.HQ to 4, Plot.MAUER to 3, Plot.ALLIANZ to 1) }
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "")) }
        w.exec { joinAlliance(b, aid) }
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[protectionUntil] = 0 } }
        val ab = w.state(a).base
        listOf(b to 2, e to 4).forEach { (p, dx) ->
            w.run {
                val x = ab.x + if (ab.x < 50) dx else -dx
                mapObjectAt(x, ab.y)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } }
                MapObjectT.update({ MapObjectT.id eq baseOf(p)!!.id }) { it[MapObjectT.x] = x; it[MapObjectT.y] = ab.y }
            }
        }
        w.exec { startMarch(b, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(100), ab.x, ab.y)) }
        w.advance(60_000)
        w.run { changeTroops(e, UnitType.INFANTRY, 1, 100, 0) }
        w.exec { startMarch(e, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(300), ab.x, ab.y)) }
        w.advance(5 * 60_000)
        assertEquals(10L, badges(b), "Verstärkung hat mitgekämpft")
        assertEquals(0L, badges(a))
        assertEquals(0L, badges(e))
    }

    @Test
    fun buyPaysBadgesAndGivesItem() {
        val p = w.register("max")
        w.run { addBadges(p, 100) }
        w.exec { buy(p, ItemId.SPEED_60M, 3) }
        assertEquals(10L, badges(p))
        assertEquals(3, w.exec { ok(itemCount(p, ItemId.SPEED_60M)) })
        expectError(ErrorCode.NOT_ENOUGH_RESOURCES, w.tryExec { buy(p, ItemId.SPEED_60M, 1) })
    }

    @Test
    fun itemNotInShopAndBadCount() {
        val p = w.register("max")
        w.run { addBadges(p, 10_000) }
        expectError(ErrorCode.VALIDATION, w.tryExec { buy(p, ItemId.SHIELD_7D, 1) })
        expectError(ErrorCode.VALIDATION, w.tryExec { buy(p, ItemId.SPEED_60M, 0) })
        expectError(ErrorCode.VALIDATION, w.tryExec { buy(p, ItemId.SPEED_60M, 101) })
    }

    @Test
    fun weeklyLimitAndWeekChange() {
        val p = w.register("admin") // never deleted while the clock jumps
        w.run { addBadges(p, 10_000) }
        // Sunday 22:59 UTC = 23:59 in Berlin (winter time)
        w.clock.time = Instant.parse("2026-11-29T22:59:00Z").toEpochMilli()
        w.advance(0)
        w.exec { buy(p, ItemId.SHIELD_3D, 1) }
        expectError(ErrorCode.VALIDATION, w.tryExec { buy(p, ItemId.SHIELD_3D, 1) })
        assertEquals(1, w.state(p).shopBought[ItemId.SHIELD_3D])
        val sunday = w.exec { ok(weekKey()) }
        // Monday 00:01 in Berlin
        w.clock.time = Instant.parse("2026-11-29T23:01:00Z").toEpochMilli()
        w.advance(0)
        assertNotEquals(sunday, w.exec { ok(weekKey()) })
        w.exec { buy(p, ItemId.SHIELD_3D, 1) }
        assertEquals(2, w.exec { ok(itemCount(p, ItemId.SHIELD_3D)) })
    }

    @Test
    fun giftGoesToEveryAccountWithReportAndAudit() {
        val admin = w.register("admin")
        val ids = listOf(w.register("anna"), w.register("bert"), admin)
        w.exec { adminCommand(admin, AdminCommand.parse("/gift SHIELD_24H 2 Danke fürs Spielen!")!!) }
        ids.forEach { p ->
            assertEquals(2, w.exec { ok(itemCount(p, ItemId.SHIELD_24H)) })
            assertTrue(w.exec { ok(reportList(p, null, 5)) }.any { it.title.startsWith("Geschenk") })
        }
        assertTrue(w.exec { ok(AuditLogT.selectAll().any { it[AuditLogT.action] == "gift" }) })
    }

    @Test
    fun giftRejectsBadInput() {
        val admin = w.register("admin")
        listOf("/gift SHIELD_24H 0", "/gift SHIELD_24H 101", "/gift NOPE 1", "/gift SHIELD_24H").forEach { cmd ->
            expectError(ErrorCode.VALIDATION, w.tryExec { adminCommand(admin, AdminCommand.parse(cmd)!!) })
        }
    }
}
