package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.RadialGradientPaint
import java.awt.geom.Arc2D
import java.awt.geom.Area
import java.awt.geom.Point2D
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shapes for map labels, light and hints. Most are white and get their color when they are drawn. Anchor = center of the image. The flames come
 * from the sprite tools.
 */
fun uiShapes(): Map<String, BufferedImage> = mapOf(
    "glow_0" to shape(128) { glow(64.0) },
    "hex_0" to shape(48) { fill(hexagon(19.0), Color.WHITE) },
    "hex-line_0" to shape(48) { stroke(hexagon(19.0), Color.WHITE, 2.8) },
    "disc_0" to shape(56) { fill(oval(0.0, 0.0, 24.0, 24.0), Color.WHITE) },
    "disc-line_0" to shape(56) { stroke(oval(0.0, 0.0, 24.0, 24.0), Color.WHITE, 3.0) },
    "plate_0" to shape(48) { fill(roundRect(-22.0, -9.0, 44.0, 18.0, 5.5), Color.WHITE) },
    "ring_0" to shape(160) { stroke(oval(0.0, 0.0, 72.0, 36.0), Color.WHITE, 5.0) },
    "chevron_0" to shape(32) { stroke(line(P(-7.0, -7.0), P(4.5, 0.0), P(-7.0, 7.0)), Color.WHITE, 4.2) },
    "up_0" to shape(32) { upArrow() },
    "dome_0" to shape(200) { dome(92.0) },
    "trample_0" to shape(160) { trample() },
    "white_0" to shape(4) { fill(rect(-2.0, -2.0, 4.0, 4.0), Color.WHITE) },
    "check_0" to shape(32) { stroke(line(P(-8.0, 0.0), P(-2.0, 6.0), P(9.0, -7.0)), Color.WHITE, 4.5) },
) + pictures(File("assets-raw/shapes"))

private fun shape(size: Int, draw: Paint.() -> Unit): BufferedImage = Paint((size * SPRITE_PX).toInt(), (size * SPRITE_PX).toInt()).apply {
    inUnits(size / 2.0, size / 2.0, SPRITE_PX)
    draw()
}.image

private fun hexagon(r: Double) = path(List(6) { P(cos(it / 6.0 * 2 * PI + PI / 6) * r, sin(it / 6.0 * 2 * PI + PI / 6) * r) }, closed = true)

private fun Paint.glow(r: Double) {
    g.paint = RadialGradientPaint(
        Point2D.Double(0.0, 0.0), r.toFloat(), floatArrayOf(0f, 0.35f, 0.7f, 1f),
        arrayOf(rgb(255, 255, 255), rgb(255, 255, 255, 0.5), rgb(255, 255, 255, 0.14), rgb(255, 255, 255, 0.0)),
    )
    g.fill(oval(0.0, 0.0, r, r))
}

/** Green badge: this building can be upgraded right now. */
private fun Paint.upArrow() {
    val s = oval(0.0, 0.0, 11.0, 11.0)
    fill(s, rgb(88, 192, 106))
    stroke(s, rgb(16, 35, 26), 2.0)
    fill(path(listOf(P(0.0, -6.5), P(6.0, 0.8), P(2.2, 0.8), P(2.2, 6.0), P(-2.2, 6.0), P(-2.2, 0.8), P(-6.0, 0.8)), closed = true), Color.WHITE)
}

/** Shield over a base on the map. */
private fun Paint.dome(r: Double) {
    val s = Area(Arc2D.Double(-r, -r, 2 * r, 2 * r, 0.0, 180.0, Arc2D.PIE)).apply { add(Area(oval(0.0, 0.0, r, r * 0.5))) }
    g.paint = RadialGradientPaint(
        Point2D.Double(-26.0, -62.0), (r * 1.6).toFloat(), floatArrayOf(0f, 0.55f, 1f),
        arrayOf(rgb(205, 236, 255, 0.42), rgb(96, 170, 240, 0.18), rgb(90, 175, 250, 0.46)),
    )
    g.fill(s)
    stroke(s, rgb(150, 214, 255, 0.85), 2.4)
    val faint = rgb(190, 228, 255, 0.22)
    for (e in listOf(0.38, 0.75)) stroke(Arc2D.Double(-r * e, -r, 2 * r * e, 2 * r, 0.0, 180.0, Arc2D.OPEN), faint, 1.0)
    stroke(Arc2D.Double(-r * 0.86, -r * 0.9, r * 1.72, r * 0.8, 180.0, 180.0, Arc2D.OPEN), faint, 1.0)
}

/** Trodden ground below things on the map, so they do not float on the grass. */
private fun Paint.trample() {
    val r = Random(3)
    repeat(26) {
        val a = r.nextDouble() * 2 * PI
        val d = r.nextDouble() * 34
        val s = 14 + r.nextDouble() * 20
        fill(oval(cos(a) * d, sin(a) * d * 0.5, s, s * 0.5), rgb(112, 96, 70, 0.13))
    }
}
