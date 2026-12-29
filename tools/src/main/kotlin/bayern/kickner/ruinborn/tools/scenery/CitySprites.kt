package bayern.kickner.ruinborn.tools.scenery

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** A picture of `tools/sprites` that stands on the map. The anchor is the middle of its [footprint] × [footprint] tiles, from the top left, in pixels. */
class CitySprite(root: File, json: JsonValue, folder: String) {
    val name: String = json.getString("name")
    val region: String = json.getString("region")
    val footprint = json.getInt("footprint", 3)
    val small = json.getBoolean("small", false)
    val scale = json.getDouble("scale")
    val image: BufferedImage by lazy { ImageIO.read(File(root, "$folder$region${if (folder == RAW) "_0" else ""}.png")) }
    val anchorX = json.getDouble("ax")
    val anchorY = json.getDouble("h") - json.getDouble("ay")

    /** Units it stands up above the middle of its tiles. */
    val height get() = anchorY / scale

    /**
     * How much of a box is covered, 0 to 1. The box is given in units from the middle of the footprint, x to the right and y down.
     */
    fun covers(x0: Double, y0: Double, x1: Double, y1: Double): Double {
        val left = (anchorX + x0 * scale).toInt()
        val top = (anchorY + y0 * scale).toInt()
        val right = (anchorX + x1 * scale).toInt()
        val bottom = (anchorY + y1 * scale).toInt()
        var sum = 0L
        for (y in maxOf(0, top) until minOf(image.height, bottom)) for (x in maxOf(0, left) until minOf(image.width, right)) sum += image.getRGB(x, y) ushr 24
        return sum / 255.0 / ((right - left) * (bottom - top))
    }

    companion object {
        const val RAW = "assets-raw/sprites/"
    }
}

/** The pictures of the city, by kind and variant, and those of outposts and special places. */
class CitySprites(root: File) {
    private val json = JsonReader().parse(FileHandle(File(root, "tools/sprites/sprites.json")))
    val city: List<CitySprite> = json["city"].map { CitySprite(root, it, CitySprite.RAW) }
    val places: List<CitySprite> = json["places"].map { CitySprite(root, it, "assets/") }

    /** While the zombies hold them and while an alliance does. */
    val outposts: Map<String, List<CitySprite>> =
        json["outposts"].associate { o -> o.getString("name") to listOf("ruin", "held").map { CitySprite(root, o[it].apply { addChild("name", JsonValue(o.getString("name"))) }, "assets/") } }

    fun variants(kind: String): List<CitySprite> = city.filter { it.name == kind || it.name.matches(Regex("${kind}_\\d+")) }
        .also { require(it.isNotEmpty()) { "Kein Bild für $kind" } }

    fun first(kind: String): CitySprite = variants(kind).first()
}
