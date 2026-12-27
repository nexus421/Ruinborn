package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.InventoryDialog
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.model.ItemId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Supply chests can be opened one by one, per size, per resource and all together (E-77, E-97). */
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
    fun opensAllChestsOfTheChosenSize() {
        open(*food, wood)
        TestApp.tap("Alle", near = "3× 1.000")
        assertEquals(listOf("""POST /api/items/use {"item":"RES_FOOD_1K","count":3}"""), sent())
    }

    /** With a single chest "all of this size" would do the same as the button beside it. */
    @Test
    fun offersAllOfASizeOnlyForSeveralChests() {
        open(ItemCount(ItemId.RES_FOOD_1K, 1), ItemCount(ItemId.RES_FOOD_10K, 2))
        assertEquals(1, TestApp.dialog!!.texts().count { it.shown() == "Alle" })
    }

    /** The buttons must leave enough room for the number of chests. */
    @Test
    fun manyChestsStayOnOneLine() {
        open(ItemCount(ItemId.RES_FOOD_1K, 9999), ItemCount(ItemId.RES_FOOD_100K, 123456))
        val sizes = TestApp.dialog!!.texts().filter { "× " in it.shown() }
        assertEquals(2, sizes.size)
        sizes.forEach { assertTrue(it.height <= it.style.font.lineHeight, "„${it.shown()}“ braucht mehrere Zeilen") }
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
