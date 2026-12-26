package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.InventoryDialog
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.model.ItemId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Supply chests can be opened one by one, per resource and all together (E-77). */
class InventoryTest {
    private fun open(vararg items: ItemCount) {
        val world = normalWorld.with { it.copy(items = items.toList()) }
        TestApp.start(world.state, world::answer)
        TestApp.open { InventoryDialog(it) }
    }

    private fun sent() = TestApp.sent.map { it.toString() }

    private val food = arrayOf(ItemCount(ItemId.RES_FOOD_1K, 3), ItemCount(ItemId.RES_FOOD_10K, 2))
    private val wood = ItemCount(ItemId.RES_WOOD_1K, 5)

    @Test
    fun opensOneChestOfTheChosenSize() {
        open(*food, wood)
        TestApp.tap("1 öffnen", near = "3× 1.000")
        assertEquals(listOf("""POST /api/items/use {"item":"RES_FOOD_1K","count":1}"""), sent())
    }

    @Test
    fun opensAllChestsOfOneResource() {
        open(*food, wood)
        TestApp.tap("Alle öffnen", near = "Holz")
        assertEquals(listOf("""POST /api/items/open-chests {"resource":"WOOD"}"""), sent())
    }

    @Test
    fun opensAllChestsAtOnce() {
        open(*food, wood)
        TestApp.tap("Alle Kisten öffnen")
        assertEquals(listOf("POST /api/items/open-chests {}"), sent())
    }

    @Test
    fun everySizeHasItsOwnButton() {
        open(*ItemId.entries.filter { it.isChest }.map { ItemCount(it, 2) }.toTypedArray())
        assertEquals(18, TestApp.dialog!!.texts().count { it.shown() == "1 öffnen" })
    }

    /** With a single resource "all" and "all of this resource" would be the same button twice. */
    @Test
    fun offersAllAtOnceOnlyForSeveralResources() {
        open(*food)
        assertTrue(TestApp.dialog!!.texts().none { it.shown() == "Alle Kisten öffnen" })
    }
}
