package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.InventoryDialog
import bayern.kickner.ruinborn.client.ui.researchWaits
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.ResearchDto
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Tech
import com.badlogic.gdx.scenes.scene2d.ui.Button
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The number on "Mehr" says the same on the base and on the map, and disappears once the player has looked. */
class NewsCounterTest {
    private fun player(count: Int): PlayerState = normalWorld.player.copy(
        items = listOf(ItemCount(ItemId.SPEED_5M, count)), daily = emptyList(), achievements = emptyList(), openChatReports = 0,
    )

    /** The number on "Mehr" of the screen that is shown, `null` without one. */
    private fun number(): String? = TestApp.stage.root.texts().first { it.shown() == "Mehr" }.let { more ->
        generateSequence(more.parent) { it.parent }.first { it is Button }.texts().map { it.shown() }.firstOrNull { it != "Mehr" }
    }

    private fun lookAtInventory() = TestApp.open { InventoryDialog(it) }.close().also { TestApp.settle() }

    /** The player knows everything, then another item arrives. */
    @BeforeTest
    fun somethingNew() {
        val world = normalWorld.with { player(1) }
        TestApp.start(world.state, world::answer)
        lookAtInventory()
        TestApp.game.client.store.update { it.copy(player = player(2)) }
        TestApp.settle()
    }

    @Test
    fun showsNewItemsOnBothScreens() {
        assertEquals("1", number())
        TestApp.showMap()
        assertEquals("1", number())
    }

    /** The base shows a free lab in its own place already (E-81). */
    @Test
    fun aFreeLabIsNoNews() {
        val world = normalWorld.with { player(1).copy(timers = emptyList(), research = Tech.entries.map { ResearchDto(it, 0) }) }
        assertTrue(world.player.researchWaits(RULES), "sonst prüft der Test nichts")
        TestApp.start(world.state, world::answer)
        lookAtInventory()
        assertEquals(null, number())
        TestApp.showMap()
        assertEquals(null, number())
    }

    @Test
    fun lookingInTheBaseClearsTheMapAsWell() {
        lookAtInventory()
        assertEquals(null, number())
        TestApp.showMap()
        assertEquals(null, number())
    }

    @Test
    fun lookingOnTheMapClearsTheBaseAsWell() {
        TestApp.showMap()
        lookAtInventory()
        assertEquals(null, number())
        TestApp.showBase()
        assertEquals(null, number())
    }
}
