package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.shared.model.Resource

/** What somebody does who gathers on a field: his tool, where he stands on the tile and where he looks, so that he hits something (E-149). */
enum class FieldWork(val action: UnitAction, val x: Float, val y: Float, val yaw: Float) {
    /** Between two rows, he weeds the next gap. */
    ACRE(UnitAction.HOE, 0.62f, 0.27f, 90f),

    /** In front of the block that `field` in `tools/sprites/world.py` puts there. */
    WOOD(UnitAction.CHOP, 0.80f, 0.62f, 90f),

    /** In front of the heap. */
    SCRAP(UnitAction.WORK, 0.99f, 0.50f, 180f),
    ;

    companion object {
        fun of(r: Resource?): FieldWork = when (r) {
            Resource.FOOD -> ACRE
            Resource.WOOD -> WOOD
            Resource.STEEL, null -> SCRAP
        }
    }
}
