package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.GateMove
import bayern.kickner.ruinborn.client.render.gfx.GateSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.graphics.g2d.TextureRegion
import kotlin.math.cos
import kotlin.math.sin

/**
 * The two leaves of a gate. There is one flat picture of a leaf, laid onto a standing rectangle that turns, slides or rises. So the gate moves without
 * steps and needs hardly any room in the atlas. [scale] = pixels per unit of [region], whose middle is the hinge on the ground.
 */
class GateDoor(private val region: AtlasRegion, private val look: GateSprite, private val gate: GateLayout, private val scale: Float) {
    private val corners = FloatArray(20)
    private val length = look.half

    /** A corner of the rectangle that is drawn: where on the leaf, and where on the screen. */
    private fun corner(i: Int, along: Float, up: Float, x: Float, y: Float, z: Float, color: Float) {
        // The picture shows the leaf along x, in the same projection as everything else.
        val px = region.originalWidth / 2f + Iso.screenX(along, 0f) * scale - region.offsetX
        val py = region.originalHeight / 2f + (Iso.screenY(along, 0f) + up * RISE) * scale - region.offsetY
        val w = region.texture.width.toFloat()
        val h = region.texture.height.toFloat()
        corners[i * 5] = Iso.screenX(x, y)
        corners[i * 5 + 1] = Iso.screenY(x, y) + z * RISE
        corners[i * 5 + 2] = color
        corners[i * 5 + 3] = (region.regionX + px) / w
        corners[i * 5 + 4] = (region.regionY + region.regionHeight - py) / h
    }

    /** Draws the [left] or the right leaf. [open] = 0 to 1. */
    fun draw(batch: Batch, white: TextureRegion, left: Boolean, open: Float) {
        val side = if (left) 1f else -1f
        val hx = (gate.from + gate.to) / 2 - side * length
        val hy = gate.y - look.back
        val a = if (look.move == GateMove.SWING) open * WIDE else 0f
        val dx = side * cos(a)
        val dy = -sin(a)
        // What of the leaf is to be seen, and how far it is moved. A sliding one disappears in the pillar, a rising one behind the beam.
        val slide = if (look.move == GateMove.SLIDE) open * length else 0f
        val from = (slide - (PILLAR - look.half)).coerceAtLeast(0f)
        val lift = if (look.move == GateMove.LIFT) open * (look.height - TIPS) else 0f
        fun x(along: Float) = hx + dx * (along - slide)
        fun y(along: Float) = hy + dy * (along - slide)

        // The sun stands to the front left, so its shadow falls into the yard.
        val dark = Color.toFloatBits(0.05f, 0.05f, 0.06f, 0.30f * if (look.move == GateMove.SWING) 1f else 1f - open)
        val high = look.height / TILE_LENGTH
        val u = (white.u + white.u2) / 2
        val v = (white.v + white.v2) / 2
        fun shadow(i: Int, along: Float, up: Float) {
            val sx = x(along) - up * high * SUN_X
            val sy = y(along) - up * high * SUN_Y
            corners[i * 5] = Iso.screenX(sx, sy)
            corners[i * 5 + 1] = Iso.screenY(sx, sy)
            corners[i * 5 + 2] = dark
            corners[i * 5 + 3] = u
            corners[i * 5 + 4] = v
        }
        val foot = lift / look.height
        shadow(0, from, foot)
        shadow(1, length, foot)
        shadow(2, length, 1f)
        shadow(3, from, 1f)
        batch.draw(white.texture, corners, 0, corners.size)

        // Turned to the side it gets less sun.
        val c = 1f - 0.36f * sin(a)
        val color = Color.toFloatBits(c, c, c, 1f)
        corner(0, from, 0f, x(from), y(from), lift, color)
        corner(1, length, 0f, x(length), y(length), lift, color)
        corner(2, length, look.height - lift, x(length), y(length), look.height, color)
        corner(3, from, look.height - lift, x(from), y(from), look.height, color)
        batch.draw(region.texture, corners, 0, corners.size)
    }

    companion object {
        /** Units on the screen for one unit of height, and units along the edge of a tile. As in `tools/sprites/iso3d.py`. */
        const val RISE = 0.8660254f
        const val TILE_LENGTH = 90.51f

        /** An open leaf stands almost at a right angle to the wall. */
        private const val WIDE = 1.5f

        /** Middle of the pillars of a fortress beside the middle of the gate, in tiles. */
        private const val PILLAR = 1.5f

        /** So much of a portcullis can still be seen when it is up, in units. */
        private const val TIPS = 12f
        private const val SUN_X = 0.3f / 1.1f
        private const val SUN_Y = 0.7f / 1.1f
    }
}
