package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.FakeServer
import bayern.kickner.ruinborn.client.SIEGE
import bayern.kickner.ruinborn.client.dialog.FindsDialog
import bayern.kickner.ruinborn.client.dialog.GuideDialog
import bayern.kickner.ruinborn.client.dialog.HqGiftDialog
import bayern.kickner.ruinborn.client.dialog.ProfileDialog
import bayern.kickner.ruinborn.client.dialog.RankingsDialog
import bayern.kickner.ruinborn.client.dialog.SiegeDialog
import bayern.kickner.ruinborn.client.dialog.SiegeHelpDialog
import bayern.kickner.ruinborn.client.dialog.SiegePauseDialog
import bayern.kickner.ruinborn.client.hold
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.screen.BaseScreen
import bayern.kickner.ruinborn.client.screen.SiegeScreen
import bayern.kickner.ruinborn.client.siege.SavedRun
import bayern.kickner.ruinborn.client.siegeSession
import bayern.kickner.ruinborn.client.ui.Unlock
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.unlocksAt
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.PlayerProfileDto
import bayern.kickner.ruinborn.shared.dto.RankingDto
import bayern.kickner.ruinborn.shared.dto.RankingEntryDto
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeStep
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ways into the minigame, and everything around it. */
class SiegeDialogTest {
    private val server = FakeServer()
    /** With ordinary spaces instead of those that keep a number and its unit together. */
    private fun texts() = TestApp.dialog!!.texts().map { it.shown().replace('\u00A0', ' ') }

    private fun start(siege: SiegeDto = SiegeDto(record = 23, recordHq = 9, kills = 1_234, rules = SIEGE_TEST_RULES)) {
        normalWorld.withSiege(siege).startSiegeWorld()
        siegeDesk.useServer(server)
    }

    private fun answerStart(config: SiegeConfig = SiegeConfig(3, 10, seeds = listOf(4))) {
        server.starts.last().second(ApiResult.Ok(SiegeRunDto(5, SIEGE_TEST_RULES, config)))
        TestApp.settle()
    }

    /** A run up to wave 3 that was left. */
    private fun leftRun(rules: String = SIEGE_TEST_RULES): SavedRun {
        siegeSession(siegeDesk.store, id = 5).hold(3).leave()
        val saved = siegeDesk.store.run(SiegeMode.ENDLESS)!!.copy(rules = rules)
        siegeDesk.store.save(SiegeMode.ENDLESS, saved)
        return saved
    }

    // ---------------------------------------------------------------- The button

    @Test
    fun theBarLeadsThere() {
        start()
        TestApp.tap("Säuberung")
        assertIs<SiegeDialog>(TestApp.dialog)
        TestApp.showMap()
        TestApp.tap("Säuberung")
        assertIs<SiegeDialog>(TestApp.dialog)
    }

    @Test
    fun aServerWithoutItShowsNoButton() {
        TestApp.start(normalWorld.state, normalWorld::answer)
        assertFalse("Säuberung" in TestApp.stage.root.texts().map { it.shown() })
        assertNull(TestApp.game.siegeDesk)
    }

    // ---------------------------------------------------------------- The window

    @Test
    fun itShowsWhatThePlayerHas() {
        start()
        TestApp.tap("Säuberung")
        assertTrue(texts().containsAll(listOf("Dein Rekord: 23 Wellen mit HQ 9", "Deine Türme mit HQ 10", "ab HQ 12", "ab HQ 60", "Ab Welle 1", "Ab Welle 11, halber Rekord", "Funde", "So geht’s")), "${texts()}")
        val rung = SiegeLadder(SIEGE).at(10)
        assertContains(texts(), "${rung.plots} Bauplätze")
        rung.maxLevel.values.distinct().forEach { assertContains(texts(), "bis Stufe $it") }
        assertFalse("Weiterspielen" in texts())
        start(SiegeDto(rules = SIEGE_TEST_RULES))
        TestApp.tap("Säuberung")
        assertContains(texts(), "Wie viele Wellen hältst du?")
        assertFalse(texts().any { it.startsWith("Ab Welle") }, "ohne Rekord gibt es nichts zu wählen")
    }

    @Test
    fun aNewRun() {
        start()
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        assertEquals(SiegeStartRequest(), server.starts.single().first)
        assertContains(texts(), "Dein Lauf wird geladen …")
        TestApp.tap("Dein Lauf wird geladen …")
        assertEquals(1, server.starts.size, "nicht zweimal")
        answerStart()
        assertIs<SiegeScreen>(TestApp.game.shownScreen)
        assertEquals(5, siegeDesk.store.run(SiegeMode.ENDLESS)?.id)
        assertEquals(23, siegeDesk.store.run(SiegeMode.ENDLESS)?.recordBefore)
    }

    @Test
    fun aLateStart() {
        start()
        TestApp.tap("Säuberung")
        TestApp.tap("Ab Welle 11, halber Rekord")
        TestApp.tap("Neuer Lauf")
        assertEquals(SiegeStartRequest(later = true), server.starts.single().first)
    }

    @Test
    fun goingOnWithARun() {
        start()
        val saved = leftRun()
        TestApp.tap("Säuberung")
        assertContains(texts(), "Welle 3, begonnen mit HQ 100")
        TestApp.tap("Weiterspielen")
        val screen = assertIs<SiegeScreen>(TestApp.game.shownScreen)
        assertIs<SiegePauseDialog>(TestApp.dialog)
        assertTrue(screen.isLoaded)
        screen.render(0.03f)
        assertEquals(saved.until, siegeDesk.reporter.session?.run?.step)
        assertEquals(emptyList(), server.starts)
    }

    @Test
    fun aNewRunAsksBeforeItEndsTheOldOne() {
        start()
        leftRun()
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        assertTrue(texts().any { it.startsWith("Dein angefangener Lauf endet damit.") }, "${texts()}")
        TestApp.tap("Nein")
        assertIs<SiegeDialog>(TestApp.dialog)
        assertEquals(emptyList(), server.reports)
        TestApp.tap("Neuer Lauf")
        TestApp.tap("Ja")
        // First the old one is reported, then the new one starts.
        assertEquals(3, server.last.request.held)
        assertEquals(emptyList(), server.starts)
        server.last.answer(FakeServer.ok(3))
        TestApp.settle()
        answerStart()
        assertIs<SiegeScreen>(TestApp.game.shownScreen)
    }

    /** Closed while the answer is on its way: the player has gone somewhere else, and the run waits for him. */
    @Test
    fun aLateAnswerOpensNoField() {
        start()
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        TestApp.dialog!!.close()
        answerStart()
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        TestApp.tap("Säuberung")
        TestApp.tap("Weiterspielen")
        assertIs<SiegeScreen>(TestApp.game.shownScreen)
        assertEquals(5, siegeDesk.reporter.session?.id)
    }

    /** Without a connection nothing is lost and the window says what it waits for. */
    @Test
    fun withoutAConnectionTheWindowStays() {
        start()
        leftRun()
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        TestApp.tap("Ja")
        server.last.answer(FakeServer.OFFLINE)
        TestApp.settle()
        assertIs<SiegeDialog>(TestApp.dialog)
        assertTrue(texts().any { it.startsWith("Dein letzter Lauf ist noch nicht gemeldet") }, "${texts()}")
        assertNotNull(siegeDesk.store.run(SiegeMode.ENDLESS))
        TestApp.tap("Weiterspielen")
        assertIs<SiegeScreen>(TestApp.game.shownScreen)

        start()
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        server.starts.last().second(FakeServer.OFFLINE)
        TestApp.settle()
        assertContains(texts(), "Keine Verbindung zum Server.")
        TestApp.tap("Neuer Lauf")
        assertEquals(2, server.starts.size, "noch ein Versuch")
    }

    @Test
    fun aRunWithOldRulesIsOver() {
        start()
        leftRun(rules = "3-alt")
        TestApp.tap("Säuberung")
        assertTrue(texts().any { it.startsWith("Die Regeln haben sich geändert") }, "${texts()}")
        assertFalse("Weiterspielen" in texts())
    }

    /** Broken, although the rules are the same. */
    @Test
    fun aRunThatCannotBeContinuedSaysSo() {
        start()
        val saved = leftRun()
        siegeDesk.store.save(SiegeMode.ENDLESS, saved.copy(moves = saved.moves + " 9s99"))
        TestApp.tap("Säuberung")
        TestApp.tap("Weiterspielen")
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        assertTrue(texts().any { it.startsWith("Die Regeln haben sich geändert") }, "${texts()}")
        assertFalse("Weiterspielen" in texts())
    }

    @Test
    fun theHelpComesOnceByItself() {
        start()
        TestApp.game.settings.siegeHelpSeen = false
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        assertIs<SiegeHelpDialog>(TestApp.dialog)
        assertEquals(emptyList(), server.starts)
        assertTrue(texts().any { "Du hast 3 Granaten" in it && "höchstens 5" in it }, "${texts()}")
        TestApp.tap("Verstanden")
        assertEquals(1, server.starts.size)
        start()
        assertTrue(TestApp.game.settings.siegeHelpSeen)
        TestApp.tap("Säuberung")
        TestApp.tap("Neuer Lauf")
        assertEquals(2, server.starts.size)
        start()
        TestApp.tap("Säuberung")
        TestApp.tap("So geht’s")
        assertIs<SiegeHelpDialog>(TestApp.dialog)
    }

    // ---------------------------------------------------------------- Finds

    @Test
    fun allFindsAreThere() {
        start(SiegeDto(record = 7, kills = 1_234, found = setOf(SiegeFind.MIX), rules = SIEGE_TEST_RULES))
        TestApp.tap("Säuberung")
        assertContains(texts(), "22 von 29 entdeckt")
        TestApp.tap("Funde")
        assertIs<FindsDialog>(TestApp.dialog)
        assertEquals(29, SiegeFind.entries.size)
        val open = SiegeFind.entries.filter { SIEGE.finds.getValue(it).task == null || it == SiegeFind.MIX }
        assertTrue(texts().containsAll(open.map { it.label() }), "${open.map { it.label() } - texts().toSet()}")
        assertEquals(7, texts().count { it == "Noch nicht entdeckt" })
        assertFalse("Kettenreaktion" in texts(), "der Name bleibt eine Überraschung")
        assertTrue(texts().containsAll(listOf("Aufgabe: Halte 10 Wellen in einem Lauf. Bisher 7.", "Aufgabe: Besiege insgesamt 3.000 Zombies. Bisher 1.234.", "Aufgabe: Halte 10 Wellen mit höchstens 5 Türmen.", "Aufgabe: Wehre einen Zombieangriff ab.")), "${texts().filter { it.startsWith("Aufgabe") }}")
        // Numbers in the texts come from the balance.
        assertTrue(texts().containsAll(listOf("Alle Türme machen 15 % mehr Schaden.", "Stacheldraht macht 4-mal so viel Schaden.", "Jeder 4. Schuss der Scharfschützen trifft 3-fach.", "6 % mehr Schaden für jede verschiedene Turmart.")), "${texts()}")
    }

    // ---------------------------------------------------------------- Around it

    /** Every HQ level brings something for the minigame. A new tower is an unlock like all others, the rest is one line. */
    @Test
    fun theGiftOfALevelNamesIt() {
        start()
        val towers = SiegeTower.entries.filter { SIEGE.towers.getValue(it).unlockHq > 1 }.associateBy { SIEGE.towers.getValue(it).unlockHq }
        assertEquals(towers, (1..100).associateWith { hq -> RULES.unlocksAt(hq).filterIsInstance<Unlock.SiegeTower>().singleOrNull()?.tower }.filterValues { it != null })
        TestApp.open { HqGiftDialog(it, listOf(12), preview = true) }
        assertContains(texts(), "Neu: Flammenwerfer (Zombie-Säuberung)")
        assertFalse(texts().any { it.startsWith("Zombie-Säuberung:") }, "nicht beides: ${texts()}")
        TestApp.dialog!!.close()
        TestApp.open { HqGiftDialog(it, listOf(7, 8), preview = true) }
        listOf(7, 8).forEach { hq ->
            val step = SiegeLadder(SIEGE).at(hq).step
            assertContains(texts(), if (step is SiegeStep.HigherLevel) "Zombie-Säuberung: ${step.tower.label()} bis Stufe ${step.level}" else "Zombie-Säuberung: Ein Bauplatz mehr")
        }
        TestApp.dialog!!.close()
        TestApp.open { GuideDialog(it, "levels") }
        assertTrue(texts().any { "Raketenwerfer (Zombie-Säuberung)" in it }, "${texts()}")
        assertFalse(texts().any { "Bauplatz mehr" in it || it.startsWith("Zombie-Säuberung") }, "sonst wäre die Liste endlos")
    }

    @Test
    fun theGuideExplainsIt() {
        start()
        TestApp.open { GuideDialog(it) }
        assertContains(texts(), "Zombie-Säuberung")
        assertTrue(texts().any { "Minispiel" in it && "Mehr" !in it }, "der Knopf ist unten in der Leiste: ${texts()}")
    }

    @Test
    fun theRankingShowsTheHqOfTheRecord() {
        val w = normalWorld.withSiege()
        val asked = mutableListOf<String>()
        TestApp.start(w.state) { s ->
            val kind = s.path.substringAfter("/api/rankings/", "")
            if (kind.isEmpty()) return@start w.answer(s)
            asked += kind
            ApiJson.encodeToString(RankingDto.serializer(), RankingDto(kind, listOf(RankingEntryDto(1, ENEMY, "Lena", 41, "RAT", hq = 30)), RankingEntryDto(4, ME, "max", 23, hq = 9)))
        }
        TestApp.open { RankingsDialog(it) }
        TestApp.tap("Zombie-Säuberung")
        assertEquals(listOf("player-power", "siege"), asked)
        assertTrue(texts().containsAll(listOf("[RAT] Lena", "41", "HQ 30", "Dein Platz: 4 (23)")), "${texts()}")
        assertFalse("Diese Woche" in texts())
    }

    @Test
    fun theProfileShowsTheRecord() {
        val w = normalWorld.withSiege()
        fun open(record: Int) {
            TestApp.start(w.state) { s ->
                w.answer(s)?.let { text -> if (s.path != "/api/players/$ENEMY") text else ApiJson.encodeToString(PlayerProfileDto.serializer(), ApiJson.decodeFromString(PlayerProfileDto.serializer(), text).copy(siegeRecord = record, siegeHq = 12)) }
            }
            TestApp.open { ProfileDialog(it, ENEMY) }
        }
        open(17)
        assertContains(texts(), "Zombie-Säuberung: 17 Wellen mit HQ 12")
        open(0)
        assertFalse(texts().any { it.startsWith("Zombie-Säuberung") })
    }
}
