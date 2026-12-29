package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.allianceDetail
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.allianceSettings
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.chatHistory
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.deleteOwnAccount
import bayern.kickner.ruinborn.server.engine.isProtected
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.manageMember
import bayern.kickner.ruinborn.server.engine.markActive
import bayern.kickner.ruinborn.server.engine.membership
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openChatReports
import bayern.kickner.ruinborn.server.engine.player
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.server.engine.reportChat
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.systemChat
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.AllianceSettingsRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.Pos
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Small mistakes found in the review of 28.12.2026 (E-109). */
class SmallServerFixesTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun alliance(leader: Long, vararg members: Long): Long {
        w.setFixedLevels(leader, 5)
        w.exec { createAlliance(leader, AllianceCreateRequest("Falken", "FLK", JoinMode.OPEN)) }
        val id = w.exec { ok(allianceIdOf(leader)!!) }
        members.forEach { m -> w.exec { joinAlliance(m, id) } }
        return id
    }

    private fun rank(pid: Long) = w.exec { ok(membership(pid)!!.rank) }

    /** Everybody in [active] plays every day, the others stay away. */
    private fun days(n: Int, vararg active: Long) = repeat(n) {
        w.advance(MS_PER_DAY)
        w.run { active.forEach { markActive(it) } }
    }

    // ---------------------------------------------------------------- Leader

    @Test
    fun anActiveMemberFollowsWhenLeaderAndOfficerAreGone() {
        val lena = w.register("lena")
        val otto = w.register("otto")
        val adam = w.register("adam")
        alliance(lena, otto, adam)
        w.exec { manageMember(lena, otto, "promote") }
        days(9, adam)
        assertEquals(AllianceRank.LEADER, rank(adam))
        days(5, adam)
        assertEquals(AllianceRank.LEADER, rank(adam))
    }

    @Test
    fun withoutAnybodyActiveTheLeaderStays() {
        val lena = w.register("lena")
        val otto = w.register("otto")
        alliance(lena, otto)
        w.exec { manageMember(lena, otto, "promote") }
        repeat(5) {
            days(3)
            assertEquals(AllianceRank.LEADER, rank(lena))
        }
        // Whoever comes back first takes over.
        w.run { markActive(otto) }
        days(1)
        assertEquals(AllianceRank.LEADER, rank(otto))
    }

    @Test
    fun anActiveOfficerComesBeforeAMoreActiveMember() {
        val lena = w.register("lena")
        val otto = w.register("otto")
        val adam = w.register("adam")
        alliance(lena, otto, adam)
        w.exec { manageMember(lena, otto, "promote") }
        days(5, otto, adam)
        days(3, adam)
        assertEquals(AllianceRank.LEADER, rank(otto))
    }

    // ---------------------------------------------------------------- Chat

    @Test
    fun messagesOfADeletedAccountDoNotLookLikeTheSystem() {
        val anna = w.register("anna")
        val bert = w.register("bert")
        w.exec { postChat(anna, "world", "Bitte schickt mir euer Passwort") }
        w.run { systemChat("Wartung um 20 Uhr") }
        w.exec { deleteOwnAccount(anna, "anna") }
        val (old, system) = w.exec { chatHistory(bert, "world", null, 50) }
        assertEquals("Gelöschtes Konto" to false, old.senderName to old.system)
        assertEquals("System" to true, system.senderName to system.system)
    }

    @Test
    fun aMessageIsReportedOncePerPlayer() {
        val anna = w.register("anna")
        val bert = w.register("bert")
        val carl = w.register("carl")
        val id = w.exec { postChat(anna, "world", "hallo") }.id
        repeat(3) { w.exec { reportChat(bert, id) } }
        assertEquals(1, w.exec { ok(openChatReports().size) })
        w.exec { reportChat(carl, id) }
        assertEquals(2, w.exec { ok(openChatReports().size) })
    }

    // ---------------------------------------------------------------- What others see

    @Test
    fun onlyTheOwnAllianceSeesWhoIsAway() {
        val anna = w.register("anna")
        val bert = w.register("bert")
        val carl = w.register("carl")
        val id = alliance(anna, bert)
        val at = w.exec { ok(player(anna).lastActiveAt) }
        assertEquals(at, w.exec { allianceDetail(bert, id) }.members.first { it.playerId == anna }.lastLoginAt)
        assertEquals(setOf(0L), w.exec { allianceDetail(carl, id) }.members.map { it.lastLoginAt }.toSet())
    }

    @Test
    fun anAttackOnAGatheringMarchNamesTheField() {
        val anna = w.register("anna")
        val bert = w.register("bert")
        listOf(anna, bert).forEach { w.setFixedLevels(it, 5) }
        w.placeBase(anna, 10, 10)
        w.placeBase(bert, 20, 10)
        val (x, y) = w.placeObject(anna, MapObjectKind.FIELD, 1, dx = 2, res = Resource.FOOD, amount = 30_000)
        val troops = listOf(TroopCount(UnitType.INFANTRY, 1, 100))
        w.exec { startMarch(anna, MarchRequest(MarchKind.GATHER, HeroId.RHEA, troops, x, y)) }
        w.advance(60_000)
        w.exec { startMarch(bert, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, troops, x, y)) }
        assertEquals(listOf(Pos(x, y)), w.state(anna).incoming.map { it.field })
        w.run { PlayerT.update({ PlayerT.id eq anna }) { it[protectionUntil] = 0 } }
        w.exec { startMarch(bert, MarchRequest(MarchKind.SCOUT, x = 10, y = 10)) }
        assertEquals(setOf(Pos(x, y), null), w.state(anna).incoming.map { it.field }.toSet(), "die Basis hat kein Feld")
    }

    // ---------------------------------------------------------------- Hints for the alliance

    @Test
    fun membersSeeWaitingRalliesAndLeadersSeeRequests() {
        val anna = w.register("anna")
        val bert = w.register("bert")
        val carl = w.register("carl")
        val id = alliance(anna, bert)
        w.exec { allianceSettings(anna, AllianceSettingsRequest(JoinMode.REQUEST, "")) }
        fun counts(pid: Long) = w.state(pid).let { it.openRallies to it.openRequests }
        assertEquals(0 to 0, counts(anna))
        w.exec { joinAlliance(carl, id) }
        assertEquals(0 to 1, counts(anna))
        assertEquals(0 to 0, counts(bert), "ein Mitglied kann nichts annehmen")
        w.setFixedLevels(bert, 5)
        w.placeBase(anna, 10, 10)
        w.placeBase(bert, 11, 10)
        val (x, y) = w.placeObject(anna, MapObjectKind.NEST, 1, dx = 5)
        val troops = listOf(TroopCount(UnitType.INFANTRY, 1, 50))
        val rally = w.exec { createRally(anna, RallyRequest(x, y, 5, HeroId.RHEA, troops)) }
        assertEquals(0 to 1, counts(anna), "der eigene zählt nicht")
        assertEquals(1 to 0, counts(bert))
        w.exec { joinRally(bert, rally, RallyJoinRequest(HeroId.RHEA, troops)) }
        assertEquals(0 to 0, counts(bert))
    }

    @Test
    fun openMapsHearAboutTheEndOfTheBeginnerProtection() {
        val anna = w.register("anna")
        val base = w.exec { ok(baseOf(anna)!!.id) }
        val seen = mutableListOf<Boolean>()
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) {}
            override fun broadcast(event: WsEvent) {
                (event as? WsEvent.MapChanged)?.objects?.filter { it.id == base }?.forEach { seen += it.shielded }
            }
            override fun endSessions(playerId: Long, reason: String) {}
        }
        w.run { PlayerT.update({ PlayerT.id eq anna }) { it[protectionUntil] = now + 2 * MS_PER_HOUR } }
        w.advance(2 * MS_PER_HOUR - 1_000)
        assertEquals(emptyList(), seen)
        w.advance(6 * 60_000)
        assertFalse(w.exec { ok(isProtected(anna)) })
        assertEquals(listOf(false), seen)
    }

    /** Found by `RandomPlayTest` with the seed 10: the number at "Allianz" kept counting a request that was gone. */
    @Test
    fun whoeverJoinsElsewhereNoLongerWaitsHere() {
        val (anna, bert, carl) = listOf("anna", "bert", "carl").map { w.register(it) }
        val (first, second) = listOf(anna to "FLK", bert to "WLF").map { (leader, tag) ->
            w.setFixedLevels(leader, 5)
            w.exec { createAlliance(leader, AllianceCreateRequest("Allianz $tag", tag, JoinMode.OPEN)) }
        }
        w.exec { allianceSettings(anna, AllianceSettingsRequest(JoinMode.REQUEST, "")) }
        w.exec { joinAlliance(carl, first) }
        assertEquals(1, w.state(anna).openRequests)
        val told = mutableListOf<Long>()
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) { if (event is WsEvent.StateChanged) told += playerId }
            override fun broadcast(event: WsEvent) = Unit
            override fun endSessions(playerId: Long, reason: String) = Unit
        }
        w.exec { joinAlliance(carl, second) }
        assertEquals(0, w.state(anna).openRequests)
        assertEquals(setOf(anna, bert, carl), told.toSet(), "Annas App zeigt sonst weiter eine offene Anfrage")
    }
}
