package bayern.kickner.ruinborn.client.app

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import java.awt.image.BufferedImage
import java.lang.reflect.Proxy
import javax.imageio.ImageIO

/**
 * One picture a renderer draws: the part ([u], [v], [w], [h]) of a texture in a rectangle of the screen. [name] is the region in its atlas, or the
 * file of a picture that has one of its own.
 */
class Shot(
    val name: String, val texture: Texture, val color: Color, val left: Float, val bottom: Float, val width: Float, val height: Float,
    val u: Int, val v: Int, val w: Int, val h: Int, val region: TextureAtlas.AtlasRegion?,
) {
    val file: String get() = texture.toString()

    /** Whether something solid is drawn at this point of the screen. */
    fun solid(px: Float, py: Float): Boolean {
        val i = ((px - left) / width * w).toInt()
        val j = ((bottom + height - py) / height * h).toInt()
        return px >= left && py >= bottom && i in 0 until w && j in 0 until h && image(texture).getRGB(u + i, v + j) ushr 24 > 200
    }

    override fun toString() = "$name bei %.0f/%.0f".format(left, bottom)

    private companion object {
        val images = HashMap<String, BufferedImage>()
        fun image(t: Texture) = images.getOrPut(t.toString()) { Gdx.files.internal(t.toString()).read().use { ImageIO.read(it) } }
    }
}

/** Keeps everything a renderer hands to the graphics card, in the order it is drawn. Bare triangles are left out. */
class RecordedBatch {
    val shots = mutableListOf<Shot>()
    private val color = Color(Color.WHITE)

    val batch: Batch = Proxy.newProxyInstance(Batch::class.java.classLoader, arrayOf(Batch::class.java)) { _, m, args ->
        when (m.name) {
            "setColor" -> if (args.size == 1) color.set(args[0] as Color) else color.set(args[0] as Float, args[1] as Float, args[2] as Float, args[3] as Float)
            "draw" -> if (args[1] is Float) record(args)
        }
        when (m.name) {
            "getColor" -> color
            "getPackedColor" -> color.toFloatBits()
            "isBlendingEnabled", "isDrawing" -> true
            else -> null
        }
    } as Batch

    private fun record(args: Array<Any?>) {
        // With a rotation there are two numbers for its center before the size.
        val rotated = args.size == 10
        val (x, y) = (1..2).map { args[it] as Float }
        val (w, h) = (if (rotated) 5..6 else 3..4).map { args[it] as Float }
        val c = Color(color)
        when (val r = args[0]) {
            is TextureRegion -> {
                val named = r as? TextureAtlas.AtlasRegion
                shots += Shot(named?.name ?: "?", r.texture ?: return, c, x, y, w, h, r.regionX, r.regionY, r.regionWidth, r.regionHeight, named)
            }
            is Texture -> {
                val source = if (args.size == 11) (5..8).map { args[it] as Int } else listOf(0, 0, r.width, r.height)
                shots += Shot("$r".substringBeforeLast('.'), r, c, x, y, w, h, source[0], source[1], source[2], source[3], null)
            }
        }
    }
}
