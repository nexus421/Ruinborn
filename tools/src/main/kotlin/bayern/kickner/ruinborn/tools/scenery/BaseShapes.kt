package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.GradientPaint
import java.awt.LinearGradientPaint
import java.awt.geom.Arc2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Pixels per unit of the sprites. */
const val SPRITE_PX = 2.0
private const val CANVAS_W = 440.0
private const val CANVAS_H = 440.0

/** Number of variants per kind and direction of a wall segment. Even and odd ones alternate, odd ones have a buttress. */
const val WALL_VARIANTS = 8

/** Sprite whose anchor (the point on the ground) is the center of the image. The packer cuts away the empty border and keeps the offset. */
fun sprite(draw: Paint.() -> Unit): BufferedImage = Paint((CANVAS_W * SPRITE_PX).toInt(), (CANVAS_H * SPRITE_PX).toInt()).apply {
    inUnits(CANVAS_W / 2, CANVAS_H / 2, SPRITE_PX)
    draw()
}.image

private val WINDOW = rgb(255, 217, 138)
private val RUST = rgb(92, 66, 44)

/** Everything of the base that is neither ground nor building: wall, towers, gate and small things. File name → image. */
fun baseShapes(): Map<String, BufferedImage> = buildMap {
    for (stage in Stage.entries) for (kind in stage.walls) for (alongX in listOf(true, false)) for (i in 0 until WALL_VARIANTS) {
        val name = "wall-${stage.wallName(kind)}-${if (alongX) "x" else "y"}_$i"
        if (name !in this) put(name, sprite { wall(kind, stage.fort, alongX, i, Random(name.hashCode())) })
    }
    // Pieces that start at the side of a tower instead of in the middle of it.
    for (stage in Stage.entries.filter { it.tower >= 3 }) for (kind in stage.walls) for (alongX in listOf(true, false)) {
        val name = "wall-${stage.wallName(kind)}-${if (alongX) "x" else "y"}-start_0"
        put(name, sprite { wall(kind, stage.fort, alongX, 0, Random(name.hashCode()), stage.towerSide - 0.5) })
    }
    put("tower-concrete_0", sprite { concreteTower() })
    put("tower-concrete-front_0", sprite { concreteTowerFront() })
    put("post-logs_0", sprite { box(-0.16, -0.16, 0.0, 0.16, 0.16, 52.0, rgb(120, 88, 58)) })
    put("post-scrap_0", sprite { gatePost(rgb(120, 88, 58), rgb(92, 96, 104), 82.0) })
    put("post-concrete_0", sprite { gatePost(rgb(140, 136, 128), rgb(92, 96, 104), 82.0) })
    put("gate_0", sprite { box(-1.55, -0.14, 62.0, 1.55, 0.14, 78.0, rgb(96, 100, 108)) })
    Stage.entries.forEach { s ->
        val f = s.fort ?: return@forEach
        for (i in 0..3) put("tower-fort${s.number}_$i", sprite { fortTower(f, left = i and 1 > 0, right = i and 2 > 0) })
        put("post-fort${s.number}_0", sprite { gatePost(f.wall, f.cap, f.height + 34) })
    }
    put("tent_0", sprite { tent(rgb(112, 126, 72)) })
    put("tent_1", sprite { tent(rgb(160, 142, 102)) })
    put("firepit_0", sprite { firePit() })
    put("barrel_0", sprite { barrel() })
    put("lamp_0", sprite { lamp() })
    put("crates_0", sprite { crates() })
    put("logs_0", sprite { logs() })
    listOf(rgb(150, 74, 56), rgb(70, 98, 118), rgb(104, 118, 64)).forEachIndexed { i, c -> put("container_$i", sprite { container(c) }) }
    put("bags_0", sprite { sandbags() })
    put("watertank_0", sprite { waterTank() })
    put("line_0", sprite { clothesLine() })
}

private fun Paint.wall(kind: WallKind, fort: Fort?, x: Boolean, i: Int, r: Random, lo: Double = -0.5) {
    val hi = 0.5
    fun bx(a: Double, b: Double, z0: Double, z1: Double, c: Color, top: Color = c, t: Double = 0.15) =
        if (x) box(a, -t, z0, b, t, z1, c, top) else box(-t, a, z0, t, b, z1, c, top)

    /** Point on the visible side, [t] in front of the middle of the wall. */
    fun face(a: Double, z: Double, t: Double) = if (x) iso(a, t, z) else iso(t, a, z)

    /** Pillar in front of the wall, from [near] to [far] away from its middle. */
    fun buttress(near: Double, far: Double, h: Double, c: Color) =
        if (x) box(lo + 0.02, near, 0.0, lo + 0.24, far, h, c) else box(near, lo + 0.02, 0.0, far, lo + 0.24, h, c)

    fun plank(r: Random) = rgb((122 + r.nextInt(26)), 88 + r.nextInt(16), 56 + r.nextInt(10))
    when (kind) {
        WallKind.LOGS -> {
            if (i == 5) return bx(lo + 0.1, lo + 0.3, 0.0, 9.0, rgb(120, 88, 56), t = 0.1) // a gap, the camp is not finished
            repeat(7) { k ->
                val a = lo + k / 7.0
                bx(a + 0.01, a + 1 / 7.0 - 0.01, 0.0, r.between(30.0, 43.0), plank(r), rgb(196, 158, 108), 0.075)
            }
            bx(lo, hi, 18.0, 22.0, RUST, t = 0.1)
        }

        WallKind.SCRAP -> if (i % 4 < 2) {
            repeat(6) { k -> bx(lo + k / 6.0, lo + (k + 1) / 6.0, 0.0, r.between(40.0, 56.0), plank(r), rgb(190, 152, 104), 0.1) }
            bx(lo, hi, 14.0, 18.0, RUST, t = 0.13)
            bx(lo, hi, 32.0, 36.0, RUST, t = 0.13)
        } else {
            val c = listOf(rgb(132, 82, 54), rgb(84, 104, 116), rgb(104, 112, 72), rgb(142, 74, 58))[(i / 4) * 2 + i % 2]
            val h = r.between(42.0, 52.0)
            bx(lo - 0.06, lo + 0.06, 0.0, h + 8, rgb(96, 70, 46), t = 0.15)
            bx(lo, hi, 0.0, h, c, t = 0.06)
            for (k in 1..9) stroke(line(face(lo + k * 0.1, 2.0, 0.06), face(lo + k * 0.1, h - 2, 0.06)), rgb(24, 20, 24, 0.4), 1.2)
            if (i % 2 == 0) {
                quad(listOf(face(lo + 0.25, 12.0, 0.08), face(hi - 0.3, 12.0, 0.08), face(hi - 0.3, 26.0, 0.08), face(lo + 0.25, 26.0, 0.08)), rgb(141, 106, 71), 1.0)
            }
            wire(x, h + 5, 0.2, 5.0, rgb(154, 160, 166), 1.0)
        }

        WallKind.CONCRETE -> {
            val c = rgb(152, 148, 138).times(r.between(0.95, 1.05))
            bx(lo, hi, 0.0, 46.0, c)
            bx(lo, hi, 46.0, 51.0, rgb(172, 168, 158), t = 0.18)
            if (i % 2 == 1) buttress(0.15, 0.25, 42.0, rgb(130, 126, 118))
            for (m in listOf(-0.17, 0.17).filter { it > lo + 0.1 }) stroke(line(face(m, 3.0, 0.15), face(m, 44.0, 0.15)), rgb(40, 38, 40, 0.45), 1.0)
            if (i % 3 == 0 && lo < 0) face(lo + 0.5, 20.0, 0.15).let { fill(oval(it.x, it.y, 10.0, 8.0), rgb(70, 64, 54, 0.35)) }
            wire(x, 57.0, 0.16, 6.0, rgb(167, 172, 178), 1.1, lo + 0.04)
        }

        WallKind.FORT -> {
            val f = fort!!
            val c = f.wall.times(r.between(0.96, 1.04))
            val h = f.height
            bx(lo, hi, 0.0, h, c, t = 0.2)
            bx(lo, hi, h, h + 6, f.cap, t = 0.25)
            f.trim?.let { quad(listOf(face(lo, h - 9, 0.2), face(hi, h - 9, 0.2), face(hi, h - 3, 0.2), face(lo, h - 3, 0.2)), it, 1.0) }
            for (m in listOf(-0.38, 0.12).filter { it > lo }) bx(m, m + 0.26, h + 6, h + 15, c, f.cap, 0.22)
            for (z in listOf(h * 0.33, h * 0.66)) stroke(line(face(lo, z, 0.2), face(hi, z, 0.2)), rgb(20, 20, 26, 0.4), 1.0)
            if (i % 2 == 1) buttress(0.2, 0.3, h - 12, c.times(0.94))
            if (i % 4 == 2) quad(listOf(face(lo + 0.4, h * 0.52, 0.2), face(lo + 0.6, h * 0.52, 0.2), face(lo + 0.6, h * 0.72, 0.2), face(lo + 0.4, h * 0.72, 0.2)), WINDOW, 1.0)
        }
    }
}

/** Barbed wire on top of a wall segment. */
private fun Paint.wire(x: Boolean, z: Double, step: Double, r: Double, c: Color, width: Double, from: Double = -0.5) {
    var a = from
    while (a < 0.5) {
        val p = if (x) iso(a, 0.0, z) else iso(0.0, a, z)
        stroke(oval(p.x, p.y, 4.0, r), c, width)
        a += step
    }
}

private fun Paint.gatePost(c: Color, cap: Color, h: Double) {
    box(-0.36, -0.36, 0.0, 0.36, 0.36, h, c)
    box(-0.43, -0.43, h, 0.43, 0.43, h + 7, cap)
    for (z in listOf(14.0, 24.0)) {
        quad(listOf(iso(-0.36, 0.36, z), iso(0.36, 0.36, z + 6), iso(0.36, 0.36, z + 11), iso(-0.36, 0.36, z + 5)), rgb(217, 164, 55), 0.8)
    }
}

private fun Paint.concreteTower() {
    val w = 0.52
    box(-w, -w, 0.0, w, w, 84.0, rgb(146, 142, 132))
    quad(listOf(iso(w, -0.14, 68.0), iso(w, 0.14, 68.0), iso(w, 0.14, 76.0), iso(w, -0.14, 76.0)), rgb(45, 48, 54), 1.0)
    quad(listOf(iso(-0.14, w, 68.0), iso(0.14, w, 68.0), iso(0.14, w, 76.0), iso(-0.14, w, 76.0)), rgb(45, 48, 54), 1.0)
    box(-w - 0.1, -w - 0.1, 84.0, w + 0.1, w + 0.1, 90.0, rgb(120, 116, 108))
}

/** Lamp and parapet in front of the guard on the tower. */
private fun Paint.concreteTowerFront() {
    val w = 0.52
    val c = rgb(150, 146, 136)
    box(w - 0.02, w - 0.02, 90.0, w + 0.08, w + 0.08, 104.0, rgb(86, 90, 98))
    box(-w - 0.1, w, 90.0, w + 0.1, w + 0.1, 97.0, c)
    box(w, -w - 0.1, 90.0, w + 0.1, w + 0.1, 97.0, c)
}

/** Where a wall leaves the tower on its [left] or [right] side there is no window behind it. */
private fun Paint.fortTower(f: Fort, left: Boolean, right: Boolean) {
    val w = 0.6
    val h = f.tower
    box(-w, -w, 0.0, w, w, h, f.wall)
    for (z in listOf(h * 0.42, h * 0.72)) for (o in listOf(-0.3, 0.22)) {
        val hidden = z < f.height + 15
        if ((hidden && right).not()) quad(listOf(iso(w, o, z), iso(w, o + 0.16, z), iso(w, o + 0.16, z + 14), iso(w, o, z + 14)), WINDOW, 1.0)
        if ((hidden && left).not()) quad(listOf(iso(o, w, z), iso(o + 0.16, w, z), iso(o + 0.16, w, z + 14), iso(o, w, z + 14)), rgb(238, 192, 106), 1.0)
    }
    box(-w - 0.12, -w - 0.12, h, w + 0.12, w + 0.12, h + 8, f.eaves)
    box(-w - 0.04, -w - 0.04, h + 8, w + 0.04, w + 0.04, h + 13, f.roof)
    val y = -(h + 13)
    stroke(line(P(0.0, y), P(0.0, y - 36)), OUTLINE, 3.0)
    val flag = Path2D.Double().apply {
        moveTo(0.0, y - 36)
        quadTo(11.0, y - 42, 24.0, y - 35)
        lineTo(24.0, y - 20)
        quadTo(11.0, y - 27, 0.0, y - 21)
        closePath()
    }
    fill(flag, f.flag)
    stroke(flag, OUTLINE, 1.4)
}

private fun Paint.tent(c: Color) {
    val w = 0.42
    val d = 0.5
    quad(listOf(iso(d, -w), iso(d, w), iso(d, 0.0, 34.0)), c.times(0.62))
    quad(listOf(iso(-d, w), iso(d, w), iso(d, 0.0, 34.0), iso(-d, 0.0, 34.0)), c.times(0.95))
    quad(listOf(iso(d, -0.14), iso(d, 0.14), iso(d, 0.0, 24.0)), rgb(43, 38, 34), 1.0)
}

private fun Paint.firePit() = repeat(9) {
    val a = it / 9.0 * 2 * PI
    val p = iso(cos(a) * 0.24, sin(a) * 0.24)
    val s = oval(p.x, p.y, 4.5, 3.4)
    fill(s, rgb(123, 119, 111))
    stroke(s, OUTLINE, 1.0)
}

private fun Paint.barrel() {
    val s = Path2D.Double().apply {
        append(Arc2D.Double(-8.0, -4.0, 16.0, 8.0, 0.0, -180.0, Arc2D.OPEN), false)
        lineTo(-8.0, -18.0)
        lineTo(8.0, -18.0)
        closePath()
    }
    fill(s, rgb(122, 74, 52))
    stroke(s, OUTLINE, 1.4)
    val top = oval(0.0, -18.0, 8.0, 4.0)
    fill(top, rgb(42, 33, 30))
    stroke(top, OUTLINE, 1.4)
}

private fun Paint.lamp() {
    box(-0.05, -0.05, 0.0, 0.05, 0.05, 5.0, rgb(90, 92, 98))
    val s = Path2D.Double().apply {
        moveTo(0.0, -3.0)
        lineTo(0.0, -66.0)
        quadTo(0.0, -74.0, 12.0, -72.0)
    }
    stroke(s, OUTLINE, 4.4)
    stroke(s, rgb(107, 112, 121), 2.2)
}

private fun Paint.crates() {
    box(-0.3, -0.1, 0.0, 0.02, 0.22, 17.0, rgb(170, 126, 80))
    box(0.06, -0.2, 0.0, 0.34, 0.1, 15.0, rgb(150, 108, 68))
    box(-0.2, -0.02, 17.0, 0.04, 0.2, 30.0, rgb(186, 142, 92))
}

private fun Paint.logs() = listOf(-0.2 to 0.0, 0.0 to 0.0, 0.2 to 0.0, -0.1 to 11.0, 0.1 to 11.0).forEach { (o, z) ->
    box(-0.45, o - 0.1, z, 0.45, o + 0.1, z + 12, rgb(126, 90, 58))
    val p = iso(0.45, o, z + 6)
    val s = oval(p.x, p.y, 5.0, 5.5)
    fill(s, rgb(220, 184, 128))
    stroke(s, OUTLINE, 1.0)
}

private fun Paint.container(c: Color) {
    box(-0.75, -0.3, 0.0, 0.75, 0.3, 34.0, c)
    for (k in 0..11) stroke(line(iso(-0.65 + k * 0.12, 0.3, 3.0), iso(-0.65 + k * 0.12, 0.3, 31.0)), rgb(20, 18, 24, 0.35), 1.1)
    stroke(line(iso(0.75, 0.0, 2.0), iso(0.75, 0.0, 32.0)), rgb(20, 18, 24, 0.35), 1.1)
}

private fun Paint.sandbags() {
    for (z in 0 until 3) for (i in 0 until 5 - z) {
        val o = -0.5 + z * 0.1 + i * 0.22
        box(o, -0.1, z * 7.0, o + 0.2, 0.1, z * 7.0 + 7, rgb(196, 176, 132), outline = 1.0)
    }
}

/** Water tank on a platform. The legs stand under the platform and carry it, so nothing hangs in the air. */
private fun Paint.waterTank() {
    val wood = rgb(116, 84, 56)
    val dark = rgb(92, 66, 44)
    val q = 0.215
    val h = 50.0
    fun leg(x: Double, y: Double, c: Color) = box(x - 0.035, y - 0.035, 0.0, x + 0.035, y + 0.035, h, c)
    fun brace(a: P, b: P, c: Color) {
        stroke(line(a, b), OUTLINE, 5.2)
        stroke(line(a, b), c, 2.6)
    }
    leg(-q, -q, dark)
    brace(iso(-q, -q, 8.0), iso(q, -q, h - 6), dark)
    brace(iso(-q, -q, 8.0), iso(-q, q, h - 6), dark)
    leg(q, -q, wood)
    leg(-q, q, wood)
    for ((c, x, y) in listOf(Triple(wood, -q, q), Triple(dark, q, -q))) {
        brace(iso(x, y, 7.0), iso(q, q, h - 7), c)
        brace(iso(q, q, 7.0), iso(x, y, h - 7), c)
    }
    leg(q, q, wood)
    box(-0.29, -0.29, h, 0.29, 0.29, h + 5, wood, rgb(150, 112, 74))
    val r = 24.4
    val z0 = h + 5
    val z1 = z0 + 38
    val body = Path2D.Double().apply {
        append(Arc2D.Double(-r, -z0 - r / 2, 2 * r, r, 0.0, -180.0, Arc2D.OPEN), false)
        append(Arc2D.Double(-r, -z1 - r / 2, 2 * r, r, 180.0, 180.0, Arc2D.OPEN), true)
        closePath()
    }
    g.paint = LinearGradientPaint(-r.toFloat(), 0f, r.toFloat(), 0f, floatArrayOf(0f, 0.35f, 1f), arrayOf(rgb(150, 157, 163), rgb(178, 185, 190), rgb(98, 104, 112)))
    g.fill(body)
    stroke(body, OUTLINE, 1.6)
    for (z in listOf(z0 + 12, z0 + 25)) stroke(Arc2D.Double(-r, -z - r / 2, 2 * r, r, 0.0, -180.0, Arc2D.OPEN), rgb(20, 18, 24, 0.43), 1.6)
    val e = r + 3.5
    val roof = Path2D.Double().apply {
        append(Arc2D.Double(-e, -z1 - e / 2, 2 * e, e, 0.0, -180.0, Arc2D.OPEN), false)
        lineTo(0.0, -z1 - 24)
        closePath()
    }
    g.paint = GradientPaint(-e.toFloat(), 0f, rgb(146, 86, 62), e.toFloat(), 0f, rgb(96, 55, 41))
    g.fill(roof)
    stroke(roof, OUTLINE, 1.6)
}

private fun Paint.clothesLine() {
    val wood = rgb(116, 84, 56)
    box(-0.5, -0.03, 0.0, -0.45, 0.03, 34.0, wood)
    box(0.45, -0.03, 0.0, 0.5, 0.03, 34.0, wood)
    listOf(-0.34 to rgb(201, 196, 184), -0.12 to rgb(109, 135, 163), 0.12 to rgb(168, 88, 76)).forEach { (o, c) ->
        quad(listOf(iso(o, 0.0, 33.0), iso(o + 0.16, 0.0, 32.0), iso(o + 0.16, 0.0, 16.0), iso(o, 0.0, 17.0)), c, 1.0)
    }
}

/** Frames of a flame. */
const val FLAMES = 8

fun Paint.flame(frame: Int) {
    val r = Random(frame * 31 + 5)
    for ((c, h, b) in listOf(Triple(rgb(200, 80, 30), 25.0, 9.0), Triple(rgb(240, 138, 40), 19.0, 6.5), Triple(rgb(255, 216, 115), 11.0, 4.0))) {
        val j = r.between(-2.5, 2.5)
        val top = -(h + r.nextDouble() * 5)
        fill(
            Path2D.Double().apply {
                moveTo(-b, 0.0)
                quadTo(-b * 1.1, -h * 0.5, j, top)
                quadTo(b * 1.1, -h * 0.5, b, 0.0)
                quadTo(0.0, b * 0.9, -b, 0.0)
                closePath()
            },
            c,
        )
    }
}
