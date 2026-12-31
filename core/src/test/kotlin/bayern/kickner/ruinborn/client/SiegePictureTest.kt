package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.siege.SiegeGround
import bayern.kickner.ruinborn.client.siege.SiegeScenery
import bayern.kickner.ruinborn.client.siege.SiegeView
import bayern.kickner.ruinborn.client.siege.SoilPicture
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.siege.FIELD_H
import bayern.kickner.ruinborn.shared.siege.FIELD_W
import bayern.kickner.ruinborn.shared.siege.SiegeMap
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeTile
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The field of the minigame: nothing overlaps, and the picture of it can be looked at in `core/build/siege`. */
class SiegePictureTest {
    private val raw = File("../assets-raw/siege")
    private val balance = BalanceCodec.default.siege

    private fun soil(name: String): SoilPicture = ImageIO.read(File("../assets/siege/$name.jpg")).let { i ->
        SoilPicture(i.width, i.height, i.getRGB(0, 0, i.width, i.height, null, 0, i.width).map { it and 0xFFFFFF }.toIntArray())
    }

    private val soils = SiegeGround.Soils(soil("grass"), soil("earth"), soil("gravel"), soil("asphalt"))
    private fun paint(map: SiegeMap, seed: Int, v: SiegeView) = IntArray(v.width * v.height).also { SiegeGround(soils, map, seed, v).rows(0, v.height, it) }

    /** How far a picture reaches from its middle in tiles, without its shadow. */
    private fun reach(f: File): Float {
        val i = ImageIO.read(f)
        var most = 0f
        for (y in 0 until i.height) for (x in 0 until i.width) if (i.getRGB(x, y) ushr 24 >= 250) most = max(most, max(abs(x + 0.5f - i.width / 2f), abs(y + 0.5f - i.height / 2f)) + 0.5f)
        return most / PIXELS
    }

    @Test
    fun nothingLeavesItsTile() {
        val files = File(raw, "ground").listFiles()!!.filter { it.extension == "png" }
        assertTrue(files.size > 20)
        files.filter { it.nameWithoutExtension != "plot" }.forEach { f ->
            val kind = f.nameWithoutExtension.substringBeforeLast('_')
            assertTrue(reach(f) <= SiegeScenery.REACH.getValue(kind) + 0.005f, "${f.name} reicht ${reach(f)} Felder weit, erlaubt sind ${SiegeScenery.REACH[kind]}")
        }
        (File(raw, "tower").walkTopDown().filter { it.name == "base.png" } + File(raw, "ground/plot.png")).forEach { assertTrue(reach(it) <= 0.5f, "${it.path} ragt über seinen Bauplatz hinaus") }
        maps().forEach { (map, seed) ->
            val busy = map.tiles.toSet() + map.spots
            SiegeScenery.of(map, seed, -2, -2, FIELD_W + 1, FIELD_H - 2).forEach { s ->
                val r = SiegeScenery.REACH.getValue(s.region.substringAfter('/')) * s.size
                val tile = SiegeTile(Math.round(s.x), Math.round(s.y))
                assertTrue(abs(s.x - tile.x) + r <= 0.5f && abs(s.y - tile.y) + r <= 0.5f, "${s.region} verlässt sein Feld")
                assertTrue(tile !in busy, "${s.region} steht auf $tile")
            }
        }
    }

    @Test
    fun theRoadIsWhereTheZombiesWalk() {
        maps().forEach { (map, seed) ->
            val v = SiegeView(9 * 24, 14 * 24, 24f, 12f, 12f)
            val out = paint(map, seed, v)
            val road = map.tiles.toSet()
            for (y in 0..FIELD_H - 2) for (x in 0 until FIELD_W) {
                // Beside the middle line
                val c = out[(v.top + (y + 0.2f) * v.tile).toInt() * v.width + (v.left + (x + 0.2f) * v.tile).toInt()]
                val gray = max(abs((c shr 16 and 255) - (c shr 8 and 255)), abs((c shr 8 and 255) - (c and 255))) < 26
                assertEquals(SiegeTile(x, y) in road, gray, "${map.name}, Feld $x/$y")
            }
        }
    }

    /** No check, but the fastest way to see whether it looks right. Size of a phone with 1080 pixels. */
    @Test
    fun paintsAPictureToLookAt() {
        val out = File("build/siege").apply { mkdirs() }
        maps().take(4).forEach { (map, seed) ->
            val tile = 120f
            val v = SiegeView(1080, 1980, tile, tile / 2, 1980 - 13.75f * tile + tile / 2)
            val begin = System.nanoTime()
            val pixels = paint(map, seed, v)
            val ms = (System.nanoTime() - begin) / 1_000_000
            val img = BufferedImage(v.width, v.height, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, width, height, pixels, 0, width) }
            val g = img.createGraphics().apply { setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC) }
            fun draw(path: String, x: Float, y: Float, size: Float = 1f, turn: Double = 0.0) {
                val p = ImageIO.read(File(raw, "$path.png"))
                val k = (tile / PIXELS * size).toDouble()
                val t = AffineTransform.getTranslateInstance((v.left + x * tile).toDouble(), (v.top + y * tile).toDouble())
                t.rotate(turn)
                t.scale(k, k)
                t.translate(-p.width / 2.0, -p.height / 2.0)
                g.drawImage(p, t, null)
            }
            SiegeScenery.of(map, seed, -1, -2, FIELD_W, FIELD_H - 2).forEach { draw("${it.region}_${it.index}", it.x, it.y, it.size) }
            map.spots.take(9).forEachIndexed { i, s ->
                val kind = listOf("mg", "wire", "sniper", "mortar", "flame", "radio", "tesla", "rocket").getOrNull(i)
                if (kind == null) draw("ground/plot", s.x.toFloat(), s.y.toFloat()) else draw("tower/$kind/base", s.x.toFloat(), s.y.toFloat())
                if (kind != null && File(raw, "tower/$kind/head.png").exists()) draw("tower/$kind/head", s.x.toFloat(), s.y.toFloat(), turn = i * 0.8)
            }
            val gate = map.gateX.toFloat()
            var x = gate + 1.6f
            while (x < FIELD_W + 2) { draw("wall/concrete/wall", x, 12.72f); x += 2 }
            x = gate - 1.6f
            while (x > -3) { draw("wall/concrete/wall", x, 12.72f); x -= 2 }
            draw("wall/concrete/door", gate, 12.72f)
            listOf(-1, 1).forEach { draw("wall/concrete/post", gate + it * 0.84f, 12.7f) }
            map.lanes.first().tiles.drop(3).take(8).forEachIndexed { i, t -> draw("zombie/${listOf("walker_a", "biter", "armored", "basher", "mutant", "nightmare", "boss_plated", "walker_b")[i]}/walk_${i % 8}", t.x.toFloat(), t.y.toFloat(), turn = Math.PI / 2) }
            g.dispose()
            ImageIO.write(img, "png", File(out, "${map.name}.png"))
            println("${map.name}: Boden in $ms ms gemalt")
        }
    }

    private fun maps(): List<Pair<SiegeMap, Int>> = (1..60).map { SiegeMap.of(balance, it, SiegeMode.ENDLESS, 12) to it }.distinctBy { it.first.name } + (SiegeMap.of(balance, 5, SiegeMode.ALARM, 12) to 5)

    private companion object {
        /** All pictures of the minigame have so many pixels per tile. */
        const val PIXELS = 144f
    }
}
