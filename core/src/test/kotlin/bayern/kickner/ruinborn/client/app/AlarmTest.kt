package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.FakeServer
import bayern.kickner.ruinborn.client.SIEGE
import bayern.kickner.ruinborn.client.dialog.AlarmDialog
import bayern.kickner.ruinborn.client.dialog.BuildingDialog
import bayern.kickner.ruinborn.client.dialog.GuideDialog
import bayern.kickner.ruinborn.client.dialog.SiegeDialog
import bayern.kickner.ruinborn.client.dialog.SiegeEndDialog
import bayern.kickner.ruinborn.client.dialog.SiegePauseDialog
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.render.Horde
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.screen.BaseScreen
import bayern.kickner.ruinborn.client.screen.SiegeScreen
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.AlarmDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import com.badlogic.gdx.math.Vector2
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The weekly alarm in the app (concept sections 8 and 12, E-160 to E-162). */
class AlarmTest {
    private val server = FakeServer()
    private val plan = SIEGE.alarm.list[2]
    private val left = 5 * 3_600_000L + 90_000
    private fun running(change: AlarmDto.() -> AlarmDto = { this }) = AlarmDto(theme = plan.theme, seed = plan.seed, endsAt = System.currentTimeMillis() + left, lives = 20).change()
    private fun world(alarm: AlarmDto?, change: (PlayerState) -> PlayerState = { it }) = normalWorld.withSiege(SiegeDto(record = 23, recordHq = 9, rules = SIEGE_TEST_RULES, alarm = alarm)).with(change)
    private fun texts() = (TestApp.dialog ?: TestApp.stage.root).texts().map { it.shown().replace('\u00A0', ' ') }
    private fun base() = TestApp.game.shownScreen as BaseScreen

    private fun start(alarm: AlarmDto?, change: (PlayerState) -> PlayerState = { it }): World {
        val w = world(alarm, change)
        w.startSiegeWorld()
        siegeDesk.useServer(server)
        return w
    }

    /** Taps the world [up] units above a place on the ground. */
    private fun tapWorld(x: Float, y: Float, up: Float) {
        base().onTap(Iso.screenX(x, y), Iso.screenY(x, y) + up)
        TestApp.settle()
    }

    private val gate get() = TestApp.game.assets.layout.gate
    private val horde get() = Horde.of(plan.seed, plan.theme, (gate.from + gate.to) / 2, gate.y)
    private fun config() = SiegeConfig(plan.seed, 10, SiegeMode.ALARM, theme = plan.theme, strength = plan.strengths()[5], wall = 10)
    private fun attempt(change: SiegeRun.() -> Unit = {}) = SiegeSession(SiegeRun(SIEGE, config()).apply(change), 9, SIEGE_TEST_RULES, siegeDesk.store)

    /** Plays nothing, but the run says that it is won. */
    private fun SiegeRun.win() {
        SiegeRun::class.java.getDeclaredField("held").apply { isAccessible = true }.setInt(this, 10)
        SiegeRun::class.java.getDeclaredField("end").apply { isAccessible = true }.set(this, SiegeEnd.WON)
    }

    // ---------------------------------------------------------------- The first tap

    @Test
    fun theFirstTapOpensIt() {
        val w = world(AlarmDto(waiting = true))
        val asked = AtomicInteger()
        var offline = false
        TestApp.start(w.state) { s ->
            if (s.path != "/api/siege/alarm") return@start w.answer(s)
            asked.incrementAndGet()
            if (offline) null else ApiJson.encodeToString(PlayerState.serializer(), world(running()).player)
        }
        fun alarms() = TestApp.sent.count { it.path == "/api/siege/alarm" }
        // Five minutes of an open app that nobody touches.
        repeat(300) { (TestApp.game.shownScreen as BaseScreen).render(1f) }
        TestApp.settle()
        assertEquals(0, alarms())
        offline = true
        TestApp.tap("Mehr")
        assertEquals(1, alarms())
        assertNotNull(TestApp.dialog, "der Tipp selbst wirkt trotzdem")
        assertEquals(emptyList(), TestApp.toasts, "davon merkt der Spieler nichts")
        TestApp.dialog!!.close()
        offline = false
        TestApp.tap("Allianz")
        assertEquals(2, alarms(), "ohne Antwort beim nächsten Tipp noch einmal")
        assertEquals(plan.theme, TestApp.game.client.state.player!!.siege!!.alarm!!.theme)
        TestApp.dialog!!.close()
        repeat(3) { TestApp.tap("Mehr"); TestApp.dialog!!.close() }
        assertEquals(2, alarms())
    }

    /** Also where nothing is, on the map and in the minigame. */
    @Test
    fun anyTouchCounts() {
        val w = world(AlarmDto(waiting = true))
        fun alarms() = TestApp.sent.count { it.path == "/api/siege/alarm" }
        fun touchNothing() {
            val p = TestApp.stage.stageToScreenCoordinates(Vector2(TestApp.stage.width / 2, TestApp.stage.height / 2))
            TestApp.stage.touchDown(p.x.toInt(), p.y.toInt(), 0, 0)
            TestApp.stage.touchUp(p.x.toInt(), p.y.toInt(), 0, 0)
            TestApp.settle()
        }
        TestApp.start(w.state, w::answer)
        touchNothing()
        assertEquals(1, alarms())
        TestApp.start(w.state, w::answer)
        TestApp.showMap()
        touchNothing()
        assertEquals(1, alarms())
        w.startSiegeWorld()
        SiegeField.of(server = server)
        touchNothing()
        assertEquals(1, alarms())
    }

    // ---------------------------------------------------------------- Banner and horde

    @Test
    fun theBannerLeadsToTheHorde() {
        start(null)
        assertFalse(texts().any { it.startsWith("Zombieangriff") })
        start(running())
        base().camera.position.set(0f, -100f, 0f)
        TestApp.showMap()
        (TestApp.game.shownScreen as com.badlogic.gdx.Screen).render(0.03f)
        val banner = texts().single { it.startsWith("Zombieangriff") }
        assertTrue(pattern("Zombieangriff: Panzerzug, noch 5:01:#").matches(banner), banner)
        TestApp.tap(banner)
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        val c = base().camera.position
        val to = Vector2(Iso.screenX(11.5f, gate.y + 1.5f), Iso.screenY(11.5f, gate.y + 1.5f))
        assertTrue(hypot(c.x - to.x, c.y - to.y) < 60f, "$c statt $to")
        start(running { copy(outcome = SiegeEnd.WON) })
        assertFalse(texts().any { it.startsWith("Zombieangriff") }, "danach ist es weg")
        start(running { copy(waiting = true, theme = null) })
        assertFalse(texts().any { it.startsWith("Zombieangriff") }, "vorher weiß niemand davon")
    }

    /** Whoever began in time may still finish. */
    @Test
    fun afterTheEndTheLastAttemptStillCounts() {
        start(running { copy(endsAt = System.currentTimeMillis() - 1_000) })
        base().render(0.03f)
        assertContains(texts(), "Zombieangriff: Panzerzug, dein letzter Versuch zählt noch")
    }

    @Test
    fun theHordeStandsBeforeTheGate() {
        fun drawn(alarm: AlarmDto?): List<Shot> {
            start(alarm)
            base().render(0.03f)
            val seen = RecordedBatch()
            TestApp.game.baseRenderer.render(seen.batch, base().camera.apply { viewportWidth = 4_000f; viewportHeight = 4_000f; position.set(0f, -600f, 0f); update() }, assertNotNull(base().lookNow()))
            return seen.shots
        }
        val without = drawn(null)
        val with = drawn(running())
        fun List<Shot>.at(x: Float, y: Float) = filter { it.name.startsWith("unit/") && it.left <= Iso.screenX(x, y) && it.left + it.width >= Iso.screenX(x, y) && kotlin.math.abs(it.bottom - Iso.screenY(x, y)) < 30f }
        horde.forEach { z -> assertTrue(with.at(z.x, z.y).isNotEmpty(), "bei ${z.x}/${z.y} steht niemand") }
        assertTrue(with.count { it.name.startsWith("unit/") } > without.count { it.name.startsWith("unit/") } + 25)
        // The own people stay inside meanwhile.
        fun people(shots: List<Shot>) = shots.filter { s -> listOf("soldier", "worker", "jeep", "shooter", "infantry").any { s.name.startsWith("unit/$it") } }.count { s -> Iso.worldY(s.left + s.width / 2, s.bottom + 8f) > gate.y + 0.6f }
        assertEquals(0, people(with))
        assertTrue(TestApp.game.baseRenderer.hordeAt(Iso.screenX(horde[0].x, horde[0].y), Iso.screenY(horde[0].x, horde[0].y) + 15f))
    }

    @Test
    fun aTapOnTheHordeOpensTheWindow() {
        start(running())
        base().render(0.03f)
        listOf(horde.first(), horde.last()).forEach { z ->
            tapWorld(z.x, z.y, 18f)
            assertIs<AlarmDialog>(TestApp.dialog, "bei ${z.x}/${z.y}")
            TestApp.dialog!!.close()
        }
        // The sign over them as well.
        val (sx, sy) = TestApp.game.baseRenderer.signOfTheHorde()
        base().onTap(sx, sy)
        TestApp.settle()
        assertIs<AlarmDialog>(TestApp.dialog)
        TestApp.dialog!!.close()
        // A tap on the wall beside it still opens the wall.
        val wall = TestApp.game.assets.layout.wall
        val (x, y) = wall.indices.map { i -> (wall[i][0] + wall[(i + 1) % wall.size][0]) / 2 to (wall[i][1] + wall[(i + 1) % wall.size][1]) / 2 }.maxBy { (x, y) -> hypot(x - 11.5f, y - gate.y).takeIf { it < 9f } ?: 0f }
        tapWorld(x, y, 0f)
        assertIs<BuildingDialog>(TestApp.dialog)
        TestApp.dialog!!.close()
        start(null)
        base().render(0.03f)
        tapWorld(horde.last().x, horde.last().y, 18f)
        assertNull(TestApp.dialog)
    }

    // ---------------------------------------------------------------- The window

    @Test
    fun theWindowSaysEverything() {
        start(running()) { p -> p.copy(troops = listOf(bayern.kickner.ruinborn.shared.dto.TroopDto(UnitType.INFANTRY, 1, 800, 0)), marches = emptyList(), timers = emptyList(), limits = p.limits.copy(marchSize = 9_999, hospitalCapacity = 9_999)) }
        TestApp.open(::AlarmDialog)
        assertTrue(texts().containsAll(listOf("Zombieangriff", "Panzerzug")), "${texts()}")
        assertTrue(texts().any { it.startsWith("Eine Horde steht vor deinem Tor. Halte 10 Wellen") && "Viele Gepanzerte" in it }, "${texts()}")
        assertTrue(texts().containsAll(listOf("Dein Tor hat 20 Lebenspunkte", "Deine Mauer ist so hoch wie dein Hauptquartier.", "Geschafft", "Nicht geschafft oder ignoriert")), "${texts()}")
        assertFalse(texts().any { it.startsWith("Deine Mauer liegt") })
        val step = RULES.balance.hqGifts.byLevel.first { 10 <= it.maxHq }
        assertTrue(texts().count { it == bayern.kickner.ruinborn.client.ui.Fmt.num(step.chestAmount) } >= 3, "${texts()}")
        assertContains(texts(), "20 % deiner Einheiten werden verwundet, im Moment 160. Niemand stirbt.")
        assertTrue(texts().any { it.startsWith("Du hast noch 5 h 1 min.") }, "${texts()}")
        assertContains(texts(), "Verteidigen")
        start(running { copy(lives = 16, attempts = 2) }) { it.copy(troops = emptyList(), marches = emptyList(), timers = emptyList()) }
        TestApp.open(::AlarmDialog)
        assertTrue(texts().containsAll(listOf("Dein Tor hat 16 Lebenspunkte", "Deine Mauer liegt 1 Stufe zurück. Mit Stufe 10 wären es 20.", "Im Moment würde niemand verwundet.", "Noch einmal versuchen")), "${texts()}")
    }

    @Test
    fun anAttemptBegins() {
        start(running())
        TestApp.open(::AlarmDialog)
        TestApp.tap("Verteidigen")
        assertEquals(SiegeStartRequest(SiegeMode.ALARM), server.starts.single().first)
        server.starts.single().second(ApiResult.Ok(SiegeRunDto(9, SIEGE_TEST_RULES, config())))
        TestApp.settle()
        val f = assertIs<SiegeScreen>(TestApp.game.shownScreen)
        f.render(0.03f)
        // Before the first wave one chooses what one would have found by then.
        val finds = checkNotNull(siegeDesk.reporter.session).run
        assertTrue(finds.startFinds > 1 && texts().any { it.startsWith("Fund 1 von ${finds.startFinds}.") }, "${texts()}")
        while (finds.offer != null) {
            val name = bayern.kickner.ruinborn.client.ui.Texts.enum(finds.offer!![0])
            TestApp.tap(name)
            TestApp.tap("$name nehmen")
        }
        f.render(0.03f)
        assertTrue("1 von 10" in texts(), "${texts()}")
        assertEquals(9, siegeDesk.store.run(SiegeMode.ALARM)?.id)
        // Left and continued.
        TestApp.tap("Welle 1 starten")
        repeat(20) { f.render(0.03f) }
        f.back(); TestApp.settle()
        assertIs<SiegePauseDialog>(TestApp.dialog)
        TestApp.tap("Lauf beenden")
        assertTrue(texts().any { it.startsWith("Dieser Versuch ist dann vorbei.") }, "${texts()}")
        TestApp.tap("Nein")
        f.back(); TestApp.settle()
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        TestApp.open(::AlarmDialog)
        TestApp.tap("Weiterspielen")
        assertIs<SiegeScreen>(TestApp.game.shownScreen)
        assertEquals(9, siegeDesk.reporter.session?.id)
    }

    /** From the start page of the minigame as well, but only while one runs. */
    @Test
    fun theStartPageKnowsIt() {
        start(running())
        TestApp.open(::SiegeDialog)
        TestApp.tap("Zombieangriff: Panzerzug")
        assertIs<AlarmDialog>(TestApp.dialog)
        start(null)
        TestApp.open(::SiegeDialog)
        assertFalse(texts().any { it.startsWith("Zombieangriff") })
    }

    // ---------------------------------------------------------------- The end of an attempt

    private fun play(s: SiegeSession) = SiegeField(s, server)

    @Test
    fun aWinShowsTheGift() {
        start(running())
        val f = play(attempt { win() })
        assertIs<SiegeEndDialog>(TestApp.dialog)
        assertContains(texts(), "Zombieangriff abgewehrt")
        assertFalse(texts().any { "Geschenk" in it }, "versprochen wird erst, was der Server bestätigt: ${texts()}")
        f.frames(60)
        assertTrue(texts().any { it.startsWith("Keine Verbindung. Wie der Zombieangriff ausgeht") }, "${texts()}")
        server.last.answer(ApiResult.Ok(SiegeResultDto(10, true, 23, false, alarm = SiegeEnd.WON)))
        f.frames()
        assertContains(texts(), "Dein Geschenk liegt im Inventar.")
        assertFalse("Noch einmal versuchen" in texts())
        assertFalse(texts().any { it.startsWith("Mit HQ") || it.startsWith("Dein Rekord") }, "${texts()}")
    }

    @Test
    fun aLossLeavesTime() {
        start(running())
        val f = play(attempt())
        f.session.giveUp()
        f.frames()
        server.last.answer(ApiResult.Ok(SiegeResultDto(0, true, 23, false)))
        f.frames()
        assertContains(texts(), "Die Horde ist durch")
        assertTrue(texts().any { it.startsWith("0 von 10 Wellen gehalten. Du kannst es noch 5 h 1 min lang wieder versuchen.") }, "${texts()}")
        f.press("Noch einmal versuchen")
        assertEquals(SiegeStartRequest(SiegeMode.ALARM), server.starts.single().first)
    }

    @Test
    fun aLossAfterTheEndIsFinal() {
        start(running { copy(endsAt = System.currentTimeMillis() - 1_000) })
        val f = play(attempt())
        f.session.giveUp()
        f.frames()
        server.last.answer(ApiResult.Ok(SiegeResultDto(0, true, 23, false, alarm = SiegeEnd.LOST)))
        f.frames()
        assertContains(texts(), "0 von 10 Wellen gehalten. Die Zeit ist um.")
        assertFalse("Noch einmal versuchen" in texts())
    }

    /** Won in a tunnel, then once more: the win arrives first, and there is nothing left to win. */
    @Test
    fun aWinIsNotLostByTheNextAttempt() {
        start(running())
        val f = play(attempt { win() })
        server.last.answer(FakeServer.OFFLINE)
        f.back()
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        val reports = server.reports.size
        TestApp.open(::AlarmDialog)
        TestApp.tap("Verteidigen")
        assertEquals(reports + 1, server.reports.size, "erst die Meldung")
        server.last.answer(ApiResult.Ok(SiegeResultDto(10, true, 23, false, alarm = SiegeEnd.WON)))
        TestApp.settle()
        assertEquals(emptyList(), server.starts)
        assertIs<BaseScreen>(TestApp.game.shownScreen)
        assertTrue(texts().containsAll(listOf("Zombieangriff abgewehrt", "Dein Geschenk liegt im Inventar.")), "${texts()}")
        assertFalse("Verteidigen" in texts())
    }

    /** The time ran out while the window was open, and the last attempt was not reported yet. It was lost, and nobody may be promised a gift. */
    @Test
    fun aLossIsNeverShownAsAWin() {
        start(running())
        val f = play(attempt())
        f.session.giveUp()
        f.frames()
        server.last.answer(FakeServer.OFFLINE)
        f.back()
        TestApp.open(::AlarmDialog)
        TestApp.tap("Verteidigen")
        server.last.answer(ApiResult.Ok(SiegeResultDto(0, true, 23, false, alarm = SiegeEnd.LOST)))
        TestApp.settle()
        assertEquals(emptyList(), server.starts)
        assertContains(texts(), "Die Horde ist durch")
        assertFalse(texts().any { "Geschenk" in it || it == "Zombieangriff abgewehrt" }, "${texts()}")
    }

    /** The window notices by itself that the time is up. */
    @Test
    fun theButtonGoesWithTheTime() {
        start(running { copy(endsAt = System.currentTimeMillis() + 1_500) })
        TestApp.open(::AlarmDialog)
        assertContains(texts(), "Verteidigen")
        Thread.sleep(1_600)
        TestApp.stage.act(0.1f)
        assertFalse("Verteidigen" in texts())
    }

    /** All ten waves held, but far too late: that is no win. */
    @Test
    fun tooLateIsNoWin() {
        start(running())
        val f = play(attempt { win() })
        server.last.answer(FakeServer.refused(bayern.kickner.ruinborn.shared.model.ErrorCode.REQUIREMENT_NOT_MET, "Der Zombieangriff ist schon vorbei."))
        f.frames()
        assertContains(texts(), "Der Zombieangriff ist schon vorbei.")
        assertFalse("Zombieangriff abgewehrt" in texts(), "${texts()}")
        // Replaced on another device: that one does not count either, but there is time for another attempt.
        start(running())
        val g = play(attempt { win() })
        server.last.answer(FakeServer.refused(bayern.kickner.ruinborn.shared.model.ErrorCode.NOT_FOUND, "Dieser Lauf wurde durch einen neueren ersetzt."))
        g.frames()
        assertTrue(texts().containsAll(listOf("Dieser Lauf wurde durch einen neueren ersetzt.", "Noch einmal versuchen")), "${texts()}")
    }

    /** Whoever plays on after the horde got through plays for nothing. */
    @Test
    fun theFieldNoticesThatTheAlarmIsOver() {
        start(running { copy(endsAt = System.currentTimeMillis() + 20 * 60_000) })
        val f = play(attempt())
        while (f.run.offer != null) f.run.act(bayern.kickner.ruinborn.shared.siege.SiegeMove.Pick(0))
        f.frames()
        assertTrue(texts().any { pattern("Zombieangriff: Panzerzug, noch 19:#").matches(it) || pattern("Zombieangriff: Panzerzug, noch 20:#").matches(it) }, "in der letzten Stunde steht die Zeit da: ${texts()}")
        f.press("Pause")
        assertTrue(texts().any { it.startsWith("Dein Versuch ist gespeichert.") && Regex("noch (19|20):").containsMatchIn(it) }, "${texts()}")
        f.press("Weiter")
        fun state(change: AlarmDto.() -> AlarmDto) = TestApp.game.client.store.update { s -> s.copy(player = s.player!!.let { p -> p.copy(siege = p.siege!!.copy(alarm = p.siege!!.alarm!!.change())) }) }
        state { copy(endsAt = System.currentTimeMillis() - 1_000) }
        f.frames()
        assertContains(texts(), "Zombieangriff: Panzerzug, dein letzter Versuch zählt noch")
        assertFalse(f.session.isOver)
        state { copy(outcome = SiegeEnd.LOST) }
        f.frames(2)
        assertIs<SiegeEndDialog>(TestApp.dialog)
        assertContains(texts(), "Der Zombieangriff ist schon vorbei.")
        assertNull(siegeDesk.store.run(SiegeMode.ALARM))
        assertEquals(emptyList(), server.reports, "zu melden gibt es nichts mehr")
    }

    // ---------------------------------------------------------------- Around it

    @Test
    fun theWallSaysWhatItIsGoodFor() {
        start(null)
        TestApp.open { BuildingDialog(it, Plot.MAUER) }
        assertContains(texts(), "Beim Zombieangriff hat dein Tor 16 Lebenspunkte.")
        start(null) { p -> p.copy(buildings = p.buildings.map { it.copy(level = 4) }) }
        TestApp.open { BuildingDialog(it, Plot.MAUER) }
        assertFalse(texts().any { "Zombieangriff" in it }, "vor HQ 5 gibt es keinen")
    }

    @Test
    fun theGuideExplainsIt() {
        start(null)
        TestApp.open { GuideDialog(it, "fight") }
        assertTrue(texts().any { it.startsWith("Ab HQ 5 greift einmal in der Woche eine Horde deine Basis an") && "24 Stunden" in it }, "${texts()}")
        assertEquals(SiegeTheme.TANK, plan.theme)
    }
}
