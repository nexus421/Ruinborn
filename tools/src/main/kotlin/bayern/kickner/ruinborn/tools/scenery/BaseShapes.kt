package bayern.kickner.ruinborn.tools.scenery

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Pixels per unit of the sprites. */
const val SPRITE_PX = 2.0

/** Number of variants per kind and direction of a wall segment. Even and odd ones alternate, odd ones have a buttress. As in base_shapes.py. */
const val WALL_VARIANTS = 8

/** All pictures of a folder by name. */
fun pictures(dir: File): Map<String, BufferedImage> = dir.listFiles { f -> f.extension == "png" }.orEmpty().sorted().associate { it.nameWithoutExtension to ImageIO.read(it) }
    .also { require(it.isNotEmpty()) { "$dir ist leer, zuerst tools/sprites/generate.py ausführen" } }
