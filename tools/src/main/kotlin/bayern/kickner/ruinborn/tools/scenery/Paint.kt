package bayern.kickner.ruinborn.tools.scenery

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.plugins.jpeg.JPEGImageWriteParam
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.random.Random

/** Point in tiles or in screen units, depending on the transform. */
data class P(val x: Double, val y: Double)

/** Half tile on screen, as in `Iso` of the client. */
const val TILE_X = 64.0
const val TILE_Y = 32.0

/** Tile coordinates and height → screen units, y down (images), unlike the client. */
fun iso(x: Double, y: Double, z: Double = 0.0) = P((x - y) * TILE_X, (x + y) * TILE_Y - z)

fun rgb(r: Int, g: Int, b: Int, a: Double = 1.0) = Color(r, g, b, (a * 255).toInt().coerceIn(0, 255))
fun Color.times(k: Double, a: Double = alpha / 255.0) =
    rgb((red * k).toInt().coerceIn(0, 255), (green * k).toInt().coerceIn(0, 255), (blue * k).toInt().coerceIn(0, 255), a)

val OUTLINE: Color = rgb(30, 28, 36)

fun Random.between(a: Double, b: Double) = a + nextDouble() * (b - a)

/** Image with the few drawing operations the painters need. Coordinates follow the transform of [g]. */
class Paint(val image: BufferedImage) {
    constructor(width: Int, height: Int, opaque: Boolean = false) :
        this(BufferedImage(width, height, if (opaque) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB))

    val g: Graphics2D = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    }

    fun fill(s: Shape, c: Color) {
        g.color = c
        g.fill(s)
    }

    fun stroke(s: Shape, c: Color, width: Double, round: Boolean = true, dash: List<Double> = emptyList()) {
        g.color = c
        val cap = if (round) BasicStroke.CAP_ROUND else BasicStroke.CAP_BUTT
        val pattern = if (dash.isEmpty()) null else FloatArray(dash.size) { dash[it].toFloat() }
        g.stroke = BasicStroke(width.toFloat(), cap, BasicStroke.JOIN_ROUND, 10f, pattern, 0f)
        g.draw(s)
    }

    fun oval(x: Double, y: Double, rx: Double, ry: Double, angle: Double = 0.0): Shape {
        val e = Ellipse2D.Double(-rx, -ry, 2 * rx, 2 * ry)
        return AffineTransform.getTranslateInstance(x, y).apply { rotate(angle) }.createTransformedShape(e)
    }

    /** Irregular spot, the basic brush for ground. */
    fun blob(r: Random, x: Double, y: Double, radius: Double, c: Color, flat: Double = 0.5 + r.nextDouble() * 0.5) =
        fill(oval(x, y, radius, radius * flat, r.nextDouble() * PI), c)

    inline fun saved(block: Paint.() -> Unit) {
        val t = g.transform
        val clip = g.clip
        block()
        g.transform = t
        g.clip = clip
    }

    /** Draws [img] with its top left corner at ([x], [y]) and [scale] units per pixel. */
    fun image(img: BufferedImage, x: Double, y: Double, scale: Double, alpha: Double = 1.0) {
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha.toFloat())
        g.drawImage(img, AffineTransform(scale, 0.0, 0.0, scale, x, y), null)
        g.composite = AlphaComposite.SrcOver
    }
}

fun path(points: List<P>, closed: Boolean = false): Path2D.Double = Path2D.Double().apply {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    if (closed) closePath()
}

fun line(vararg p: P) = path(p.toList())
fun rect(x: Double, y: Double, w: Double, h: Double) = Rectangle2D.Double(x, y, w, h)
fun roundRect(x: Double, y: Double, w: Double, h: Double, r: Double) = RoundRectangle2D.Double(x, y, w, h, 2 * r, 2 * r)

fun Paint.quad(points: List<P>, c: Color, outline: Double = 1.4) {
    val s = path(points, closed = true)
    fill(s, c)
    if (outline > 0) stroke(s, OUTLINE, outline)
}

/** Box in tile coordinates with a lit left, a darker right and a bright top side. Draws in screen units. */
fun Paint.box(
    x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double, c: Color, top: Color = c, outline: Double = 1.4,
) {
    quad(listOf(iso(x0, y1, z0), iso(x1, y1, z0), iso(x1, y1, z1), iso(x0, y1, z1)), c.times(0.86), outline)
    quad(listOf(iso(x1, y0, z0), iso(x1, y1, z0), iso(x1, y1, z1), iso(x1, y0, z1)), c.times(0.62), outline)
    quad(listOf(iso(x0, y0, z1), iso(x1, y0, z1), iso(x1, y1, z1), iso(x0, y1, z1)), top.times(1.06), outline)
}

/** Catmull-Rom curve through [p], so roads bend instead of following the grid. */
fun curve(p: List<P>, steps: Int = 14): List<P> = buildList {
    for (i in 0 until p.size - 1) {
        val a = p[maxOf(0, i - 1)]
        val b = p[i]
        val c = p[i + 1]
        val d = p[minOf(p.size - 1, i + 2)]
        for (k in 0 until steps) {
            val t = k.toDouble() / steps
            fun at(a: Double, b: Double, c: Double, d: Double) =
                0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
            add(P(at(a.x, b.x, c.x, d.x), at(a.y, b.y, c.y, d.y)))
        }
    }
    add(p.last())
}

fun inside(poly: List<P>, x: Double, y: Double): Boolean {
    var r = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[j]
        if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) r = r.not()
        j = i
    }
    return r
}

/** Distance of a point to the line from [a] to [b]. */
fun toLine(a: P, b: P, x: Double, y: Double): Double {
    val l = (b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y)
    val t = if (l > 0) (((x - a.x) * (b.x - a.x) + (y - a.y) * (b.y - a.y)) / l).coerceIn(0.0, 1.0) else 0.0
    return hypot(x - a.x - t * (b.x - a.x), y - a.y - t * (b.y - a.y))
}

fun toWay(way: List<P>, x: Double, y: Double): Double = way.windowed(2).minOf { (a, b) -> toLine(a, b, x, y) }

/** Distance to the edge of [poly], negative inside. */
fun distance(poly: List<P>, x: Double, y: Double): Double {
    val d = poly.indices.minOf { i -> toLine(poly[i], poly[(i + 1) % poly.size], x, y) }
    return if (inside(poly, x, y)) -d else d
}

/** Transform for painting in tiles: tile (0, 0) at ([ox], [oy]) screen units from the top left corner, [px] pixels per unit. */
fun Paint.inTiles(ox: Double, oy: Double, px: Double) {
    g.transform = AffineTransform(TILE_X * px, TILE_Y * px, -TILE_X * px, TILE_Y * px, ox * px, oy * px)
}

fun Paint.inUnits(ox: Double, oy: Double, px: Double) {
    g.transform = AffineTransform(px, 0.0, 0.0, px, ox * px, oy * px)
}

fun writeJpg(img: BufferedImage, file: File, quality: Float) {
    file.parentFile.mkdirs()
    file.delete()
    val w = ImageIO.getImageWritersByFormatName("jpg").next()
    val param = w.defaultWriteParam.apply {
        compressionMode = ImageWriteParam.MODE_EXPLICIT
        compressionQuality = quality
        // Tables made for this picture instead of the ones everybody uses: 7 % smaller, not a pixel different.
        (this as JPEGImageWriteParam).optimizeHuffmanTables = true
        progressiveMode = ImageWriteParam.MODE_DISABLED // the loader of libGDX prefers baseline files
    }
    ImageIO.createImageOutputStream(file).use {
        w.output = it
        w.write(null, IIOImage(img, null, null), param)
    }
    w.dispose()
}

/** Cuts [img] into tiles of [w] × [h] pixels, all named `<name>-<column>-<row>.jpg`. */
fun writeTiles(img: BufferedImage, dir: File, name: String, w: Int, h: Int, quality: Float, keep: (Int, Int) -> Boolean = { _, _ -> true }) {
    require(img.width % w == 0 && img.height % h == 0) { "$name: ${img.width}x${img.height} geht nicht in Kacheln von ${w}x$h auf" }
    for (row in 0 until img.height / h) for (col in 0 until img.width / w) {
        if (keep(col, row).not()) continue
        val tile = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        tile.createGraphics().drawImage(img, -col * w, -row * h, null)
        writeJpg(tile, File(dir, "$name-$col-$row.jpg"), quality)
    }
}
