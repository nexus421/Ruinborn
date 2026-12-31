package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.FakeServer
import bayern.kickner.ruinborn.client.SIEGE
import bayern.kickner.ruinborn.client.dialog.BuildDialog
import bayern.kickner.ruinborn.client.dialog.FindDialog
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.GateDialog
import bayern.kickner.ruinborn.client.dialog.SiegeEndDialog
import bayern.kickner.ruinborn.client.dialog.SiegeHelpDialog
import bayern.kickner.ruinborn.client.dialog.SiegePauseDialog
import bayern.kickner.ruinborn.client.dialog.TowerDialog
import bayern.kickner.ruinborn.client.hold
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.playUntil
import bayern.kickner.ruinborn.client.screen.BaseScreen
import bayern.kickner.ruinborn.client.screen.SiegeScreen
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.siege.hint
import bayern.kickner.ruinborn.client.siege.title
import bayern.kickner.ruinborn.shared.dto.IncomingDto
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import kotlin.reflect.KClass
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The field of the minigame and its windows, played like on a phone (E-151). */
class SiegeScreenTest {
    private val server = FakeServer()

    @BeforeTest
    fun start() = normalWorld.withSiege().startSiegeWorld()

    private fun field(hq: Int = 10, start: Int = 0, seeds: List<Int> = listOf(11), recordBefore: Int = 0) = SiegeField.of(hq, start, seeds, server = server, recordBefore = recordBefore)

    /** More scrap than a run could have at this point. */
    private fun SiegeRun.rich(scrap: Double = 1e6) = SiegeRun::class.java.getDeclaredField("scrap").apply { isAccessible = true }.setDouble(this, scrap)
    private fun button(text: String) = TestApp.dialog!!.all().filterIsInstance<TextButton>().first { b -> b.texts().any { it.shown() == text } }
    private fun SiegeField.opened(c: KClass<out GameDialog>) = assertEquals<KClass<*>?>(c, TestApp.dialog?.let { it::class })
    private fun SiegeField.kind() = (TestApp.dialog as? BuildDialog)?.selection?.kind

    // ---------------------------------------------------------------- Windows of the field

    @Test
    fun aTapOpensWhatIsThere() {
        val f = field()
        // Two that no window covers.
        val (a, b) = f.run.plots.sortedBy { it.y }
        f.tap(a)
        f.opened(BuildDialog::class)
        // The windows leave the field usable: another tap goes there at once.
        f.tap(b)
        f.opened(BuildDialog::class)
        assertEquals(b, (TestApp.dialog as BuildDialog).selection.plot)
        assertEquals(1, TestApp.game.openDialogs.size)
        assertTrue(f.run.act(SiegeMove.Build(a.index, SiegeTower.MG)))
        f.tap(a)
        f.opened(TowerDialog::class)
        f.back()
        f.tapWall()
        f.opened(GateDialog::class)
        assertFalse(f.session.paused, "das Feld läuft dabei weiter")
        // Beside everything it closes.
        val road = f.run.map.lanes.first().tiles.first { t -> t.y in 1..6 && f.run.plots.all { kotlin.math.abs(it.x - t.x) + kotlin.math.abs(it.y - t.y) > 1 } }
        f.tap(road.x.toFloat(), road.y.toFloat())
        assertNull(TestApp.dialog)
    }

    /** A window must not hide the plot it is about. */
    @Test
    fun theFieldMovesUpIfAWindowCoversThePlot() {
        val f = field()
        val low = f.run.plots.maxBy { it.y }
        val before = f.screen.placeOf(low.x.toFloat(), low.y.toFloat()).y
        f.tap(low)
        f.frames(60)
        val after = f.screen.placeOf(low.x.toFloat(), low.y.toFloat()).y
        assertTrue(after > before && after > TestApp.dialog!!.height, "$before → $after über ${TestApp.dialog!!.height}")
        f.back()
        f.frames(60)
        assertEquals(before, f.screen.placeOf(low.x.toFloat(), low.y.toFloat()).y, 1f)
    }

    @Test
    fun buildingShowsWhatThereIsAndWhatItIsGoodFor() {
        val f = field(hq = 10)
        f.tap(f.run.plots.first())
        SiegeTower.entries.forEach { assertContains(f.texts(), bayern.kickner.ruinborn.client.ui.Texts.enum(it)) }
        assertContains(f.texts(), "ab HQ 12")
        assertContains(f.texts(), "ab HQ 60")
        assertTrue(f.texts().containsAll(listOf("Stark gegen", "Beißer", "Albträume", "Schwach gegen", "Gepanzerte", "Schläger")), "${f.texts()}")
        f.press("Stacheldraht")
        assertEquals(SiegeTower.WIRE, f.kind())
        assertTrue(f.texts().any { it.startsWith("Liegt quer über der Straße") })
        assertFalse("Stark gegen" in f.texts())
        // Locked ones cannot be chosen.
        f.press("Raketenwerfer")
        assertEquals(SiegeTower.WIRE, f.kind())
        f.press("Bauen für 50 Schrott")
        assertEquals(SiegeTower.WIRE, f.run.plots.first().tower?.kind)
        assertNull(TestApp.dialog)
        // The next window begins with what was built last.
        f.tap(f.run.plots[1])
        assertEquals(SiegeTower.WIRE, f.kind())
    }

    @Test
    fun theButtonWaitsForTheScrap() {
        val f = field()
        f.run.rich(10.0)
        f.tap(f.run.plots.first())
        assertTrue(button("Bauen für 60 Schrott").isDisabled)
        f.press("Bauen für 60 Schrott")
        assertNull(f.run.plots.first().tower)
        f.run.rich(61.0)
        f.frames(2)
        assertFalse(button("Bauen für 60 Schrott").isDisabled, "von selbst")
        f.press("Bauen für 60 Schrott")
        assertNotNull(f.run.plots.first().tower)
    }

    @Test
    fun upgradingShowsNowAndThen() {
        val f = field(hq = 10)
        f.run.rich()
        val p = f.run.plots.first()
        f.run.act(SiegeMove.Build(p.index, SiegeTower.MG))
        f.run.rich(100.0)
        f.tap(p)
        val max = f.run.maxLevel.getValue(SiegeTower.MG)
        val level = p.tower!!.level
        assertContains(f.texts(), "Stufe $level von $max")
        assertContains(f.texts(), "Schaden je Sekunde")
        assertTrue(f.texts().any { it.startsWith("» ") }, "${f.texts()}")
        assertContains(f.texts(), "2 Stufen für 90", "so viele, wie der Schrott reicht")
        f.press("Ausbauen für 45")
        assertEquals(level + 1, p.tower!!.level)
        f.opened(TowerDialog::class)
        assertContains(f.texts(), "Stufe ${level + 1} von $max")
        assertFalse(f.texts().any { it.contains("Stufen für") }, "für zwei reicht es nicht mehr")
        f.run.rich(44.0)
        f.frames(2)
        assertTrue(button("Ausbauen für 45").isDisabled)
        f.run.rich()
        f.frames(2)
        f.press("${max - level - 1} Stufen für ${45 * (max - level - 1)}")
        assertEquals(max, p.tower!!.level)
        val next = (11..100).first { SiegeRun(SIEGE, f.run.config.copy(hq = it)).maxLevel.getValue(SiegeTower.MG) > max }
        assertContains(f.texts(), "Höchststufe für HQ 10. Mit HQ $next geht es weiter.")
        f.press("Abreißen, bringt ${f.run.sellValue(p.tower!!)}")
        assertNull(p.tower)
        assertNull(TestApp.dialog)
    }

    @Test
    fun theGateCanBeMended() {
        val f = field()
        f.tapWall()
        assertContains(f.texts(), "Lebenspunkte: 20 von 20")
        assertContains(f.texts(), "Das Tor ist heil.")
        assertTrue(f.texts().any { "Schlurfer und Beißer 1" in it && "Boss 10" in it }, "${f.texts()}")
        SiegeRun::class.java.getDeclaredField("lives").apply { isAccessible = true }.setInt(f.run, 18)
        f.run.rich()
        f.frames(2)
        f.press("Tor flicken: +1 für 60 Schrott")
        assertEquals(19, f.run.lives)
        assertContains(f.texts(), "Lebenspunkte: 19 von 20")
    }

    // ---------------------------------------------------------------- Bars

    @Test
    fun theBarsShowTheRun() {
        val f = field()
        assertTrue(f.onScreen().containsAll(listOf("Welle", "1", "Lebenspunkte", "20", "Schrott", "Welle 1 starten", "Bau erst in Ruhe", "Granate", "noch 3", "1×", "Pause")), "${f.onScreen()}")
        f.press("Welle 1 starten")
        assertEquals(1, f.run.wave)
        val info = f.run.waveInfo(1)
        assertEquals(bayern.kickner.ruinborn.shared.siege.WaveKind.VANGUARD, info.kind)
        assertContains(f.onScreen(), "Welle 1: Vorhut")
        assertContains(f.onScreen(), "Dagegen hilft: Mörser")
        f.session.playUntil { run.canCall }
        f.frames()
        assertTrue(f.onScreen().any { pattern("Jetzt rufen +#").matches(it) }, "${f.onScreen()}")
        // The announcement goes by itself.
        f.frames(200)
        assertFalse(f.onScreen().any { it.startsWith("Welle 1: ") })
    }

    /** The longest description of a wave has to fit on the button for it. */
    @Test
    fun theNextWaveFitsOnItsButton() {
        val f = field()
        val label = SiegeScreen::class.java.getDeclaredField("callText").apply { isAccessible = true }.get(f.screen) as com.badlogic.gdx.scenes.scene2d.ui.Label
        val waves = bayern.kickner.ruinborn.shared.siege.SiegeWaves(SIEGE)
        val hints = (1..60).flatMap { w -> (1..12).map { seed -> waves.wave(seed * 31, w, (w - 1) % 10 + 1, null) } }.map { it.title() to it.hint(SIEGE) }.toSet()
        assertTrue(hints.size > 14, "$hints")
        hints.flatMap { (title, hint) -> listOf(bayern.kickner.ruinborn.client.ui.tr("siege.next.after", hint), "$title: $hint") }.forEach { text ->
            label.setText(text)
            label.invalidate()
            assertTrue(label.prefHeight <= label.height + 1f, "„$text“ braucht ${label.prefHeight} von ${label.height}")
        }
    }

    /** Against somebody nothing at hand is strong against there is no third line. */
    @Test
    fun theAnnouncementOnlyHelpsIfItCan() {
        val f = field(hq = 1)
        f.press("Welle 1 starten")
        f.frames(3)
        assertContains(f.onScreen(), "Welle 1: Vorhut")
        assertFalse(f.onScreen().any { it.startsWith("Dagegen hilft") })
    }

    @Test
    fun theSpeedGoesUpToWhatTheServerBelieves() {
        val f = field()
        f.press("1×")
        f.press("2×")
        assertEquals(3, f.session.speed)
        f.press("3×")
        assertEquals(1, f.session.speed)
        assertContains(f.onScreen(), "1×")
    }

    @Test
    fun aGrenadeFliesWhereTheFingerIs() {
        val f = field()
        f.press("Granate")
        assertFalse("Tippe hin" in f.onScreen(), "vor der ersten Welle gibt es kein Ziel")
        f.press("Welle 1 starten")
        f.frames(3)
        f.press("Granate")
        assertContains(f.onScreen(), "Tippe hin")
        f.press("Tippe hin")
        assertEquals(3, f.run.grenades, "weggelegt")
        f.press("Granate")
        f.tap(f.run.plots.first())
        assertNull(TestApp.dialog, "dieser Tipp war für die Granate")
        val p = f.run.plots.first()
        val shell = f.run.shells.single()
        assertEquals(2, f.run.grenades)
        assertTrue(kotlin.math.abs(shell.x - p.x) < 0.1 && kotlin.math.abs(shell.y - p.y) < 0.1, "${shell.x} ${shell.y}")
        assertContains(f.onScreen(), "Granate")
        assertContains(f.onScreen(), "noch 2")
    }

    // ---------------------------------------------------------------- Finds

    @Test
    fun aFindIsChosenWithTwoTaps() {
        val f = field(seeds = listOf(11, 12))
        f.session.hold(5)
        f.frames()
        f.opened(FindDialog::class)
        val offer = f.run.offer!!
        val names = offer.map { bayern.kickner.ruinborn.client.ui.Texts.enum(it) }
        assertContains(f.texts(), "Welle 5 gehalten")
        assertTrue(f.texts().containsAll(names))
        f.press("Erst einen Fund antippen")
        assertEquals(offer, f.run.offer)
        f.press(names[1])
        assertEquals(offer, f.run.offer, "der erste Tipp wählt nur aus")
        f.press(names[2])
        f.press("${names[2]} nehmen")
        assertEquals(listOf(offer[2]), f.run.finds.toList())
        assertNull(TestApp.dialog)
        f.press("Pause")
        assertTrue(f.texts().containsAll(listOf("Deine Funde", names[2])), "${f.texts()}")
    }

    /** One can leave from here as well, and the same three wait afterwards. */
    @Test
    fun aFindWaits() {
        val f = field()
        f.session.hold(5)
        f.frames()
        val offer = f.run.offer!!
        f.back()
        f.opened(SiegePauseDialog::class)
        assertFalse("Angehalten bauen" in f.texts())
        f.back()
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        val again = SiegeField(assertNotNull(SiegeSession.resume(SIEGE, siegeDesk.store.run(SiegeMode.ENDLESS)!!, siegeDesk.store)), server)
        again.opened(FindDialog::class)
        assertEquals(offer, again.run.offer)
    }

    /** The next section comes from the server. Until then the button says what it waits for, and goes on by itself. */
    @Test
    fun withoutAConnectionTheFindHasToWait() {
        val f = field()
        f.session.hold(5)
        f.frames()
        val name = bayern.kickner.ruinborn.client.ui.Texts.enum(f.run.offer!![0])
        assertTrue(f.run.waitsForSeed.not(), "der nächste Abschnitt ist schon da")
        server.last.answer(FakeServer.OFFLINE)
        f.press(name)
        f.press("$name nehmen")
        f.session.hold(10)
        f.frames()
        val second = bayern.kickner.ruinborn.client.ui.Texts.enum(f.run.offer!![0])
        f.press(second)
        assertContains(f.texts(), "Warte auf Verbindung")
        assertContains(f.texts(), "Dein Lauf ist gespeichert.")
        assertTrue(button("Warte auf Verbindung").isDisabled)
        f.frames(200)
        server.last.answer(FakeServer.ok(10, seeds = listOf(11, 12, 13)))
        f.frames(2)
        assertFalse("Dein Lauf ist gespeichert." in f.texts())
        f.press("$second nehmen")
        assertEquals(2, f.run.finds.size)
    }

    /** Whoever begins at half of the record chooses what he would have found by then. */
    @Test
    fun aLateStartBeginsWithItsFinds() {
        val f = field(hq = 30, start = 10)
        f.opened(FindDialog::class)
        assertContains(f.texts(), "Deine Vorbereitung")
        assertTrue(f.texts().any { it.startsWith("Fund 1 von 2.") }, "${f.texts()}")
        repeat(2) { i ->
            assertEquals(i, f.run.finds.size)
            val name = bayern.kickner.ruinborn.client.ui.Texts.enum(f.run.offer!![0])
            f.press(name)
            f.press("$name nehmen")
        }
        assertNull(TestApp.dialog)
        assertContains(f.onScreen(), "Welle 11 starten")
        assertContains(f.onScreen(), "11")
    }

    /** Ten waves without any answer: nobody knows the next one, and nothing falls over. */
    @Test
    fun thePreviewSurvivesATunnel() {
        val f = field()
        f.session.playUntil { run.wave == 10 }
        assertFalse(f.run.knows(11))
        f.frames(3)
        f.session.hold(10)
        f.frames(3)
        f.back()
        f.back()
        val again = SiegeField(assertNotNull(SiegeSession.resume(SIEGE, siegeDesk.store.run(SiegeMode.ENDLESS)!!, siegeDesk.store)), server)
        assertTrue(again.run.waitsForSeed)
        assertContains(again.onScreen(), "Unbekannt")
    }

    // ---------------------------------------------------------------- Pause and leaving

    @Test
    fun backGoesOneStepAtATime() {
        val f = field()
        f.press("Welle 1 starten")
        f.frames(10)
        f.tap(f.run.plots.first())
        f.back()
        assertNull(TestApp.dialog)
        f.back()
        f.opened(SiegePauseDialog::class)
        val step = f.run.step
        f.frames(10)
        assertEquals(step, f.run.step)
        f.back()
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        assertEquals(step, siegeDesk.store.run(SiegeMode.ENDLESS)?.until)
    }

    @Test
    fun goingOnAfterAPause() {
        val f = field()
        f.press("Welle 1 starten")
        f.press("Pause")
        f.press("Weiter")
        assertNull(TestApp.dialog)
        val step = f.run.step
        f.frames(10)
        assertEquals(step + 10, f.run.step)
        f.press("Pause")
        f.press("So geht’s")
        f.opened(SiegeHelpDialog::class)
        f.press("Verstanden")
        f.opened(SiegePauseDialog::class)
    }

    @Test
    fun buildingWhileTheFieldStandsStill() {
        val f = field()
        f.press("Welle 1 starten")
        f.frames(10)
        f.press("Pause")
        f.press("Angehalten bauen")
        assertNull(TestApp.dialog)
        val step = f.run.step
        f.tap(f.run.plots.first())
        f.press("MG-Nest")
        f.press("Bauen für 60 Schrott")
        assertNotNull(f.run.plots.first().tower)
        f.frames(20)
        assertEquals(step, f.run.step)
        f.press("Weiter")
        f.frames(10)
        assertTrue(f.run.step >= step + 10)
        assertContains(f.onScreen(), "Pause")
    }

    /** A phone call, or another app: the run is saved and waits. */
    @Test
    fun theBackgroundPausesAndSaves() {
        val f = field()
        f.press("Welle 1 starten")
        f.frames(25)
        f.screen.pause()
        assertEquals(f.run.step, siegeDesk.store.run(SiegeMode.ENDLESS)?.until)
        f.screen.resume()
        f.frames()
        f.opened(SiegePauseDialog::class)
        f.screen.pause()
        assertEquals(1, TestApp.game.openDialogs.size, "nicht zweimal")
    }

    /** Whoever comes back to a running wave first gets his bearings. */
    @Test
    fun aContinuedRunBeginsPaused() {
        val first = field()
        first.press("Welle 1 starten")
        first.frames(60)
        first.back()
        first.back()
        val again = SiegeField(assertNotNull(SiegeSession.resume(SIEGE, siegeDesk.store.run(SiegeMode.ENDLESS)!!, siegeDesk.store)), server)
        again.opened(SiegePauseDialog::class)
        assertEquals(first.run.digest(), again.run.digest())
    }

    @Test
    fun anAttackOnTheBaseShows() {
        val f = field()
        f.press("Welle 1 starten")
        assertFalse(f.onScreen().any { it.startsWith("Achtung") })
        TestApp.game.client.store.update { s -> s.copy(player = s.player!!.copy(incoming = listOf(IncomingDto(91, "Kim", MarchKind.ATTACK, System.currentTimeMillis() + 90_000)))) }
        f.frames()
        assertTrue(f.onScreen().any { pattern("Achtung: Angriff von Kim – Ankunft in 01:#").matches(it) }, "${f.onScreen()}")
        val text = f.onScreen().first { it.startsWith("Achtung") }
        TestApp.tap(text)
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        assertNotNull(siegeDesk.store.run(SiegeMode.ENDLESS))
    }

    // ---------------------------------------------------------------- The end

    @Test
    fun givingUpAsksFirst() {
        val f = field(recordBefore = 23)
        f.session.hold(2)
        f.frames()
        f.press("Pause")
        f.press("Lauf beenden")
        assertTrue(f.texts().any { "Die 2 geschafften Wellen zählen" in it }, "${f.texts()}")
        f.press("Nein")
        f.opened(SiegePauseDialog::class)
        assertFalse(f.session.isOver)
        f.press("Lauf beenden")
        f.press("Ja")
        f.opened(SiegeEndDialog::class)
        assertEquals(1, TestApp.game.openDialogs.size)
        assertTrue(f.texts().containsAll(listOf("2 Wellen gehalten", "Dein Rekord steht bei 23.", "Wer am meisten erledigt hat")), "${f.texts()}")
        assertTrue(server.last.request.over)
        assertTrue(f.texts().any { it.startsWith("Mit HQ 11 kommt dazu: ") }, "${f.texts()}")
        assertNull(siegeDesk.store.run(SiegeMode.ENDLESS))
        f.press("Zur Basis")
        assertIs<BaseScreen>(TestApp.game.shownScreen)
    }

    /** The record before the run counts, also if most of it was reported long ago. */
    @Test
    fun theEndKnowsTheWholeRun() {
        val f = field(recordBefore = 4)
        f.session.hold(5)
        f.frames()
        server.last.answer(ApiResult.Ok(SiegeResultDto(5, false, 5, true, setOf(SiegeFind.MIX), listOf(11, 12))))
        val name = bayern.kickner.ruinborn.client.ui.Texts.enum(f.run.offer!![0])
        f.press(name)
        f.press("$name nehmen")
        f.session.giveUp()
        f.frames()
        assertTrue(f.texts().containsAll(listOf("5 Wellen gehalten", "Das ist dein neuer Rekord.")), "${f.texts()}")
        assertTrue(f.texts().containsAll(listOf("Neu entdeckt, ab jetzt im Spiel", "Bunte Truppe")), "${f.texts()}")
        server.last.answer(ApiResult.Ok(SiegeResultDto(5, true, 5, false, setOf(SiegeFind.CHAIN))))
        f.frames()
        assertTrue(f.texts().containsAll(listOf("Bunte Truppe", "Kettenreaktion")), "${f.texts()}")
    }

    @Test
    fun withoutAConnectionTheEndSaysThatItWaits() {
        val f = field()
        f.session.giveUp()
        f.frames()
        server.last.answer(FakeServer.OFFLINE)
        f.frames(60)
        assertContains(f.texts(), "Keine Verbindung. Dein Ergebnis wird gemeldet, sobald es wieder geht.")
        f.frames(200)
        server.last.answer(FakeServer.ok(0, over = true))
        f.frames()
        assertFalse(f.texts().any { it.startsWith("Keine Verbindung.") })
    }

    /** Played on with a second phone meanwhile: a clear message instead of a run that does not count. */
    @Test
    fun aRunTheServerRefusesEndsWithItsReason() {
        val f = field()
        f.session.hold(5)
        f.frames()
        val text = "Dieser Lauf ist schon beendet oder wurde durch einen neueren ersetzt."
        server.last.answer(FakeServer.refused(bayern.kickner.ruinborn.shared.model.ErrorCode.NOT_FOUND, text))
        f.frames()
        f.opened(SiegeEndDialog::class)
        assertEquals(1, TestApp.game.openDialogs.size)
        assertContains(f.texts(), text)
    }

    /** The same if it had just ended: nobody is praised for a record that does not count. */
    @Test
    fun aReplacedRunIsNoRecord() {
        val f = field()
        f.session.hold(4)
        f.session.giveUp()
        f.frames()
        val text = "Dieser Lauf wurde durch einen neueren ersetzt."
        server.last.answer(FakeServer.refused(bayern.kickner.ruinborn.shared.model.ErrorCode.NOT_FOUND, text))
        f.frames()
        assertContains(f.texts(), text)
        assertFalse("Das ist dein neuer Rekord." in f.texts())
    }

    /** On a slow line nobody taps only once. */
    @Test
    fun theNextRunBeginsOnce() {
        val f = field()
        f.session.giveUp()
        f.frames()
        server.last.answer(FakeServer.ok(0, over = true))
        f.press("Neuer Lauf")
        assertContains(f.texts(), "Dein Lauf wird geladen …")
        f.press("Dein Lauf wird geladen …")
        assertEquals(1, server.starts.size)
        server.starts.last().second(FakeServer.OFFLINE)
        f.frames()
        f.press("Neuer Lauf")
        assertEquals(2, server.starts.size, "nach einem Fehler geht es wieder")
        // Back at the base before the answer comes: the field does not open by itself.
        f.press("Zur Basis")
        server.starts.last().second(ApiResult.Ok(bayern.kickner.ruinborn.shared.dto.SiegeRunDto(12, SIEGE_TEST_RULES, bayern.kickner.ruinborn.shared.siege.SiegeConfig(3, 10, seeds = listOf(4)))))
        TestApp.settle()
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        assertEquals(12, siegeDesk.store.run(SiegeMode.ENDLESS)?.id, "er wartet unter „Weiterspielen“")
    }

    // ---------------------------------------------------------------- Around it

    /** The bars know the edges of the display before the first picture, otherwise the landscape is painted twice. */
    @Test
    fun theLandscapeIsPaintedOnce() {
        val f = field()
        TestApp.showBase()
        val edges = TestApp.game.displayEdges
        TestApp.game.displayEdges = bayern.kickner.ruinborn.client.ui.DisplayEdges(cutoutTop = 90, cornerTop = 60, cornerBottom = 60)
        val room = SiegeScreen::class.java.getDeclaredField("room").apply { isAccessible = true }
        TestApp.game.showSiege(SiegeSession(SiegeRun(SIEGE, f.run.config), 5, SIEGE_TEST_RULES, siegeDesk.store))
        f.frames(1)
        val first = room.get(f.screen)
        f.frames(3)
        val later = room.get(f.screen)
        TestApp.game.displayEdges = edges
        TestApp.settle()
        assertTrue(first === later, "im zweiten Bild war das Feld anders groß")
    }

    /** Its page is only in memory while somebody plays (E-153). */
    @Test
    fun afterwardsThePageIsFree() {
        val f = field()
        val screen = f.screen
        assertTrue(screen.isLoaded)
        TestApp.showBase()
        assertFalse(screen.isLoaded)
        assertIs<SiegeScreen>(screen)
        assertNull(siegeDesk.reporter.session)
    }
}
