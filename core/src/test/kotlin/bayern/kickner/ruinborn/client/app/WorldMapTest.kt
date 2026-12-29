package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import com.badlogic.gdx.scenes.scene2d.ui.Button
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the app says about the ground of the map: roads, ruined houses, yards and special places (E-131 to E-135). */
class WorldMapTest {
    /** Everybody is at home, so nothing but the ground keeps the base from moving. */
    private val home = hugeWorld.with { it.copy(marches = emptyList()) }

    private fun open(at: Pair<Int, Int>, world: World = home): List<String> {
        TestApp.start(world.state, world::answer)
        TestApp.open { TileInfoDialog(it, at.first, at.second) }
        return texts()
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }
    private val relocate: Button? get() = TestApp.dialog!!.all().filterIsInstance<Button>().firstOrNull { b -> b.texts().any { it.shown() == "Hierher umziehen" } }

    @Test
    fun nobodyMovesOntoARoad() {
        val texts = open(ROAD_TILE)
        assertTrue("Straße" in texts && "Auf einer Straße kann keine Basis stehen." in texts, "$texts")
        assertTrue(relocate!!.isDisabled, "der Server würde es ablehnen")
    }

    @Test
    fun aRuinMakesRoomForABase() {
        val texts = open(HOUSE_TILE)
        assertTrue("Was hier steht, verschwindet, solange deine Basis hier ist." in texts, "$texts")
        TestApp.tap("Hierher umziehen")
        TestApp.tap("Ja")
        assertEquals("""POST /api/items/use {"item":"RELOCATE","count":1,"x":${HOUSE_TILE.first},"y":${HOUSE_TILE.second}}""", TestApp.sent.single().toString())
    }

    @Test
    fun openLandNeedsNoExplanation() {
        val texts = open(FREE_TILE)
        assertEquals(Tile.OPEN, WorldPlan.at(FREE_TILE.first, FREE_TILE.second))
        assertFalse(relocate!!.isDisabled)
        assertFalse(texts.any { "verschwindet" in it || "Straße" in it }, "$texts")
    }

    /** A server with its own outposts, beside the painted yards. */
    @Test
    fun theGroundAroundAnyOutpostStaysFree() {
        val outpost = MapObjectDto(99, MapObjectKind.OUTPOST, FREE_TILE.first + 1, FREE_TILE.second + 1, 2, site = 6)
        val w = World(home.state.copy(map = home.state.map.copy(objects = home.state.map.objects + (99L to outpost))), home.answers)
        val texts = open(FREE_TILE, w)
        assertTrue("Hier ist Platz für einen Außenposten." in texts, "$texts")
        assertTrue(relocate!!.isDisabled)
    }

    @Test
    fun nobodyMovesOntoTheTilesOfTheBoss() {
        val boss = MapObjectDto(99, MapObjectKind.BOSS, FREE_TILE.first + 1, FREE_TILE.second, 20)
        val texts = open(FREE_TILE, World(home.state.copy(map = home.state.map.copy(objects = home.state.map.objects + (99L to boss))), home.answers))
        assertTrue("Hier steht der Boss." in texts, "$texts")
        assertTrue(relocate!!.isDisabled)
    }

    @Test
    fun everyPlaceTellsWhatHappened() {
        val stories = WorldPlace.entries.map { place ->
            val texts = open(place.x to place.y)
            assertTrue(place.title in texts && "Was hier geschah" in texts, "$texts")
            assertEquals(null, relocate, "hier kann keine Basis stehen")
            texts[texts.indexOf("Was hier geschah") + 1]
        }
        assertEquals(WorldPlace.entries.size, stories.toSet().size, "jeder Ort hat seine eigene Geschichte")
        assertTrue(stories.all { it.length in 30..110 && it.endsWith(".") }, "$stories")
    }
}
