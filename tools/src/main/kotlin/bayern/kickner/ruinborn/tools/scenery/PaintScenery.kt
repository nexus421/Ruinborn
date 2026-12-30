package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.tools.AtlasPart
import bayern.kickner.ruinborn.tools.atlasSettings
import bayern.kickner.ruinborn.tools.mergeAtlases
import bayern.kickner.ruinborn.tools.strip
import com.badlogic.gdx.tools.texturepacker.TexturePacker
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.hypot

/**
 * Paints the landscape of the base and the world map and the wall with its towers (E-72).
 * Input: `assets/base_layout.json`, the balance values and the decoration sprites of `tools/sprites`.
 * Output: `assets/base/` and `assets/world/`. The result only depends on the input, never on the time.
 */
fun main() {
    val root = File(".").absoluteFile
    val layout = BaseLayout.load(root)
    val decos = Decos(root)
    val surface = Surface(root)
    val base = File(root, "assets/base").fresh()
    val world = File(root, "assets/world").fresh()

    val shapes = File(root, "assets-raw/base")
    val jobs = buildList<() -> Unit> {
        Stage.entries.forEach { stage ->
            add {
                val data = BaseStageData(layout, stage)
                File(base, "stage-${stage.number}.json").writeText(data.json())
                pack(data.pictures.map { File(shapes, "$it.png") }, File(root, "tools/build/scenery/${stage.number}"), base, "walls-${stage.number}")
            }
            add {
                val ground = BaseGround(layout, decos, stage, surface).paint()
                writeTiles(ground, base, "ground-${stage.number}", BASE_CHUNK_W, BASE_CHUNK_H, 0.88f)
            }
        }
        add { File(base, "fortress.json").writeText(fortressData(layout)) }
        add {
            val sprites = CitySprites(root)
            val city = CityPlan(sprites)
            val waters = Waters(city)
            val scenery = WorldScenery(city, surface, waters)
            WorldScatter(scenery, city, sprites).let {
                File(world, "scatter.bin").writeBytes(it.bytes())
                File(world, "scatter.txt").writeText(it.kinds())
            }
            File(world, "water.txt").writeText(waters.text())
            tilePlan(root, city, sprites)
            val fine = scenery.ground()
            val ground = shrink(fine, 2)
            writeTiles(ground, world, "ground", WORLD_CHUNK, WORLD_CHUNK, 0.88f) { col, row -> onMap(ground, col, row) }
            soften(fine, ground)
            writeTiles(fine, world, "fine", WORLD_CHUNK, WORLD_CHUNK, 0.74f) { col, row -> hasDetails(col, row) }
            listOf("ground" to "tiles", "fine" to "fine").forEach { (kind, list) ->
                File(world, "$list.txt").writeText(world.list()!!.filter { it.startsWith("$kind-") }.sorted().joinToString("\n"))
            }
            writeJpg(shrink(ground, OVERVIEW), File(world, "overview.jpg"), 0.88f)
            ImageIO.write(WorldScenery.detail(), "png", File(world, "detail.png"))
        }
    }
    jobs.parallelStream().forEach { it() }
    // One list for the walls of all stages. The app loads only the page of the stage it shows.
    val lists = Stage.entries.map { File(base, "walls-${it.number}.atlas") }
    mergeAtlases(File(base, "base.atlas"), lists.map { AtlasPart(it) })
    lists.forEach { it.delete() }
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

/** Walls, towers and small things of one stage on a page of their own. The point on the ground is the middle of every picture, the packer keeps the offset. */
private fun pack(pictures: List<File>, raw: File, out: File, name: String) {
    raw.fresh()
    pictures.forEach { it.copyTo(File(raw, it.name)) }
    TexturePacker.process(atlasSettings().apply { strip() }, raw.path, out.path, name)
    require(out.list()!!.count { it.startsWith("$name.") && it.endsWith(".png") } == 1) { "$name passt nicht auf eine Seite" }
}

/**
 * Writes the signs of all tiles into the shared code. Stops if the city has no room for what the balance wants to put there: better no new
 * landscape than a server that never gets its zombies (E-132).
 */
private fun tilePlan(root: File, city: CityPlan, sprites: CitySprites) {
    val balance = BalanceCodec.default
    balance.outposts.sites.forEach { s -> require(Land.yards.values.any { it.x + 1 == s.x && it.y + 1 == s.y }) { "${s.name} steht nicht auf seinem gemalten Hof" } }
    val plan = TilePlan(Rules(balance), city, sprites)
    val zone = balance.spawn.zones.maxBy { it.zone }
    val wanted = zone.zombies.count + zone.nests.count
    val room = plan.room(zone.zone, zone.fields.count)
    println("Kachelplan: ${plan.tiles.flatten().groupingBy { it.sign }.eachCount()}, in der Stadt Platz für $room von $wanted Gruppen und Nestern, ${plan.bossPlaces(balance.boss.zone)} Plätze für den Boss")
    require(room >= wanted) { "In der Stadt ist nur Platz für $room Gruppen und Nester, es sollen $wanted werden" }
    File(root, "shared/world/tiles.txt").writeText(plan.text())
}

/** Where a fine chunk ends beside a coarse one, it fades into the look of that one, so nobody sees the edge. */
private fun soften(fine: BufferedImage, coarse: BufferedImage) {
    val cols = fine.width / WORLD_CHUNK
    val rows = fine.height / WORLD_CHUNK
    fun has(col: Int, row: Int) = col in 0 until cols && row in 0 until rows && hasDetails(col, row)
    for (row in 0 until rows) for (col in 0 until cols) {
        if (has(col, row).not()) continue
        val ends = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1, -1 to -1, 1 to -1, -1 to 1, 1 to 1).filter { (a, b) -> has(col + a, row + b).not() }
        if (ends.isEmpty()) continue
        for (v in 0 until WORLD_CHUNK) for (u in 0 until WORLD_CHUNK) {
            // Distance to the closest chunk without details.
            val d = ends.minOf { (a, b) ->
                val dx = if (a < 0) u else if (a > 0) WORLD_CHUNK - 1 - u else 0
                val dy = if (b < 0) v else if (b > 0) WORLD_CHUNK - 1 - v else 0
                maxOf(dx, dy)
            }
            if (d >= FADE) continue
            val x = col * WORLD_CHUNK + u
            val y = row * WORLD_CHUNK + v
            val k = 1 - d / FADE.toDouble()
            val a = fine.getRGB(x, y)
            // The same as the graphics card does with the coarse picture: four pixels mixed.
            val cx = ((x + 0.5) / 2 - 0.5).coerceIn(0.0, coarse.width - 1.001)
            val cy = ((y + 0.5) / 2 - 0.5).coerceIn(0.0, coarse.height - 1.001)
            val fx = cx - cx.toInt()
            val fy = cy - cy.toInt()
            fun mix(shift: Int): Int {
                fun c(i: Int, j: Int) = (coarse.getRGB(cx.toInt() + i, cy.toInt() + j) shr shift and 255).toDouble()
                val soft = (c(0, 0) * (1 - fx) + c(1, 0) * fx) * (1 - fy) + (c(0, 1) * (1 - fx) + c(1, 1) * fx) * fy
                return ((a shr shift and 255) * (1 - k) + soft * k).toInt().coerceIn(0, 255) shl shift
            }
            fine.setRGB(x, y, mix(16) or mix(8) or mix(0))
        }
    }
}

/** Width of the edge in which a fine chunk fades, in pixels. */
private const val FADE = 200

/** Chunks of the fine landscape that show streets, a yard or a special place. Everything else looks the same at half the size. */
private fun hasDetails(col: Int, row: Int): Boolean {
    val left = col * WORLD_CHUNK / WORLD_PX - (MAP + 2 * BORDER) * TILE_X
    val top = row * WORLD_CHUNK / WORLD_PX - 2 * BORDER * TILE_Y
    val size = WORLD_CHUNK / WORLD_PX
    val points = Land.yards.values.flatMap { y -> listOfNotNull(P(y.x + 1.5, y.y + 1.5), y.park?.let { P(it.x + it.width / 2, it.y + it.height / 2) }) } +
        WorldPlace.entries.map { P(it.x + 0.5, it.y + 0.5) }
    return points.map { iso(it.x, it.y) }.any { it.x in left - 100..left + size + 100 && it.y in top - 60..top + size + 60 } ||
        (0..16).any { i -> (0..16).any { j -> hypot((left + size * i / 16) / TILE_X + (top + size * j / 16) / TILE_Y - 2 * CENTER.x, (top + size * j / 16) / TILE_Y - (left + size * i / 16) / TILE_X - 2 * CENTER.y) < 2 * 18.5 } }
}
