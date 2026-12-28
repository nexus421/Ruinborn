package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.client.render.battleBadgeY
import bayern.kickner.ruinborn.client.render.bossBarTop
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.screen.MapScreen
import bayern.kickner.ruinborn.client.state.BattleFlash
import bayern.kickner.ruinborn.client.state.runningBattles
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.LightMode
import bayern.kickner.ruinborn.client.ui.stats
import bayern.kickner.ruinborn.shared.combat.bossForecast
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Timeout

/** What only showed up with the finger on a phone: test of version 0.5.0 in the emulator. */
class BossOnThePhoneTest {
    private fun world(infantry: Int) = normalWorld.with { p ->
        p.copy(
            troops = listOf(TroopDto(UnitType.INFANTRY, 1, infantry, 0)), marches = emptyList(), limits = p.limits.copy(hospitalCapacity = 5_000),
            heroes = listOf(HeroDto(HeroId.RHEA, 1, 0, 100, null, unlocked = true, unlockHq = 1), HeroDto(HeroId.VIKTOR, 20, 0, 100, 7, unlocked = true, unlockHq = 1)),
        )
    }.withBoss()

    private fun texts() = TestApp.dialog?.texts()?.map { it.shown() }.orEmpty()
    private fun has(part: String) = assertTrue(texts().any { part in it }, "„$part“ fehlt: ${texts()}")

    /** Changes the state the way a message from the server does. */
    private fun server(objects: Boolean = true, change: (PlayerState) -> PlayerState) {
        TestApp.game.client.store.update { s ->
            val map = if (objects) s.map else s.map.copy(objects = s.map.objects.filterValues { it.x to it.y != BOSS && it.x to it.y != ZOMBIES })
            s.copy(player = change(s.player!!), map = map)
        }
        TestApp.settle()
    }

    // ---------------------------------------------------------------- Tapping the boss

    /** Taps the map [up] units above the middle of the tile [at] and [side] units beside it. */
    private fun tapAt(side: Float, up: Float, w: World = world(100), at: Pair<Int, Int> = BOSS): List<String> {
        TestApp.start(w.state, w::answer)
        TestApp.showMap()
        val screen = TestApp.game.shownScreen as MapScreen
        screen.focus(at.first, at.second)
        screen.render(0.1f)
        screen.onTap(Iso.screenX(at.first + 0.5f, at.second + 0.5f) + side, Iso.screenY(at.first + 0.5f, at.second + 0.5f) + up)
        TestApp.settle()
        assertIs<TileInfoDialog>(TestApp.dialog)
        return texts()
    }

    /** Its figure covers the tiles behind it, so whoever taps it means the boss. */
    @Test
    fun theWholeFigureCanBeTapped() {
        listOf("Füße" to (0f to 0f), "Bauch" to (10f to 70f), "Kopf" to (0f to 130f), "Arm" to (50f to 90f), "Balken" to (0f to 185f), "Rand des Balkens" to (-85f to 185f)).forEach { (what, at) ->
            val t = tapAt(at.first, at.second)
            assertEquals("Boss", t.first(), "$what: $t")
        }
    }

    @Test
    fun besideItTheTilesAreStillThere() {
        listOf(120f to 40f, -120f to 40f, 0f to 250f, 0f to -60f).forEach { (side, up) -> assertFalse("Er heilt nicht" in tapAt(side, up).joinToString(), "$side, $up") }
        val w = normalWorld
        assertFalse(tapAt(10f, 70f, w).first() == "Boss", "ohne Boss ist da nur Boden")
        // Only announced: there is no figure yet, just the tile.
        assertFalse(tapAt(10f, 70f, normalWorld.withBoss(here = false)).any { "Er erscheint hier" in it })
    }

    /** The same for everything else that stands up from its tile or has a name below it. */
    @Test
    fun roofsHeadsAndNamesBelongToTheirTile() {
        listOf(
            Triple("Dach der Basis", ENEMY_BASE, 0f to 50f), Triple("Mauer der Basis", ENEMY_BASE, 60f to 10f), Triple("Name der Basis", ENEMY_BASE, 20f to -50f),
            Triple("Dach des Außenpostens", OWN_OUTPOST, 0f to 40f), Triple("Name des Außenpostens", OWN_OUTPOST, 0f to -64f),
            Triple("Kopf eines Zombies", ZOMBIES, 0f to 40f), Triple("Stufe der Zombies", ZOMBIES, 12f to -30f), Triple("Schild des Feldes", FIELD, 25f to -28f),
            Triple("Nest", NEST, 0f to 30f), Triple("Name des Nests", NEST, 20f to -40f),
        ).forEach { (what, tile, at) ->
            // Alone on the map, so nothing else is in the way.
            val alone = normalWorld.state.map.copy(objects = normalWorld.state.map.objects.filterValues { it.x to it.y == tile })
            val t = tapAt(at.first, at.second, World(normalWorld.state.copy(map = alone), emptyMap()), tile)
            assertTrue(t.any { "Feld (${tile.first}, ${tile.second})" in it }, "$what: $t")
        }
    }

    /** What stands in front covers what is behind it. */
    @Test
    fun theFigureInFrontWins() {
        val behind = normalWorld.state.map.objects.values.single { it.x to it.y == ALLY_BASE }
        val front = normalWorld.state.map.objects.values.single { it.x to it.y == ENEMY_BASE }.copy(x = behind.x + 1, y = behind.y + 1)
        val w = World(normalWorld.state.copy(map = normalWorld.state.map.copy(objects = listOf(behind, front).associateBy { it.id })), emptyMap())
        val here = "Feld (${front.x}, ${front.y})"
        assertTrue(tapAt(0f, 50f, w, front.x to front.y).any { here in it })
        assertTrue(tapAt(0f, 40f, w, ALLY_BASE).any { "Feld (${behind.x}, ${behind.y})" in it })
    }

    // ---------------------------------------------------------------- Light

    /** At night the fire of a battle must not go on burning after it. */
    @Test
    fun theFireOfABattleGoesOut() {
        val event = WsEvent.Battle(BOSS.first, BOSS.second, MapObjectKind.BOSS, attackerWon = true)
        val s = normalWorld.state.copy(battles = listOf(BattleFlash(event, 0, 5_000), BattleFlash(event, 0, 9_000)))
        assertEquals(listOf(2, 1, 0), listOf(4_999L, 5_000L, 9_000L).map { s.runningBattles(it).size })
    }

    // ---------------------------------------------------------------- March dialog

    private fun march(w: World, at: Pair<Int, Int> = BOSS, mode: MarchMode = MarchMode.Normal(MarchKind.ATTACK)) {
        TestApp.start(w.state, w::answer)
        TestApp.open { MarchDialog(it, mode, at.first, at.second) }
        TestApp.tap("Maximum")
    }

    @Test
    fun theMarchDialogNoticesThatTheBossIsGone() {
        listOf(MarchMode.Normal(MarchKind.ATTACK), MarchMode.RallyCreate, MarchMode.RallyJoin(32, 44, 41)).forEach { mode ->
            march(world(3_000), mode = mode)
            server(objects = false) { it.copy(boss = null) }
            has("Der Boss ist nicht mehr da.")
            assertFalse(texts().any { "Letzter Schlag" in it || "letzten Schlag" in it || "Überlegen" in it }, "${texts()}")
            assertFalse(texts().any { it.startsWith("Angreifen") || it.startsWith("Starten") || it.startsWith("Mitmachen") }, "nichts mehr zum Losschicken: ${texts()}")
        }
    }

    /** The same for everything else that can disappear while somebody still chooses troops. */
    @Test
    fun itAlsoNoticesThatAZombieGroupIsGone() {
        march(world(3_000), ZOMBIES)
        server(objects = false) { it }
        has("Das Ziel ist nicht mehr da.")
        assertFalse(texts().any { it.startsWith("Angreifen") }, "${texts()}")
        assertTrue(TestApp.sent.isEmpty())
    }

    /** Whoever still chooses troops must learn that somebody else has reached the field first. The choice stays. */
    @Test
    fun itAlsoNoticesThatSomebodyElseGathersNow() {
        val w = world(3_000)
        march(w, FIELD, MarchMode.Normal(MarchKind.GATHER))
        assertFalse(texts().any { "Kim" in it }, "${texts()}")
        val chosen = texts().first { "Einheiten" in it }
        val contested = w.contested().state.map
        TestApp.game.client.store.update { it.copy(map = contested) }
        TestApp.settle()
        has("Kim")
        has("Lazarett")
        assertEquals(chosen, texts().first { "Einheiten" in it }, "die Auswahl bleibt")
    }

    @Test
    fun theForecastFollowsTheBossAndKeepsTheTroops() {
        val w = world(400)
        march(w)
        fun damage() = texts().single { "Schwächt den Boss" in it || "letzten Schlag" in it }
        val before = damage()
        val chosen = texts().first { "Einheiten" in it }
        server { it.copy(boss = it.boss!!.copy(unitsLeft = 100)) }
        assertEquals("Reicht für den letzten Schlag", damage(), "vorher: $before")
        assertEquals(chosen, texts().first { "Einheiten" in it }, "die Auswahl bleibt")
        assertTrue(Fmt.num(w.player.boss!!.copy(unitsLeft = 100).let { it.power * 100 / it.unitsAtStart }) in texts(), "auch die Kampfkraft des Gegners: ${texts()}")
    }

    @Test
    fun theTimeInTheTitleRuns() {
        march(world(400))
        fun time() = texts().first { it.startsWith("noch ") }
        val first = time()
        val end = System.currentTimeMillis() + 5_000
        while (time() == first && System.currentTimeMillis() < end) { Thread.sleep(100); TestApp.settle() }
        assertTrue(time() != first, "bleibt stehen bei $first")
    }

    // ---------------------------------------------------------------- Fight and forecast

    @Test
    fun theBattleBadgeLeavesTheFaceOfTheBossFree() = listOf(0.65f, 1f, 1.6f, 2.7f).forEach { scale ->
        assertTrue(battleBadgeY(MapObjectKind.BOSS, scale) - 24f * scale >= bossBarTop(scale), "verdeckt den Balken bei $scale")
        assertEquals(66f + 14f * scale, battleBadgeY(MapObjectKind.BASE, scale), 1e-3f, "sonst wie bisher")
    }

    /** The own best march, and with whom: the march dialog counts the hero as well. */
    @Test
    fun theTileNamesTheBestOwnMarchWithItsHero() {
        val w = world(400)
        TestApp.start(w.state, w::answer)
        TestApp.open { TileInfoDialog(it, BOSS.first, BOSS.second) }
        val b = w.player.boss!!
        val f = RULES.bossForecast(listOf(TroopCount(UnitType.INFANTRY, 1, 400)), w.player.bonuses(RULES) + Bonuses.hero(RULES.balance, HeroId.VIKTOR, 20), b.stats, b.unitsAtStart)!!
        has("Dein stärkster Marsch mit Herakles schwächt den Boss um etwa ${Fmt.percent(Math.round((f.damageMin + f.damageMax) / 2 * 100) / 100.0)}.")
    }

    // ---------------------------------------------------------------- Background

    /**
     * Android may throw away the graphics context of an app in the background. libGDX then rebuilds every frame buffer in a loop that never ends,
     * so none may be left when the app pauses.
     */
    @Test
    @Timeout(20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun noFrameBufferSurvivesThePause() {
        val game = TestApp.game
        val light = game.settings.light
        game.settings.light = LightMode.NIGHT
        TestApp.start(normalWorld.state, normalWorld::answer)
        (game.shownScreen as Screen).render(0.1f)
        TestApp.showMap()
        (game.shownScreen as Screen).render(0.1f)
        assertTrue(buffers() > 0, "nachts gibt es welche")
        game.pause()
        val left = buffers()
        // Before any check, otherwise a failure would leave the app asleep for the other tests.
        game.resume()
        TestApp.settle()
        assertEquals(0, left)
        GLFrameBuffer.invalidateAllFrameBuffers(Gdx.app)
        (game.shownScreen as Screen).render(0.1f)
        assertTrue(buffers() > 0, "danach ist das Licht wieder da")
        game.settings.light = light
        assertNull(TestApp.dialog)
    }

    private fun buffers(): Int = Regex("\\d+").findAll(GLFrameBuffer.getManagedStatus()).sumOf { it.value.toInt() }
}
