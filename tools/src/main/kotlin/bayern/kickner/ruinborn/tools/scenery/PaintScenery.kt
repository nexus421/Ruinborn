package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.tools.atlasSettings
import bayern.kickner.ruinborn.tools.strip
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.tools.texturepacker.TexturePacker
import com.badlogic.gdx.utils.JsonReader
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Paints the landscape of the base and the world map and the wall with its towers (E-72).
 * Input: `assets/base_layout.json`, the balance values and the decoration sprites of `tools/sprites`.
 * Output: `assets/base/` and `assets/world/`. The result only depends on the input, never on the time.
 */
fun main() {
    val root = File(".").absoluteFile
    val layout = BaseLayout.load(root)
    val decos = Decos(root)
    val base = File(root, "assets/base").fresh()
    val world = File(root, "assets/world").fresh()

    val jobs = buildList<() -> Unit> {
        Stage.entries.forEach { stage ->
            add {
                val ground = BaseGround(layout, decos, stage).paint()
                writeTiles(ground, base, "ground-${stage.number}", BASE_CHUNK_W, BASE_CHUNK_H, 0.88f)
                File(base, "stage-${stage.number}.json").writeText(BaseStageData(layout, stage).json())
            }
        }
        add { pack(baseShapes(), File(root, "tools/build/scenery/base"), base, "base") }
        add {
            val sites = JsonReader().parse(FileHandle(File(root, "shared/balance/balance.json")))["outposts"]["sites"]
            val scenery = WorldScenery(sites.map { P(it.getDouble("x"), it.getDouble("y")) })
            val ground = scenery.ground()
            writeTiles(ground, world, "ground", WORLD_CHUNK, WORLD_CHUNK, 0.88f) { col, row -> onMap(ground, col, row) }
            File(world, "tiles.txt").writeText(world.list()!!.filter { it.startsWith("ground-") }.sorted().joinToString("\n"))
            writeJpg(shrink(ground, OVERVIEW), File(world, "overview.jpg"), 0.88f)
            File(world, "scatter.bin").writeBytes(scenery.scatter())
            ImageIO.write(WorldScenery.detail(), "png", File(world, "detail.png"))
        }
    }
    jobs.parallelStream().forEach { it() }
    listOf(base, world).forEach { dir -> println("${dir.name}: ${dir.listFiles()!!.size} Dateien, ${dir.walk().sumOf { it.length() } / 1024} KB") }
}

/** Size of a ground tile of the base in pixels, 3 × 2 tiles in total. */
const val BASE_CHUNK_W = 1040
const val BASE_CHUNK_H = 1070

/** The whole map in one small picture. The client shows it until the sharp tiles are loaded. */
const val OVERVIEW = 8

fun File.fresh(): File {
    deleteRecursively()
    mkdirs()
    return this
}

/** Chunks that only show the darkness beyond the map are left out. */
private fun onMap(img: BufferedImage, col: Int, row: Int): Boolean {
    for (y in row * WORLD_CHUNK until minOf(img.height, (row + 1) * WORLD_CHUNK) step 16) {
        for (x in col * WORLD_CHUNK until minOf(img.width, (col + 1) * WORLD_CHUNK) step 16) if (img.getRGB(x, y) != DARKNESS.rgb) return true
    }
    return false
}

private fun shrink(img: BufferedImage, factor: Int): BufferedImage {
    val small = BufferedImage(img.width / factor, img.height / factor, BufferedImage.TYPE_INT_RGB)
    small.createGraphics().drawImage(img.getScaledInstance(small.width, small.height, Image.SCALE_AREA_AVERAGING), 0, 0, null)
    return small
}

private fun pack(images: Map<String, BufferedImage>, raw: File, out: File, name: String) {
    raw.fresh()
    images.forEach { (file, img) -> ImageIO.write(img, "png", File(raw, "$file.png")) }
    TexturePacker.process(atlasSettings().apply { strip() }, raw.path, out.path, name)
}
