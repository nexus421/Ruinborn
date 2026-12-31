package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.shared.siege.FIELD_W
import kotlin.math.min

/**
 * Where the field is on the stage, in its units with y going up. It is as large as the room between the bars allows and stands on the lower edge,
 * what is left over is landscape. Rows of the field count from top to bottom, whole numbers are the middles of the tiles.
 */
class FieldView(val left: Float, val bottom: Float, val width: Float, val height: Float) {
    val tile = min(width / FIELD_W, height / ROWS)
    private val x0 = left + (width - FIELD_W * tile) / 2 + tile / 2
    private val y0 = bottom + (ROWS - 0.5f) * tile

    fun x(tx: Float) = x0 + tx * tile
    fun y(ty: Float) = y0 - ty * tile
    fun tileX(x: Float) = (x - x0) / tile
    fun tileY(y: Float) = (y0 - y) / tile

    /** The same place for the painted ground. [density] = pixels per unit, less if the picture would get larger than a texture may be. */
    fun pixels(density: Float): SiegeView {
        val d = min(density, MAX_SIDE / maxOf(width, height))
        return SiegeView((width * d).toInt(), (height * d).toInt(), tile * d, (x0 - left) * d, (bottom + height - y0) * d)
    }

    companion object {
        /** The rows of the field and a strip of the wall. */
        const val ROWS = 13.75f
        private const val MAX_SIDE = 2048f
    }
}
