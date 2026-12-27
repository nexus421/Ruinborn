package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.MarchActionDialog
import bayern.kickner.ruinborn.client.dialog.QueueDialog
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.client.ui.marchIcon
import bayern.kickner.ruinborn.client.ui.resourceSprite
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The list of marches and the march itself say what is gathered (E-86). In the test world [FIELD] is a field with steel. */
class GatherMarchTest {
    private fun march(state: MarchState, to: Pair<Int, Int> = FIELD, kind: MarchKind = MarchKind.GATHER): MarchDto =
        normalWorld.player.marches.first { it.id == GATHER_MARCH }.copy(kind = kind, state = state, toX = to.first, toY = to.second)

    /** The title of [m] in the list and in its own dialog, both have to be the same. */
    private fun assertTitle(expected: String, m: MarchDto) {
        val world = normalWorld.with { it.copy(marches = listOf(m)) }
        listOf(TestApp.game.let { QueueDialog(it, QueueKind.MARCHES) }, MarchActionDialog(TestApp.game, m.id)).forEach { d ->
            TestApp.start(world.state, world::answer)
            val texts = TestApp.open { d }.texts().map { it.shown() }
            assertTrue(expected in texts, "„$expected“ fehlt: $texts")
        }
    }

    @Test
    fun onTheField() = assertTitle("Sammelt Stahl", march(MarchState.GATHERING))

    @Test
    fun onTheWayToTheField() = assertTitle("Stahl sammeln (43, 41)", march(MarchState.OUTBOUND))

    /** The map may not be loaded yet, or the field is gone. */
    @Test
    fun anUnknownFieldChangesNothing() {
        assertTitle("Sammelt", march(MarchState.GATHERING, FREE_TILE))
        assertTitle("Sammeln (${FREE_TILE.first}, ${FREE_TILE.second})", march(MarchState.OUTBOUND, FREE_TILE))
    }

    /** Somebody may also march to a field to attack who gathers there. */
    @Test
    fun otherMarchesKeepTheirTitle() {
        assertTitle("Angriff (43, 41)", march(MarchState.OUTBOUND, kind = MarchKind.ATTACK))
        assertTitle("Rückweg", march(MarchState.RETURNING))
    }

    @Test
    fun theIconShowsTheResource() {
        val map = normalWorld.state.map
        assertEquals(resourceSprite(Resource.STEEL), marchIcon(march(MarchState.GATHERING), map))
        assertEquals(resourceSprite(Resource.STEEL), marchIcon(march(MarchState.OUTBOUND), map))
        assertEquals(IconSprite.CRATE, marchIcon(march(MarchState.GATHERING, FREE_TILE), map))
        assertEquals(IconSprite.SWORD, marchIcon(march(MarchState.OUTBOUND, kind = MarchKind.ATTACK), map))
    }
}
