package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.tools.atlasSettings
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
        add { File(base, "fortress.json").writeText(fortressData(layout)) }
        add { pack(baseShapes(), File(root, "tools/build/scenery/base"), base, "base") }
        add {
            val sprites = CitySprites(root)
            val city = CityPlan(sprites)
            val scenery = WorldScenery(city)
            WorldScatter(scenery, city, sprites).let {
                File(world, "scatter.bin").writeBytes(it.bytes())
                File(world, "scatter.txt").writeText(it.kinds())
            }
            tilePlan(root, city, sprites)
            val fine = scenery.ground()
            val ground = shrink(fine, 2)
            writeTiles(ground, world, "ground", WORLD_CHUNK, WORLD_CHUNK, 0.88f) { col, row -> onMap(ground, col, row) }
            writeTiles(fine, world, "fine", WORLD_CHUNK, WORLD_CHUNK, 0.74f) { col, row -> hasDetails(col, row) }
            listOf("ground" to "tiles", "fine" to "fine").forEach { (kind, list) ->
                File(world, "$list.txt").writeText(world.list()!!.filter { it.startsWith("$kind-") }.sorted().joinToString("\n"))
            }
            writeJpg(shrink(ground, OVERVIEW), File(world, "overview.jpg"), 0.88f)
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
