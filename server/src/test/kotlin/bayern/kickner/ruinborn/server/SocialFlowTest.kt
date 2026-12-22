package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.addReport
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.allianceDetail
import bayern.kickner.ruinborn.server.engine.allianceRequests
import bayern.kickner.ruinborn.server.engine.allianceSettings
import bayern.kickner.ruinborn.server.engine.allianceTag
import bayern.kickner.ruinborn.server.engine.answerRequest
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.cancelTimer
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.chatHistory
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.deleteReport
import bayern.kickner.ruinborn.server.engine.disbandAlliance
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.equipCosmetics
import bayern.kickner.ruinborn.server.engine.helpAll
import bayern.kickner.ruinborn.server.engine.helpRequests
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.hqLevel
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.manageMember
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.marchesOf
import bayern.kickner.ruinborn.server.engine.markActive
import bayern.kickner.ruinborn.server.engine.markAllReportsRead
import bayern.kickner.ruinborn.server.engine.memberLimit
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.placeBase
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.server.engine.powerOf
import bayern.kickner.ruinborn.server.engine.profile
import bayern.kickner.ruinborn.server.engine.ranking
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportChat
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.requestHelp
import bayern.kickner.ruinborn.server.engine.searchAlliances
import bayern.kickner.ruinborn.server.engine.sendHome
import bayern.kickner.ruinborn.server.engine.setRank
import bayern.kickner.ruinborn.server.engine.speedup
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.server.engine.transferInactiveLeaders
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.server.engine.unlockCosmetic
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.AllianceSettingsRequest
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/** Everything players do with each other apart from fighting: chat, reports, alliances, rankings, reinforcements. */
class SocialFlowTest {
    private val w = TestWorld()

    /** Everything the server would push to the apps. */
    private val sent = mutableListOf<Pair<Long?, WsEvent>>()

    init {
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) { sent += playerId to event }
            override fun broadcast(event: WsEvent) { sent += null to event }
            override fun endSessions(playerId: Long, reason: String) { sent += playerId to WsEvent.SessionEnded(reason) }
        }
    }

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    private fun player(name: String, hq: Int = 5): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to hq, Plot.MAUER to hq - 1, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to hq)
        return pid
    }

    private fun alliance(leader: Long, name: String = "Die Ersten", tag: String = "ERS", mode: JoinMode = JoinMode.OPEN): Long =
        w.exec { createAlliance(leader, AllianceCreateRequest(name, tag, mode, "Hallo")) }

    private fun titles(pid: Long) = w.exec { ok(reportList(pid, null, 50)) }.map { it.title }
    private fun rank(pid: Long) = w.state(pid).alliance?.rank
    private fun chatOf(events: List<Pair<Long?, WsEvent>>) = events.mapNotNull { (to, e) -> (e as? WsEvent.Chat)?.let { to to it.message.text } }

    // ---------------------------------------------------------------- Chat and reports

    @Test
    fun allianceChatStaysInTheAlliance() {
        val a = player("anna")
        val b = player("bert")
        val c = player("carl")
        val aid = alliance(a)
        alliance(c, "Die Anderen", "AND")
        w.exec { joinAlliance(b, aid) }
        sent.clear()
        w.exec { postChat(a, "alliance", "Angriff um acht") }
        assertEquals(setOf(a to "Angriff um acht", b to "Angriff um acht"), chatOf(sent).toSet(), "nur an Mitglieder")
        assertEquals(1, w.exec { chatHistory(b, "alliance", null, 50) }.size)
        assertEquals(0, w.exec { chatHistory(c, "alliance", null, 50) }.size)
        assertEquals(0, w.exec { chatHistory(a, "world", null, 50) }.size)
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { chatHistory(c, "alliance:$aid", null, 50) })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { postChat(c, "alliance:$aid", "Hallo") })
        w.exec { leaveAlliance(b) }
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { chatHistory(b, "alliance", null, 50) })
    }

    @Test
    fun chatHistoryComesInPages() {
        val a = player("anna")
        (1..5).forEach { i -> w.exec { postChat(a, "world", "Nachricht $i") }; w.advance(2_000) }
        val last = w.exec { chatHistory(a, "world", null, 2) }
        assertEquals(listOf("Nachricht 4", "Nachricht 5"), last.map { it.text })
        assertEquals(listOf("Nachricht 2", "Nachricht 3"), w.exec { chatHistory(a, "world", last.first().id, 2) }.map { it.text })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { reportChat(a, 999) })
    }

    @Test
    fun reportsArePrivate() {
        val a = player("anna")
        val b = player("bert")
        w.run { addReport(a, SystemReport("Geheim", "Text"), "Geheim") }
        val id = w.exec { ok(reportList(a, null, 10)) }.single { it.title == "Geheim" }.id
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { openReport(b, id) })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { deleteReport(b, id) })
        assertFalse(w.exec { ok(reportList(a, null, 10)) }.single { it.id == id }.read)
        val unread = w.state(a).unreadReports
        assertEquals(SystemReport("Geheim", "Text"), w.exec { openReport(a, id) }.payload)
        assertEquals(unread - 1, w.state(a).unreadReports)
        w.exec { deleteReport(a, id) }
        assertTrue("Geheim" !in titles(a))
        w.run { repeat(3) { addReport(a, SystemReport("$it", ""), "$it") } }
        w.exec { markAllReportsRead(a) }
        assertEquals(0, w.state(a).unreadReports)
    }

    // ---------------------------------------------------------------- Alliance management

    @Test
    fun ranksDecideWhoMayDoWhat() {
        val (lead, officer, second, member) = listOf("anna", "bert", "carl", "dora").map { player(it) }
        val stranger = player("emil")
        val aid = alliance(lead)
        listOf(officer, second, member).forEach { p -> w.exec { joinAlliance(p, aid) } }
        listOf(officer, second).forEach { p -> w.exec { manageMember(lead, p, "promote") } }
        val settings = AllianceSettingsRequest(JoinMode.REQUEST, "Neu")
        assertRefused(ErrorCode.FORBIDDEN, w.tryExec { allianceSettings(member, settings) })
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { allianceSettings(stranger, settings) })
        w.exec { allianceSettings(officer, settings) }
        assertEquals("Neu", w.exec { allianceDetail(stranger, aid) }.description)
        assertRefused(ErrorCode.VALIDATION, w.tryExec { allianceSettings(lead, settings.copy(description = "x".repeat(5_000))) })

        listOf("promote", "demote", "make-leader").forEach { assertRefused(ErrorCode.FORBIDDEN, w.tryExec { manageMember(officer, member, it) }) }
        assertRefused(ErrorCode.FORBIDDEN, w.tryExec { manageMember(officer, second, "kick") })
        assertRefused(ErrorCode.FORBIDDEN, w.tryExec { manageMember(member, officer, "kick") })
        assertRefused(ErrorCode.VALIDATION, w.tryExec { manageMember(lead, lead, "kick") })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { manageMember(lead, stranger, "kick") })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { manageMember(lead, member, "adopt") })
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { manageMember(stranger, member, "kick") })
        w.exec { manageMember(lead, second, "demote") }
        assertEquals(AllianceRank.MEMBER, rank(second))
        w.exec { manageMember(officer, second, "kick") }
        assertNull(rank(second))
        assertTrue("Aus der Allianz entfernt" in titles(second))
        assertRefused(ErrorCode.FORBIDDEN, w.tryExec { disbandAlliance(officer) })
        assertRefused(ErrorCode.VALIDATION, w.tryExec { disbandAlliance(lead) })
    }

    @Test
    fun joinRequests() {
        val a = player("anna")
        val b = player("bert")
        val c = player("carl")
        val aid = alliance(a, mode = JoinMode.REQUEST)
        val other = alliance(c, "Die Anderen", "AND")
        w.exec { joinAlliance(b, aid) }
        w.exec { joinAlliance(b, aid) }
        assertEquals(listOf(b), w.exec { allianceRequests(a) }.map { it.playerId }, "doppelte Anfragen zählen einmal")
        assertTrue(w.exec { ok(searchAlliances(b, "ers")) }.single().requested)
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { answerRequest(c, b, true) })
        w.exec { answerRequest(a, b, false) }
        assertNull(rank(b))
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { answerRequest(a, b, true) })
        // Joining somewhere else withdraws the request.
        w.exec { joinAlliance(b, aid) }
        w.exec { joinAlliance(b, other) }
        assertEquals(0, w.exec { allianceRequests(a) }.size)
        assertRefused(ErrorCode.FORBIDDEN, w.tryExec { allianceRequests(b) })
        // Old requests disappear.
        val d = player("dora")
        w.exec { joinAlliance(d, aid) }
        w.advance((w.balance.alliance.requestExpiryDays * MS_PER_DAY).toLong() + 1)
        assertEquals(0, w.exec { allianceRequests(a) }.size)
    }

    @Test
    fun allianceSizeAndEntryLevel() {
        val a = player("anna")
        val aid = alliance(a)
        val low = w.register("klein")
        if (w.balance.alliance.joinMinHq > 1) assertRefused(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { joinAlliance(low, aid) })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { joinAlliance(low, 999) })
        val limit = w.exec { ok(memberLimit(aid)) }
        (1 until limit).forEach { i -> player("m$i").let { p -> w.exec { joinAlliance(p, aid) } } }
        val late = player("spaet")
        assertRefused(ErrorCode.ALLIANCE_FULL, w.tryExec { joinAlliance(late, aid) })
        w.exec { allianceSettings(a, AllianceSettingsRequest(JoinMode.REQUEST, "")) }
        assertRefused(ErrorCode.ALLIANCE_FULL, w.tryExec { joinAlliance(late, aid) })
        assertEquals(limit, w.exec { allianceDetail(late, aid) }.members.size)
    }

    @Test
    fun leadershipPassesOnWhenTheLeaderIsAway() {
        val (lead, officer, member) = listOf("anna", "bert", "carl").map { player(it) }
        val aid = alliance(lead)
        listOf(officer, member).forEach { p -> w.exec { joinAlliance(p, aid) } }
        w.exec { manageMember(lead, officer, "promote") }
        repeat(w.balance.alliance.leaderInactiveDays.toInt()) {
            assertEquals(AllianceRank.LEADER, rank(lead))
            w.advance(MS_PER_DAY)
            w.run { markActive(officer); markActive(member) }
        }
        w.advance(MS_PER_DAY)
        assertEquals(listOf(AllianceRank.OFFICER, AllianceRank.LEADER, AllianceRank.MEMBER), listOf(lead, officer, member).map { rank(it) })
        assertEquals("bert", w.exec { allianceDetail(lead, aid) }.summary.leaderName)
    }

    @Test
    fun helpOnlyOnceAndNotForTraining() {
        val a = player("anna")
        val b = player("bert")
        val aid = alliance(a)
        w.exec { joinAlliance(b, aid) }
        w.exec { train(a, TrainRequest(BuildingType.BARRACKS, 1, 50)) }
        assertRefused(ErrorCode.VALIDATION, w.tryExec { requestHelp(a, timers(a).single().id) })
        w.run { credit(a, Cost(50_000, 50_000, 50_000)) }
        w.exec { build(a, BuildRequest(Plot.LAGER)) }
        val t = w.state(a).timers.single { it.kind == TimerKind.BUILD }.id
        assertEquals(0, w.exec { helpRequests(b) }.size)
        w.exec { requestHelp(a, t) }
        assertRefused(ErrorCode.VALIDATION, w.tryExec { requestHelp(a, t) })
        assertEquals(listOf("anna"), w.exec { helpRequests(b) }.map { it.playerName })
        assertEquals(0, w.exec { helpRequests(a) }.size, "sich selbst hilft man nicht")
        assertEquals(0, w.exec { helpAll(a) })
        val lone = player("carl")
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { helpRequests(lone) })
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { helpAll(lone) })
    }

    @Test
    fun othersLearnThatHelpIsNoLongerNeeded() {
        val a = player("anna")
        val b = player("bert")
        val aid = alliance(a)
        w.exec { joinAlliance(b, aid) }
        w.run { credit(a, Cost(90_000, 90_000, 90_000)); addItem(a, ItemId.SPEED_8H, 9) }
        val ends = mapOf<String, (Long) -> Unit>(
            "abgebrochen" to { t -> w.exec { cancelTimer(a, t) } },
            "beschleunigt" to { t -> w.exec { speedup(a, t, ItemId.SPEED_8H, 3) } },
            "abgelaufen" to { _ -> w.advance(MS_PER_DAY); w.state(a) },
        )
        ends.forEach { (how, end) ->
            w.exec { build(a, BuildRequest(Plot.LAGER)) }
            val t = w.state(a).timers.single().id
            w.exec { requestHelp(a, t) }
            assertEquals(1, w.state(b).openAllianceHelps)
            sent.clear()
            end(t)
            assertEquals(0, w.state(a).timers.size, how)
            assertEquals(0, w.state(b).openAllianceHelps)
            assertTrue(b to WsEvent.StateChanged in sent, "$how: die App von Bert zeigt sonst weiter eine offene Hilfe")
        }
    }

    // ---------------------------------------------------------------- Rankings, profile, cosmetics

    @Test
    fun rankings() {
        val a = player("anna")
        val b = player("bert", hq = 9)
        val c = player("carl")
        val aid = alliance(a)
        val other = alliance(b, "Die Anderen", "AND")
        w.exec { joinAlliance(c, aid) }
        w.run {
            PlayerT.update({ PlayerT.id eq a }) { it[zombiesDefeated] = 7 }
            PlayerT.update({ PlayerT.id eq c }) { it[zombiesDefeated] = 20 }
        }
        val zombies = w.exec { ranking(a, "zombies") }
        assertEquals(listOf("carl" to 20L, "anna" to 7L, "bert" to 0L), zombies.entries.map { it.name to it.value })
        assertEquals(listOf(1, 2, 3), zombies.entries.map { it.rank })
        assertEquals("ERS", zombies.own!!.allianceTag)
        assertEquals(2, zombies.own!!.rank)
        val power = w.exec { ranking(c, "alliance-power") }
        fun sum(vararg p: Long) = w.exec { ok(p.sumOf { powerOf(it) }) }
        assertEquals(mapOf(aid to sum(a, c), other to sum(b)), power.entries.associate { it.id to it.value })
        assertEquals(aid, power.own!!.id)
        assertEquals(power.entries.sortedByDescending { it.value }, power.entries)
        val dora = player("dora")
        assertNull(w.exec { ranking(dora, "alliance-power") }.own)
    }

    @Test
    fun profileShowsWhatIsPublic() {
        val a = player("anna")
        val aid = alliance(a)
        val p = w.exec { profile(a) }
        assertEquals(listOf<Any?>("anna", aid, "ERS", "Die Ersten", 5), listOf(p.name, p.allianceId, p.allianceTag, p.allianceName, p.hqLevel))
        assertEquals(w.state(a).base, p.base)
        assertEquals(w.exec { ok(powerOf(a)) }, p.power)
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { profile(999) })
    }

    @Test
    fun cosmeticsMustBeUnlocked() {
        val a = player("anna")
        fun equip(skin: Cosmetic? = null, frame: Cosmetic? = null) = w.tryExec { equipCosmetics(a, skin, frame) }
        assertRefused(ErrorCode.VALIDATION, equip(skin = Cosmetic.SKIN_CROWN))
        assertRefused(ErrorCode.VALIDATION, equip(frame = Cosmetic.FRAME_DOOM))
        w.run { unlockCosmetic(a, Cosmetic.SKIN_CROWN); unlockCosmetic(a, Cosmetic.FRAME_DOOM) }
        assertRefused(ErrorCode.VALIDATION, equip(skin = Cosmetic.FRAME_DOOM))
        assertRefused(ErrorCode.VALIDATION, equip(frame = Cosmetic.SKIN_CROWN))
        assertIs<ResultOf2.Success<*>>(equip(skin = Cosmetic.SKIN_CROWN))
        assertEquals(Cosmetic.SKIN_CROWN to Cosmetic.FRAME_DEFAULT, w.exec { profile(a) }.let { it.skin to it.frame })
        assertIs<ResultOf2.Success<*>>(equip(frame = Cosmetic.FRAME_DOOM))
        assertEquals(Cosmetic.SKIN_CROWN to Cosmetic.FRAME_DOOM, w.exec { profile(a) }.let { it.skin to it.frame })
    }

    // ---------------------------------------------------------------- Reinforcements and rallies on the way

    @Test
    fun hostSendsReinforcementsHome() {
        val a = player("anna")
        val b = player("bert")
        val aid = alliance(a)
        w.exec { joinAlliance(b, aid) }
        val home = w.state(a).base
        val id = w.exec { startMarch(b, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(50), home.x, home.y)) }
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { sendHome(a, id) })
        w.advance(w.state(b).marches.single().arriveAt - w.clock.now())
        assertEquals(MarchState.STATIONED, w.state(b).marches.single().state)
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { sendHome(b, id) })
        w.exec { sendHome(a, id) }
        assertEquals(MarchState.RETURNING, w.state(b).marches.single().state)
        assertRefused(ErrorCode.VALIDATION, w.tryExec { recall(b, id) })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { recall(a, id) })
        w.advance(w.state(b).marches.single().arriveAt - w.clock.now())
        assertEquals(200, w.state(b).troops.single().home)
    }

    @Test
    fun rallyParticipantsMayLeaveUntilTheStart() {
        val (a, b, c) = listOf("anna", "bert", "carl").map { player(it) }
        listOf(a, b, c).forEachIndexed { i, p -> w.placeBase(p, 40, 40 + 2 * i) }
        val aid = alliance(a)
        listOf(b, c).forEach { p -> w.exec { joinAlliance(p, aid) } }
        val (x, y) = w.placeObject(a, MapObjectKind.NEST, 1)
        val wait = w.balance.rally.waitMinutes.max()
        val rally = w.exec { createRally(a, RallyRequest(x, y, wait, HeroId.RHEA, inf(100))) }
        val join = RallyJoinRequest(HeroId.RHEA, inf(50))
        val bertsMarch = w.exec { joinRally(b, rally, join) }
        w.exec { joinRally(c, rally, join) }
        assertRefused(ErrorCode.VALIDATION, w.tryExec { joinRally(a, rally, join) })
        assertRefused(ErrorCode.VALIDATION, w.tryExec { joinRally(b, rally, join) })
        // Bert has arrived and waits, he can still go home on his own.
        w.advance(w.state(b).marches.single().arriveAt - w.clock.now())
        assertEquals(MarchState.WAITING, w.state(b).marches.single().state)
        w.exec { recall(b, bertsMarch) }
        assertEquals(MarchState.RETURNING, w.state(b).marches.single().state)
        assertEquals(setOf(a, c), w.exec { ok(alliRallies(b)) }.single().participants.map { it.playerId }.toSet())
        // The starter's recall calls the whole rally off.
        w.exec { recall(a, marchesOf(a).single().id) }
        assertEquals(0, w.exec { ok(alliRallies(b)) }.size)
        assertEquals(0, w.state(a).marches.size)
        assertEquals(MarchState.RETURNING, w.state(c).marches.single().state)
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { joinRally(b, rally, join) })
        repeat(2) { w.advance(wait * 60_000L) }
        listOf(a, b, c).forEach { p ->
            assertEquals(200, w.state(p).troops.single().home)
            assertNull(w.state(p).heroes.single { it.hero == HeroId.RHEA }.marchId)
        }
        assertEquals(1, w.exec { ok(listOf(mapObjectAt(x, y)!!)) }.size, "das Nest steht noch")
    }

    @Test
    fun alliancesAreFoundByNameAndTag() {
        val (a, b, c) = listOf("anna", "bert", "carl").map { player(it) }
        w.run { changeTroops(b, UnitType.INFANTRY, 1, 500, 0) }
        val wolves = alliance(a, "Die Wölfe", "WLF", JoinMode.REQUEST)
        val bears = alliance(b, "Bärenhöhle", "XYZ")
        fun find(q: String?) = w.exec { ok(searchAlliances(c, q)) }.map { it.id }
        assertEquals(listOf(bears, wolves), find(null), "die stärkste zuerst")
        assertEquals(listOf(bears, wolves), find("  "))
        assertEquals(listOf(wolves), find(" WÖLFE "))
        assertEquals(listOf(bears), find("xy"))
        assertEquals(emptyList(), find("löwen"))
        w.exec { joinAlliance(c, wolves) }
        val found = w.exec { ok(searchAlliances(c, "")) }.associateBy { it.id }
        assertEquals(listOf(false, true), listOf(bears, wolves).map { found.getValue(it).requested })
        assertEquals(w.state(b).power, found.getValue(bears).power)
        assertEquals("bert" to 1, found.getValue(bears).let { it.leaderName to it.members })
    }

    @Test
    fun officersComeFirstWhenTheLeaderIsAway() {
        val (a, b, c, d) = listOf("anna", "bert", "carl", "dora").map { player(it) }
        val aid = alliance(a)
        listOf(b, c, d).forEach { p -> w.exec { joinAlliance(p, aid) } }
        fun activeAgo(pid: Long, days: Double) = w.run { PlayerT.update({ PlayerT.id eq pid }) { it[lastActiveAt] = now - (days * MS_PER_DAY).toLong() } }
        w.run { setRank(b, AllianceRank.OFFICER); setRank(c, AllianceRank.OFFICER) }
        val limit = w.balance.alliance.leaderInactiveDays
        listOf(a to limit, b to 3.0, c to 2.0, d to 0.0).forEach { (p, days) -> activeAgo(p, days) }
        w.run { transferInactiveLeaders() }
        assertEquals(AllianceRank.LEADER, rank(a), "genau an der Grenze noch nicht")
        activeAgo(a, limit + 0.01)
        w.run { transferInactiveLeaders() }
        // Dora was there most recently, but officers come first. Of those the more active one.
        assertEquals(listOf(AllianceRank.OFFICER, AllianceRank.OFFICER, AllianceRank.LEADER, AllianceRank.MEMBER), listOf(a, b, c, d).map { rank(it) })
    }

    @Test
    fun reinforcementsNeedRoomAtTheHost() {
        val (a, b, c) = listOf("anna", "bert", "carl").map { player(it) }
        listOf(a, b, c).forEachIndexed { i, p -> w.placeBase(p, 40, 40 + 2 * i) }
        val aid = alliance(b)
        listOf(a, c).forEach { p -> w.exec { joinAlliance(p, aid) } }
        w.run { listOf(b, c).forEach { changeTroops(it, UnitType.INFANTRY, 1, 10_000, 0) } }
        fun send(pid: Long, n: Int, hero: HeroId = HeroId.RHEA) = w.tryExec { startMarch(pid, MarchRequest(MarchKind.REINFORCE, hero, inf(n), 40, 40)) }
        w.setLevels(a, Plot.ALLIANZ to 0)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, send(b, 1))
        w.setLevels(a, Plot.ALLIANZ to 1)
        w.setLevels(b, Plot.SAMMELPUNKT to 20)
        val cap = w.app.game.rules.reinforceCapacity(1).toInt()
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, send(b, cap + 1))
        assertIs<ResultOf2.Success<*>>(send(b, cap - 10))
        w.run { ensureHeroes(b, 10) }
        assertRefused(ErrorCode.VALIDATION, send(b, 1, HeroId.VIKTOR))
        w.advance(w.state(b).marches.single().arriveAt - w.clock.now())
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, send(c, 11))
        assertIs<ResultOf2.Success<*>>(send(c, 10))
    }
}
