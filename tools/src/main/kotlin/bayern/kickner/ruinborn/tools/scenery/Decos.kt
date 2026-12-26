package bayern.kickner.ruinborn.tools.scenery

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.utils.JsonReader
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Decoration sprites of `tools/sprites`, for things that are painted into the ground. */
class Decos(root: File) {
    private class Deco(val image: BufferedImage, val anchorX: Double, val anchorY: Double, val scale: Double)

    private val all: Map<String, Deco> = JsonReader().parse(FileHandle(File(root, "tools/sprites/sprites.json")))["decos"].associate {
        val image = ImageIO.read(File(root, "assets-raw/sprites/${it.getString("region")}_0.png"))
        it.getString("name") to Deco(image, it.getDouble("ax"), image.height - it.getDouble("ay"), it.getDouble("scale"))
    }

    /** Draws [name] with its foot at tile ([x], [y]). The transform must be in screen units. */
    fun draw(paint: Paint, name: String, x: Double, y: Double, size: Double) {
        val d = all.getValue(name)
        val k = size / d.scale
        val p = iso(x, y)
        paint.image(d.image, p.x - d.anchorX * k, p.y - d.anchorY * k, k)
    }
}
