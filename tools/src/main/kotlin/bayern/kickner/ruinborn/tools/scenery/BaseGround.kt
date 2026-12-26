package bayern.kickner.ruinborn.tools.scenery

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.LinearGradientPaint
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Area of the ground picture around tile (0, 0) in screen units: to both sides, up and down. */
const val GROUND_SIDE = 1560.0
const val GROUND_UP = 420.0
const val GROUND_DOWN = 1720.0
const val GROUND_PX = 1.0

/** Color behind the ground pictures. The pictures fade into it at the edge. */
val DARKNESS: Color = rgb(21, 23, 27)

/** Paints the ground of the base in one stage: wasteland, land inside the wall, yards, roads and the gloom outside. */
class BaseGround(private val layout: BaseLayout, private val decos: Decos, private val stage: Stage) {
    private val r = Random(11 + stage.number)
    private val wall: Path2D.Double = path(layout.wall, closed = true)
    private val paint = Paint(((GROUND_SIDE * 2) * GROUND_PX).toInt(), ((GROUND_UP + GROUND_DOWN) * GROUND_PX).toInt(), opaque = true)

    fun paint(): BufferedImage {
        with(paint) {
            fill(rect(0.0, 0.0, image.width.toDouble(), image.height.toDouble()), rgb(52, 53, 45))
            inTiles(GROUND_SIDE, GROUND_UP, GROUND_PX)
            wasteland()
            road(if (stage.hq < 20) "old" else stage.main, curve(layout.paths[0].points))
            saved {
                g.clip(wall)
                grass()
                layout.zones.forEach { zone(it) }
                layout.paths.mapIndexed { i, p -> kindOf(p.type, i) to p }.reversed().forEach { (kind, p) -> road(kind, curve(p.points)) }
                puddles()
                layout.props.filter { it.type == "pad" && stage.number >= 5 }.forEach { landingPad(it.x, it.y) }
                for (w in listOf(1.6, 1.1, 0.7)) stroke(wall, rgb(26, 24, 28, 0.13), w)
            }
            inUnits(GROUND_SIDE, GROUND_UP, GROUND_PX)
            ruinsOutside()
            gloom()
            fadeOut()
        }
        return paint.image
    }

    /** Roads get better with every stage. The main road is path 0. */
    private fun kindOf(type: String, index: Int): String = when (type) {
        "asphalt" -> if (index > 0 && stage.main == "foot") "foot" else stage.main
        "gravel" -> stage.side
        else -> type
    }

    private fun Paint.wasteland() {
        val colors = listOf(rgb(30, 31, 28, 0.16), rgb(74, 66, 48, 0.13), rgb(52, 58, 40, 0.15), rgb(84, 76, 58, 0.09))
        repeat(900) { blob(r, -22 + r.nextDouble() * 66, -22 + r.nextDouble() * 66, 0.5 + r.nextDouble() * 2.4, colors.random(r)) }
        val grit = listOf(rgb(20, 20, 20, 0.35), rgb(110, 104, 88, 0.22))
        repeat(1500) { blob(r, -22 + r.nextDouble() * 66, -22 + r.nextDouble() * 66, 0.03 + r.nextDouble() * 0.1, grit.random(r)) }
    }

    private fun Paint.grass() {
        fill(wall, rgb(118, 120, 79))
        val colors = listOf(rgb(98, 116, 62, 0.2), rgb(140, 124, 86, 0.17), rgb(86, 98, 58, 0.2), rgb(128, 122, 82, 0.16))
        repeat(900) { blob(r, -1 + r.nextDouble() * 23, -1 + r.nextDouble() * 23, 0.15 + r.nextDouble() * 0.9, colors.random(r)) }
        repeat(2600) { tuft(r.nextDouble() * 20, r.nextDouble() * 21) }
    }

    private fun Paint.tuft(x: Double, y: Double) {
        val k = 0.05 + r.nextDouble() * 0.05
        val c = if (r.nextBoolean()) rgb(70, 88, 44, 0.75) else rgb(150, 152, 92, 0.6)
        stroke(line(P(x - k, y - k * 1.2), P(x, y), P(x - k * 1.2, y - k * 0.6)), c, 0.018)
    }

    private fun Paint.road(type: String, pts: List<P>) {
        val w = when (type) {
            "gravel" -> 0.72
            "foot" -> 0.34
            else -> 1.15
        }
        val s = path(pts)
        val paved = type == "asphalt" || type == "old"
        stroke(s, rgb(112, 98, 70, 0.28), w + 0.5)
        stroke(s, rgb(116, 101, 72, 0.45), w + 0.26)
        stroke(
            s,
            when (type) {
                "asphalt" -> rgb(76, 77, 82)
                "old" -> rgb(85, 83, 79)
                "gravel" -> rgb(143, 132, 104)
                else -> rgb(142, 124, 88, 0.85)
            },
            w,
        )
        pts.forEachIndexed { i, (x, y) ->
            val a = pts[maxOf(0, i - 1)]
            val b = pts[minOf(pts.size - 1, i + 1)]
            val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
            val nx = (a.y - b.y) / d
            val ny = (b.x - a.x) / d
            repeat(if (type == "foot") 2 else 5) {
                val o = (if (r.nextBoolean()) -1 else 1) * (w / 2 + (r.nextDouble() - 0.6) * 0.14)
                blob(r, x + nx * o + r.nextDouble() * 0.2, y + ny * o, 0.04 + r.nextDouble() * 0.09, if (paved) rgb(112, 102, 76, 0.75) else rgb(120, 122, 78, 0.8))
            }
            if (type == "gravel") {
                repeat(9) {
                    val o = (r.nextDouble() - 0.5) * w
                    blob(r, x + nx * o + r.nextDouble() * 0.15, y + ny * o, 0.015 + r.nextDouble() * 0.03, if (r.nextBoolean()) rgb(66, 60, 48, 0.4) else rgb(190, 180, 152, 0.45))
                }
                for (o in listOf(-0.17, 0.17)) blob(r, x + nx * o, y + ny * o, 0.07, rgb(80, 70, 50, 0.22))
            }
            if (paved && r.nextDouble() < (if (type == "old") 0.5 else 0.14)) {
                val c = if (type == "old" && r.nextBoolean()) rgb(124, 108, 78, 0.55) else rgb(40, 40, 46, 0.4)
                blob(r, x + nx * (r.nextDouble() - 0.5) * w, y + ny * (r.nextDouble() - 0.5) * w, 0.06 + r.nextDouble() * 0.2, c)
            }
            if (paved && r.nextDouble() < 0.22) crack(x + nx * (r.nextDouble() - 0.5) * w, y + ny * (r.nextDouble() - 0.5) * w, 4, 0.35, rgb(22, 22, 26, 0.6))
        }
        if (type == "asphalt") stroke(s, rgb(226, 190, 92, 0.75), 0.05, round = false, dash = listOf(0.32, 0.4))
    }

    private fun Paint.crack(x0: Double, y0: Double, steps: Int, length: Double, c: Color): P {
        var p = P(x0, y0)
        val points = mutableListOf(p)
        repeat(steps) {
            p = P(p.x + (r.nextDouble() - 0.5) * length, p.y + (r.nextDouble() - 0.5) * length)
            points += p
        }
        stroke(path(points), c, 0.02)
        return p
    }

    /** A yard is only there once a building of this stage can stand in it. */
    private fun Paint.zone(z: Zone) {
        val used = layout.plots.any {
            it.hq <= stage.lastHq && it.x + it.size / 2 in z.x0..z.x1 && it.y + it.size / 2 in z.y0..z.y1
        }
        if (used.not()) return
        val type = if (z.type == "slab" && stage.hq < 20) "dirt" else z.type
        val w = z.x1 - z.x0
        val h = z.y1 - z.y0
        val slab = type == "slab"
        val shape = if (slab) rect(z.x0, z.y0, w, h) else path(
            List(44) {
                val a = it / 44.0 * 2 * PI
                val k = 1 - r.nextDouble() * 0.07
                P(z.x0 + w / 2 + sign(cos(a)) * abs(cos(a)).pow(0.35) * w / 2 * k, z.y0 + h / 2 + sign(sin(a)) * abs(sin(a)).pow(0.35) * h / 2 * k)
            },
            closed = true,
        )
        stroke(shape, rgb(118, 104, 74, 0.5), 0.22)
        fill(
            shape,
            when (type) {
                "slab" -> rgb(160, 155, 143)
                "yard" -> rgb(128, 119, 101)
                "wood" -> rgb(137, 114, 80)
                "field" -> rgb(104, 88, 60)
                else -> rgb(141, 122, 88)
            },
        )
        fun x() = z.x0 + r.nextDouble() * w
        fun y() = z.y0 + r.nextDouble() * h
        saved {
            g.clip(shape)
            repeat((w * h * 12).toInt()) { blob(r, x(), y(), 0.05 + r.nextDouble() * 0.4, if (r.nextBoolean()) rgb(40, 34, 26, 0.07) else rgb(214, 200, 164, 0.07)) }
            when (type) {
                "slab" -> slab(z, w, h)
                "field" -> field(z)
                "wood" -> repeat(140) {
                    fill(rect(x(), y(), 0.05 + r.nextDouble() * 0.1, 0.03), if (r.nextBoolean()) rgb(206, 170, 116, 0.7) else rgb(96, 70, 44, 0.6))
                }
                "yard" -> repeat(26) { blob(r, x(), y(), 0.08 + r.nextDouble() * 0.22, rgb(34, 32, 36, 0.22)) }
            }
        }
    }

    private fun Paint.slab(z: Zone, w: Double, h: Double) {
        val joint = rgb(70, 66, 60, 0.55)
        var x = z.x0
        while (x < z.x1) {
            stroke(line(P(x, z.y0), P(x, z.y1)), joint, 0.025)
            x += 1.25
        }
        var y = z.y0
        while (y < z.y1) {
            stroke(line(P(z.x0, y), P(z.x1, y)), joint, 0.025)
            y += 1.25
        }
        repeat((w * 3).toInt()) {
            val end = crack(z.x0 + r.nextDouble() * w, z.y0 + r.nextDouble() * h, 5, 0.6, rgb(66, 62, 56, 0.55))
            if (r.nextBoolean()) blob(r, end.x, end.y, 0.1, rgb(104, 116, 66, 0.7))
        }
        stroke(rect(z.x0, z.y0, w, h), rgb(206, 200, 184, 0.5), 0.1)
    }

    private fun Paint.field(z: Zone) {
        var y = z.y0 + 0.14
        while (y < z.y1) {
            val n = ((z.x1 - z.x0) / 0.4).toInt()
            stroke(path(List(n + 1) { P(z.x0 + it * 0.4, y + (r.nextDouble() - 0.5) * 0.03) }), rgb(72, 58, 38, 0.5), 0.08)
            if (r.nextDouble() < 0.6) {
                var x = z.x0
                while (x < z.x1) {
                    if (r.nextDouble() < 0.6) blob(r, x, y + 0.1, 0.035 + r.nextDouble() * 0.03, if (r.nextDouble() < 0.6) rgb(116, 150, 62, 0.85) else rgb(150, 166, 76, 0.8))
                    x += 0.14
                }
            }
            y += 0.2
        }
    }

    private fun Paint.puddles() = repeat(12) { i ->
        val (px, py) = curve(layout.paths[i % 3].points).random(r)
        val x = px + (r.nextDouble() - 0.5) * 1.4
        val y = py + (r.nextDouble() - 0.5) * 1.4
        repeat(4) { blob(r, x + r.nextDouble() * 0.22, y + r.nextDouble() * 0.16, 0.1 + r.nextDouble() * 0.1, rgb(58, 70, 80, 0.5)) }
        stroke(line(P(x, y), P(x + 0.16, y - 0.08)), rgb(190, 206, 216, 0.5), 0.025)
    }

    private fun Paint.landingPad(x: Double, y: Double) {
        val c = rgb(232, 228, 214, 0.85)
        fill(oval(x, y, 1.05, 1.05), rgb(82, 84, 90, 0.8))
        stroke(oval(x, y, 0.92, 0.92), c, 0.09)
        for (o in listOf(-0.3, 0.3)) stroke(line(P(x + o, y - 0.4), P(x + o, y + 0.4)), c, 0.15)
        stroke(line(P(x - 0.3, y), P(x + 0.3, y)), c, 0.15)
    }

    /** Dead trees, wrecks and rubble outside. Close to the front walls nothing stands, because the wall is drawn over the ground. */
    private fun Paint.ruinsOutside() {
        val spots = List(420) { P(-9 + r.nextDouble() * 38, -9 + r.nextDouble() * 40) }.filter { (x, y) ->
            val d = distance(layout.wall, x, y)
            val inFront = inside(layout.wall, x - 1.6, y) || inside(layout.wall, x, y - 1.6)
            d in 0.9..8.0 && inFront.not() && (abs(x - layout.gateCenter) < 1.6 && y > layout.gateY).not()
        }
        spots.sortedBy { it.x + it.y }.forEach { (x, y) ->
            val k = r.nextDouble()
            when {
                k < 0.5 -> decos.draw(this, "dead_tree", x, y, 1.4 + r.nextDouble() * 0.9)
                k < 0.68 -> decos.draw(this, "rock", x, y, 1 + r.nextDouble() * 0.7)
                k < 0.76 -> decos.draw(this, "wreck", x, y, 1.3)
                k < 0.82 -> decos.draw(this, "bush", x, y, 1.2)
                k < 0.9 && distance(layout.wall, x, y) > 1.8 -> brokenWalls(x, y)
            }
        }
    }

    private fun Paint.brokenWalls(x: Double, y: Double) {
        val c = rgb(112, 108, 100)
        val w = 0.5 + r.nextDouble() * 0.5
        box(x - w, y - 0.1, 0.0, x - w + 0.5, y + 0.06, 22 + r.nextDouble() * 40, c)
        box(x - w + 0.5, y - 0.1, 0.0, x + w * 0.6, y + 0.06, 10 + r.nextDouble() * 18, c)
        box(x - w, y + 0.06, 0.0, x - w + 0.12, y + w, 12 + r.nextDouble() * 30, c)
        box(x, y + 0.3, 0.0, x + 0.22, y + 0.5, 7.0, c)
    }

    /** It is dark outside of the wall, softly at the edge. */
    private fun Paint.gloom() {
        val px = 0.2
        val dark = Paint(((GROUND_SIDE * 2) * px).toInt(), ((GROUND_UP + GROUND_DOWN) * px).toInt())
        with(dark) {
            fill(rect(0.0, 0.0, image.width.toDouble(), image.height.toDouble()), rgb(15, 17, 21, 0.86))
            inTiles(GROUND_SIDE, GROUND_UP, px)
            g.composite = AlphaComposite.DstOut
            var w = 9.0
            while (w > 0.8) {
                stroke(wall, rgb(0, 0, 0, 0.115), w)
                w -= 0.45
            }
            fill(wall, Color.BLACK)
            g.color = rgb(0, 0, 0, 0.5)
            g.stroke = BasicStroke(1.2f)
            g.draw(wall)
        }
        image(dark.image, -GROUND_SIDE, -GROUND_UP, 1 / px, alpha = 0.8)
    }

    private fun Paint.fadeOut() {
        val none = Color(DARKNESS.red, DARKNESS.green, DARKNESS.blue, 0)
        fun edge(x0: Double, y0: Double, x1: Double, y1: Double, w: Double, h: Double, left: Double, top: Double) {
            g.paint = LinearGradientPaint(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), floatArrayOf(0f, 1f), arrayOf(DARKNESS, none))
            g.fill(rect(left, top, w, h))
        }
        val height = GROUND_UP + GROUND_DOWN
        edge(-GROUND_SIDE, 0.0, -GROUND_SIDE + 260, 0.0, 260.0, height, -GROUND_SIDE, -GROUND_UP)
        edge(GROUND_SIDE, 0.0, GROUND_SIDE - 260, 0.0, 260.0, height, GROUND_SIDE - 260, -GROUND_UP)
        edge(0.0, -GROUND_UP, 0.0, -GROUND_UP + 200, GROUND_SIDE * 2, 200.0, -GROUND_SIDE, -GROUND_UP)
        edge(0.0, GROUND_DOWN, 0.0, GROUND_DOWN - 220, GROUND_SIDE * 2, 220.0, -GROUND_SIDE, GROUND_DOWN - 220)
    }
}
