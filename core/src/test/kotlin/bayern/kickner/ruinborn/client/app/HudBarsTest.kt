package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.GuideDialog
import bayern.kickner.ruinborn.client.dialog.ShieldDialog
import bayern.kickner.ruinborn.client.dialog.TasksDialog
import bayern.kickner.ruinborn.client.screen.VIRTUAL_H
import bayern.kickner.ruinborn.client.screen.VIRTUAL_W
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.Hud
import bayern.kickner.ruinborn.client.ui.SafeArea
import bayern.kickner.ruinborn.shared.dto.IncomingDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.MarchKind
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Lean bars (E-169): one line at the top, on the map nothing but the world, and rewards only as long as there are some. */
class HudBarsTest {
    private fun start(map: Boolean, change: (PlayerState) -> PlayerState = { it }) {
        val w = normalWorld.with { change(it.copy(incoming = emptyList(), protectionUntil = 0, shieldUntil = 0, offlineUntil = 0)) }
        TestApp.start(w.state, w::answer)
        if (map) TestApp.showMap()
    }

    private fun quiet(p: PlayerState) = p.copy(daily = p.daily.map { it.copy(progress = 0) }, achievements = p.achievements.map { it.copy(claimed = it.completed) })
    private fun texts() = TestApp.stage.root.texts().map { it.shown() }.toList()
    private fun label(text: String): Label = TestApp.stage.root.texts().first { it.shown() == text }
    private fun Actor.box(): Rectangle = localToStageCoordinates(Vector2(0f, 0f)).let { Rectangle(it.x, it.y, width, height) }
    private fun named(name: String): Actor? = TestApp.stage.root.all().firstOrNull { it.name == name }

    @Test
    fun theMapShowsOnlyTheFourValues() {
        start(map = true, ::quiet)
        assertContains(texts(), "Macht")
        listOf("Kein Schutz", "Nächstes Ziel", "HQ Stufe 5", "Umzug").forEach { assertFalse(it in texts(), "$it: ${texts()}") }
        assertTrue(listOf("Märsche", "Späher").all { t -> texts().any { it.startsWith(t) } })
        assertEquals(null, named("gift"))
    }

    @Test
    fun theBaseHasGoalAndProtectionInOneSlimLine() {
        start(map = false)
        assertEquals(label("HQ Stufe 5").box().y, label("Kein Schutz").box().y, 0.5f)
        assertFalse("Nächstes Ziel" in texts() || "Schild aktivieren" in texts())
        TestApp.tap("Kein Schutz")
        assertIs<ShieldDialog>(TestApp.dialog)
        start(map = false)
        TestApp.tap("Macht")
        assertIs<GuideDialog>(TestApp.dialog)
        start(map = false) { it.copy(shieldUntil = System.currentTimeMillis() + 7_200_000) }
        assertTrue(texts().any { it.startsWith("Schutz ") }, "${texts()}")
    }

    /** The largest numbers, in the narrowest place there is: a phone with round corners. */
    @Test
    fun fourValuesFit() = listOf(999_949_999L, 9_900_000_000L).forEach { n ->
        for (map in listOf(false, true)) for (safe in listOf(SafeArea(), SafeArea(top = 60f, bottom = 40f, side = SafeArea.SIDE))) {
            val w = normalWorld.with { p -> p.copy(power = n, resources = p.resources.map { it.copy(amount = n, capacity = n * 2, perHour = 999_949) }) }
            TestApp.start(w.state, w::answer)
            val stage = Stage(ExtendViewport(VIRTUAL_W, VIRTUAL_H))
            Hud(TestApp.game, stage, map).apply { update(w.state); setSafeArea(safe) }
            stage.act(1f)
            stage.draw()
            val values = stage.root.texts().filter { it.shown() == Fmt.num(n) }.map { l -> l.box().also { it.width = l.prefWidth } }.toList()
            assertEquals(4, values.size, "$map $safe")
            values.zipWithNext().forEach { (a, b) -> assertTrue(b.x - (a.x + a.width) >= 36f + 6f + 8f, "$n: ${a.x + a.width} bis ${b.x}") }
            assertTrue(values.last().let { it.x + it.width } <= VIRTUAL_W - 12f - safe.side)
        }
    }

    @Test
    fun aFullWarehouseIsSaidShortly() {
        start(map = true) { p -> p.copy(resources = p.resources.map { it.copy(amount = it.capacity) }) }
        assertEquals(3, texts().count { it == "voll" })
        start(map = true) { p -> p.copy(resources = p.resources.map { it.copy(amount = 5, perHour = 13_700) }) }
        assertEquals(3, texts().count { it == "+13,7k" })
    }

    @Test
    fun theGiftIsThereAsLongAsSomethingWaits() {
        for (map in listOf(false, true)) {
            start(map, ::quiet)
            assertEquals(null, named("gift"))
            start(map)
            val gift = named("gift")!!.box()
            if (map) {
                val home = named("home")!!.box()
                assertEquals(10f, gift.y - (home.y + home.height), 0.5f)
                assertEquals(home.x, gift.x, 0.5f)
            }
            assertTrue(gift.width >= 80f && gift.height >= 80f)
            named("gift")!!.let { g -> TestApp.tap(g.asGroup().texts().single().shown()) }
            assertIs<TasksDialog>(TestApp.dialog)
        }
    }

    @Test
    fun anAttackOnTheBaseLeadsToTheShields() = listOf(false, true).forEach { map ->
        start(map) { it.copy(incoming = listOf(IncomingDto(91, "Kim", MarchKind.ATTACK, System.currentTimeMillis() + 600_000)), emergencyRecallAt = 0) }
        TestApp.tap(texts().first { it.startsWith("Achtung:") })
        assertIs<ShieldDialog>(TestApp.dialog)
        TestApp.dialog!!.close()
        // The button in the same banner only does its own job.
        TestApp.tap("Alle zurückbeordern")
        assertEquals("Notfall-Rückruf", TestApp.dialog!!.texts().first().shown())
        assertEquals(1, TestApp.game.openDialogs.size)
    }

    private fun Actor.asGroup() = this as com.badlogic.gdx.scenes.scene2d.Group

    /** After logging out nothing of the old account waits any more. */
    @Test
    fun theGiftGoesWithTheAccount() {
        start(map = false)
        assertTrue(named("gift") != null)
        TestApp.game.client.store.update { GameState(loggedIn = true) }
        assertEquals(null, named("gift"))
        TestApp.settle()
    }
}
