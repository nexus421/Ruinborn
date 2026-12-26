package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.fillGround
import bayern.kickner.ruinborn.client.state.TerritoryTile
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion

/** Held land on the map: a light tint and a dashed line where it ends or meets another alliance. */
class TerritoryBorders(tiles: Map<Pair<Int, Int>, TerritoryTile>) {
    /** One tile with the sides that need a line: left, right, top and bottom in tile coordinates. */
    class Tile(val x: Int, val y: Int, val holder: Long?, val x0: Boolean, val x1: Boolean, val y0: Boolean, val y1: Boolean)

    val tiles: List<Tile> = tiles.map { (pos, t) ->
        val (x, y) = pos
        val holder = t.outpost.allianceId
        fun open(nx: Int, ny: Int) = tiles[nx to ny]?.outpost?.allianceId != holder
        Tile(x, y, holder, open(x - 1, y), open(x + 1, y), open(x, y - 1), open(x, y + 1))
    }

    fun draw(batch: Batch, white: TextureRegion, visible: (Int, Int) -> Boolean, color: (Long?) -> Color) {
        tiles.forEach { t ->
            if (visible(t.x, t.y).not()) return@forEach
            val c = color(t.holder)
            val x = t.x.toFloat()
            val y = t.y.toFloat()
            batch.fillGround(white, x, y, x + 1, y + 1, Color.toFloatBits(c.r, c.g, c.b, TINT))
            val line = Color.toFloatBits(c.r, c.g, c.b, 0.95f)
            for (i in 0 until DASHES) {
                val a = (i + 0.2f) / DASHES
                val b = (i + 0.8f) / DASHES
                if (t.x0) batch.fillGround(white, x, y + a, x + LINE, y + b, line)
                if (t.x1) batch.fillGround(white, x + 1 - LINE, y + a, x + 1, y + b, line)
                if (t.y0) batch.fillGround(white, x + a, y, x + b, y + LINE, line)
                if (t.y1) batch.fillGround(white, x + a, y + 1 - LINE, x + b, y + 1, line)
            }
        }
    }

    private companion object {
        const val DASHES = 2
        const val LINE = 0.075f
        const val TINT = 0.13f
    }
}
