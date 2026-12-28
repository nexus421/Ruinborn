package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.*
import bayern.kickner.ruinborn.client.render.BaseLook
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.latestChat
import bayern.kickner.ruinborn.client.state.mergeChat
import bayern.kickner.ruinborn.client.ui.allianceTab
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.*
import bayern.kickner.ruinborn.shared.model.*
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.scenes.scene2d.ui.Label
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Mistakes of the app found in the review of 28.12.2026 (E-112 to E-114). */
class AppFixesTest {
    private val now = System.currentTimeMillis()
    private fun Label.drawnText() = glyphLayout.runs.joinToString("") { r -> r.glyphs.joinToString("") { it.toString() } }
    private fun dialogTexts() = TestApp.dialog!!.texts().map { it.shown() }

    @Test
    fun hospitalForgetsHealedUnits() {
        val inf = TroopDto(UnitType.INFANTRY, 1, 0, 100)
        val veh = TroopDto(UnitType.VEHICLE, 1, 0, 50)
        val w = normalWorld.with { it.copy(troops = listOf(inf, veh), timers = emptyList(), limits = it.limits.copy(hospitalCapacity = 300)) }
        TestApp.start(w.state, w::answer)
        TestApp.open { HospitalDialog(it) }
        val healed = w.with { it.copy(serverTime = it.serverTime + 1000, troops = listOf(inf.copy(home = 100, wounded = 0), veh)) }
        TestApp.game.client.store.update { healed.state }
        TestApp.settle()
        TestApp.tap("# heilen")
        assertEquals("""[POST /api/heal {"units":[{"type":"VEHICLE","tier":1,"count":50}]}]""", TestApp.sent.toString())
    }

    @Test
    fun tagIsVisible() {
        val w = normalWorld.with { it.copy(alliance = it.alliance!!.copy(tag = "SKY")) }
        TestApp.start(w.state, w::answer)
        assertEquals("[SKY] Falken", TestApp.open { AllianceDialog(it, "overview") }.titleLabel.drawnText())
    }

    /** The server does not report plain production, so the app asks again when its numbers are older than a minute. */
    @Test
    fun oldNumbersAreLoadedAgain() {
        fun world(at: Long, amount: Long) = normalWorld.with { p -> p.copy(serverTime = at, timers = emptyList(), resources = Resource.entries.map { ResourceDto(it, amount, 10_000_000, 0, 5_000_000) }) }
        val old = world(now - 90_000, 1_000)
        val new = world(now, 9_000_000)
        var asked = 0
        TestApp.start(old.state) { s -> if (s.path == "/api/state") ApiJson.encodeToString(PlayerState.serializer(), new.player).also { asked++ } else old.answer(s) }
        TestApp.open { BuildingDialog(it, Plot.KASERNE) }
        assertTrue("Nicht genug Ressourcen." in dialogTexts())
        // The app waits a moment before it asks, so that several reasons cause only one request.
        fun play(ms: Long) = repeat((ms / 50).toInt()) { TestApp.game.shownScreen.render(0.05f); Thread.sleep(50); TestApp.settle() }
        play(600)
        assertTrue("Nicht genug Ressourcen." !in dialogTexts(), "${dialogTexts()}")
        play(600)
        assertEquals(1, asked, "mit frischen Zahlen fragt sie nicht weiter")
    }

    @Test
    fun gathererOfWeakPlayerIsNotOffered() {
        val w = normalWorld
        val objs = w.state.map.objects.values.map { if (it.id == 3L) it.copy(occupiedByMarchId = 900) else if (it.id == 5L) it.copy(hq = 3) else it }
        val m = MarchDto(900, ENEMY, MarchKind.GATHER, MarchState.GATHERING, 45, 41, 43, 41, 0, 0, 10, playerName = "Kim", allianceId = 6)
        TestApp.start(w.state.copy(map = w.state.map.copy(objects = objs.associateBy { it.id }, marches = mapOf(900L to m))), w::answer)
        TestApp.open { TileInfoDialog(it, FIELD.first, FIELD.second) }
        assertTrue(RULES.levelGapBlocks(10, 3))
        assertTrue("Sammelmarsch angreifen" !in dialogTexts(), "${dialogTexts()}")
    }

    @Test
    fun longTrainingAndHealingAskFirst() {
        val w = hugeWorld.with { p -> p.copy(timers = emptyList()) }
        TestApp.start(w.state, w::answer)
        TestApp.open { TrainDialog(it, BuildingType.BARRACKS) }
        TestApp.tap("Maximum")
        TestApp.tap("# ausbilden")
        assertEquals("ConfirmDialog", TestApp.dialog!!::class.simpleName, "${TestApp.sent}")
        TestApp.tap("Ja")
        assertEquals(1, TestApp.sent.size)
        TestApp.start(w.state, w::answer)
        TestApp.open { HospitalDialog(it) }
        TestApp.tap("24M heilen")
        assertEquals("ConfirmDialog", TestApp.dialog!!::class.simpleName, "${TestApp.sent}")
    }

    @Test
    fun longResearchAsksFirst() {
        // Level 11 of a technology, far longer than one hour.
        val w = hugeWorld.with { p -> p.copy(timers = emptyList(), research = Tech.entries.map { ResearchDto(it, 30) }) }
        TestApp.start(w.state, w::answer)
        TestApp.open { ResearchDialog(it) }
        val time = dialogTexts().first { "\u00A0h\u00A0" in it }
        TestApp.tapButton("Ackerbau")
        assertEquals("ConfirmDialog", TestApp.dialog!!::class.simpleName, "Dauer $time, gesendet ohne Rückfrage: ${TestApp.sent}")
    }

    @Test
    fun rallyWaitFromChangedBalance() {
        val b = RULES.balance.copy(rally = RULES.balance.rally.copy(waitMinutes = listOf(10)))
        TestApp.start(normalWorld.state.copy(balance = b, rules = Rules(b)), normalWorld::answer)
        TestApp.open { MarchDialog(it, MarchMode.RallyCreate, NEST.first, NEST.second) }
        TestApp.tap("Maximum")
        TestApp.tap("10 min")
        TestApp.tap("Starten")
        assertTrue("\"waitMinutes\":10" in TestApp.sent.toString(), "${TestApp.sent}")
    }

    @Test
    fun labTextNamesTheRealReason() {
        // Full stock, but every technology needs a better laboratory.
        val w = normalWorld.with { p -> p.copy(timers = emptyList(), buildings = p.buildings.map { if (it.type == BuildingType.LAB) it.copy(level = 1) else it }, research = Tech.entries.map { ResearchDto(it, 1) }) }
        TestApp.start(w.state, w::answer)
        TestApp.open { MoreDialog(it) }
        assertTrue("Es fehlen Ressourcen" !in dialogTexts(), "Bestand ${w.player.resources.map { it.amount }}: ${dialogTexts()}")
    }

    @Test
    fun promotedOfficerSeesRequests() {
        val member = normalWorld.with { it.copy(alliance = it.alliance!!.copy(rank = AllianceRank.MEMBER)) }
        TestApp.start(member.state, member::answer)
        TestApp.open { AllianceDialog(it, "overview") }
        // Order of the server: alliance_changed at once, the new state 250 ms later.
        TestApp.game.client.store.update { it.copy(allianceVersion = it.allianceVersion + 1) }
        TestApp.settle()
        TestApp.game.client.store.update { it.copy(player = it.player!!.copy(serverTime = it.player!!.serverTime + 1, alliance = it.player!!.alliance!!.copy(rank = AllianceRank.OFFICER))) }
        TestApp.settle()
        TestApp.tap("Anfragen (1)")
        assertTrue("Keine offenen Anfragen." !in dialogTexts(), "${dialogTexts()}")
    }

    @Test
    fun serverTooOldLeavesAWayOut() {
        TestApp.start(normalWorld.state.copy(serverOutdated = true), normalWorld::answer)
        TestApp.game.shownScreen.render(0.1f)
        val texts = dialogTexts()
        com.badlogic.gdx.Gdx.input.inputProcessor?.keyDown(com.badlogic.gdx.Input.Keys.BACK)
        val still = TestApp.dialog!!::class.simpleName
        assertEquals("UpdateDialog", still)
        assertTrue("Abmelden" in texts, "$texts")
        TestApp.tap("Abmelden")
        assertTrue(UpdateDialog.needed(TestApp.game.client.state).not(), "sonst käme der Dialog auch bei der Anmeldung an einem anderen Server")
        assertTrue(TestApp.game.client.state.loggedIn.not())
    }

    @Test
    fun secondAccountSeesItsOwnBase() {
        val w = normalWorld
        TestApp.start(w.state, w::answer)
        TestApp.showMap()
        val cam = TestApp.game.mapScreen().camera.position.cpy()
        TestApp.game.client.store.update { GameState() }
        TestApp.showBase()
        TestApp.game.client.store.update { w.with { it.copy(playerId = 77, base = Pos(5, 6)) }.state }
        TestApp.showMap()
        assertTrue(cam != TestApp.game.mapScreen().camera.position, "Kamera bleibt bei $cam")
    }

    @Test
    fun attackOnGatheringMarchIsNoBaseAlarm() {
        fun look() = TestApp.game.shownScreen.let { s -> s::class.java.getDeclaredField("current").apply { isAccessible = true }.get(s) as BaseLook }
        val w = normalWorld.with { it.copy(incoming = listOf(IncomingDto(91, "Kim", MarchKind.ATTACK, now + 600_000, field = Pos(12, 34))), emergencyRecallAt = null) }
        TestApp.start(w.state.copy(notices = emptyList()), w::answer)
        TestApp.game.shownScreen.render(0.1f)
        val banner = TestApp.stage.root.texts().map { it.shown() }.filter { "Achtung" in it }
        assertTrue(banner.single().startsWith("Achtung: Angriff auf deinen Sammelmarsch (12, 34) von Kim"), "$banner")
        assertTrue(look().alarm.not(), "$banner")
        val base = normalWorld.with { it.copy(incoming = listOf(IncomingDto(91, "Kim", MarchKind.ATTACK, now + 600_000)), emergencyRecallAt = null) }
        TestApp.start(base.state.copy(notices = emptyList()), base::answer)
        TestApp.game.shownScreen.render(0.1f)
        assertTrue(look().alarm, "bei der Basis weiter Alarm")
    }

    @Test
    fun shieldThatDoesNothingIsAnnounced() {
        val w = normalWorld.with { it.copy(protectionUntil = now + 5 * 24 * 3_600_000L) }
        TestApp.start(w.state, w::answer)
        TestApp.open { ShieldDialog(it) }
        TestApp.tap("Benutzen", near = "Friedensschild 8 h")
        assertTrue(dialogTexts().any { "wäre verloren" in it }, "${dialogTexts()}")
        TestApp.tap("Nein")
        // A shield that ends later than the protection asks as always.
        TestApp.tap("Benutzen", near = "Friedensschild 7 Tage")
        assertTrue(dialogTexts().none { "wäre verloren" in it }, "${dialogTexts()}")
    }

    @Test
    fun disbandingWarnsLikeLeaving() {
        val w = normalWorld.with { it.copy(alliance = it.alliance!!.copy(rank = AllianceRank.LEADER)) }
        val alone = w.answer(Sent("GET", "/api/alliances/5", ""))!!
        assertTrue("12 Stunden" in bayern.kickner.ruinborn.client.ui.tr("alliance.disbandConfirm", 12) && alone.isNotEmpty())
    }

    @Test
    fun effectsOfTheAllianceComeFromTheBalance() {
        val b = RULES.balance.let { b ->
            val tech = b.allianceTech.categories + (AllianceTech.GATHER to b.allianceTech.categories.getValue(AllianceTech.GATHER).copy(bonusPerLevel = mapOf(BonusKind.GATHER_SPEED to 0.1)))
            b.copy(allianceTech = b.allianceTech.copy(categories = tech))
        }
        TestApp.start(normalWorld.state.copy(balance = b, rules = Rules(b)), normalWorld::answer)
        TestApp.open { AllianceDialog(it, "progress") }
        assertTrue(dialogTexts().any { "+10\u00A0%" in it || "+10 %" in it }, "${dialogTexts()}")
    }

    @Test
    fun aFinishedCategoryStillTakesDonations() {
        val w = normalWorld.with { it.copy(donationsLeft = 5, resources = Resource.entries.map { r -> ResourceDto(r, 9_000_000, 10_000_000, 0, 0) }) }
        val detail = ApiJson.decodeFromString(AllianceDetailDto.serializer(), w.answer(Sent("GET", "/api/alliances/5", ""))!!)
        val done = detail.copy(tech = AllianceTech.entries.map { AllianceTechDto(it, 5, 0, 0) })
        TestApp.start(w.state) { s -> if (s.path == "/api/alliances/5") ApiJson.encodeToString(AllianceDetailDto.serializer(), done) else w.answer(s) }
        TestApp.open { AllianceDialog(it, "progress") }
        TestApp.tap("Spenden")
        assertEquals("""[POST /api/alliance/donate {"tech":"MEMBERS"}]""", TestApp.sent.toString())
    }

    @Test
    fun theFieldShowsTheOwnGatherRate() {
        val w = normalWorld.with { p -> p.copy(research = Tech.entries.map { ResearchDto(it, if (it == Tech.GATHERING) 10 else 0) }, allianceBonuses = emptyMap()) }
        val o = w.state.map.objects.values.first { it.x to it.y == FIELD }
        TestApp.start(w.state, w::answer)
        TestApp.open { TileInfoDialog(it, FIELD.first, FIELD.second) }
        val rate = bayern.kickner.ruinborn.client.ui.Fmt.num(RULES.gatherRatePerHour(o.level, o.resType!!, 0.5).toLong())
        assertTrue(dialogTexts().any { rate in it }, "$rate in ${dialogTexts()}")
    }

    @Test
    fun countdownsAreReadableInEveryLanguage() {
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            assertEquals("1:02:03", bayern.kickner.ruinborn.client.ui.Fmt.countdown(3_723_000))
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test
    fun theAllianceButtonCountsRalliesAndRequests() {
        val quiet = normalWorld.with { it.copy(openAllianceHelps = 0, openGifts = 0) }
        assertEquals("overview", quiet.player.allianceTab())
        assertEquals("rallies", quiet.with { it.copy(openRallies = 1, openRequests = 1, openGifts = 1) }.player.allianceTab(), "der Sammelangriff wartet nicht lange")
        assertEquals("requests", quiet.with { it.copy(openRequests = 1, openGifts = 1) }.player.allianceTab())
        val w = quiet.with { it.copy(openRallies = 2, openRequests = 3) }
        TestApp.start(w.state, w::answer)
        assertTrue(TestApp.stage.root.texts().any { it.shown() == "5" }, "Zahl an „Allianz“")
    }

    @Test
    fun loadedMessagesStayAndGapsDoNot() {
        fun msg(id: Long) = ChatMessageDto(id, "world", 1, "Kim", text = "t$id", createdAt = id)
        val loaded = (1L..350L).map(::msg)
        assertEquals(350, mergeChat(loaded, listOf(msg(351))).size, "nachgeladene Nachrichten bleiben")
        assertEquals(200, mergeChat((1L..200L).map(::msg), listOf(msg(201))).size)
        // Fifty new ones that do not reach back to the known ones: the older ones have to be loaded again from there.
        assertEquals((400L..449L).toList(), latestChat(loaded, (400L..449L).map(::msg)).map { it.id })
        assertEquals((21L..370L).toList(), latestChat(loaded, (321L..370L).map(::msg)).map { it.id }, "ohne Lücke, so viele wie bisher")
        assertEquals((2L..350L).toList() + 360L, latestChat(loaded, listOf(msg(360))).map { it.id }, "weniger als eine Seite: dazwischen fehlt nichts")
    }
}
