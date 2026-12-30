package bayern.kickner.ruinborn.tools.scenery

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Shape
import java.awt.geom.Area
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** What a road or a path of the base is made of. The last one goes through where two of them meet. */
enum class Way(val width: Double) {
    /** Trodden by feet and carts. */
    EARTH(0.40),
    PLANKS(0.36),
    SLABS(0.38),
    GRAVEL(0.74),

    /** What is left of a road from before. */
    OLD(1.15),
    ASPHALT(1.15);

    val paved get() = this == OLD || this == ASPHALT
}

/**
 * Roads and paths of the base in one stage. They get better with every stage: trodden earth, then gravel and planks, at last asphalt with kerbs and
 * paths of slabs. [bodies] comes before the ground gets its structure (see [Surface]), [edges] after it: whatever has to stay sharp.
 */
class BaseRoads(private val layout: BaseLayout, private val stage: Stage) {
    private val r = Random(57 + stage.number)

    private class Lane(val way: Way, val width: Double, val points: List<P>) {
        val shape: Shape = outline(0.0)

        /** Points at even distances with the direction there. */
        fun every(step: Double) = Road(width, points).every(step)
        fun outline(more: Double): Shape = BasicStroke((width + more).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(path(points))
    }

    /** Concrete in front of the buildings: no path of planks or slabs is laid over it. */
    private val concrete = Area().apply { if (stage.hq >= 20) layout.zones.filter { it.type == "slab" }.forEach { add(Area(rect(it.x0, it.y0, it.x1 - it.x0, it.y1 - it.y0))) } }
    private fun open(s: Shape) = Area(s).apply { subtract(concrete) }

    private val lanes: List<Lane> = layout.paths.mapIndexed { i, p ->
        val way = wayOf(p.type, i)
        // The main road ends where the cars turn. Without cars it leads up to the headquarters.
        val points = if (i == 0 && stage.number >= TURN_FROM) p.points.dropLast(2) + layout.turn else p.points
        // Only the main road and the one to the workshops have two lanes.
        val width = if (i == 0 && way == Way.EARTH) 0.8 else if (i > 1 && way.paved) NARROW else way.width
        Lane(way, width, curve(points))
    }
    private val turn: Shape? = if (stage.number >= TURN_FROM) Paint(1, 1).oval(layout.turn.x, layout.turn.y, TURN, TURN) else null

    /** In front of the gate the old country road goes on. */
    private val outside = Lane(if (stage.hq < 20) Way.OLD else lanes[0].way, Way.OLD.width, curve(layout.paths[0].points.take(4)))
    private val inside: Shape = path(layout.wall, closed = true)

    private fun wayOf(type: String, index: Int): Way {
        val name = when (type) {
            "asphalt" -> if (index > 0 && stage.main == "foot") "foot" else stage.main
            "gravel" -> stage.side
            else -> type
        }
        return when (name) {
            "asphalt" -> Way.ASPHALT
            "old" -> Way.OLD
            "gravel" -> Way.GRAVEL
            else -> if (stage.number <= 2) Way.EARTH else if (stage.number <= 4) Way.PLANKS else Way.SLABS
        }
    }

    /** Whether a road or a path lies at this point, kerbs included. */
    fun covers(x: Double, y: Double): Boolean = lanes.any { l ->
        val edge = if (l.way.paved) KERB else 0.0
        l.points.any { hypot(it.x - x, it.y - y) < l.width / 2 + edge } && (l.way.ordinal > Way.SLABS.ordinal || concrete.contains(x, y).not())
    } || turn != null && hypot(layout.turn.x - x, layout.turn.y - y) < TURN + if (lanes[0].way.paved) KERB else 0.0

    /** The road through the wasteland. */
    fun outside(p: Paint) = with(p) {
        shoulder(outside)
        fill(outside.shape, colorOf(outside.way))
        paved(outside, emptyList())
    }

    fun bodies(p: Paint) = with(p) {
        lanes.forEach { shoulder(it) }
        turn?.let { listOf(0.5 to 0.28, 0.26 to 0.45).forEach { (more, a) -> fill(oval(layout.turn.x, layout.turn.y, TURN + more / 2, TURN + more / 2), DUST.times(1.0, a)) } }
        Way.entries.forEach { way ->
            val all = Area()
            lanes.filter { it.way == way }.forEach { all.add(if (way == Way.PLANKS || way == Way.SLABS) open(it.shape) else Area(it.shape)) }
            if (way == lanes[0].way) turn?.let { all.add(Area(it)) }
            if (all.isEmpty.not()) {
                if (way == Way.EARTH || way == Way.GRAVEL) stroke(all, rgb(88, 74, 52, 0.55), 0.09)
                fill(all, colorOf(way))
            }
        }
        lanes.forEachIndexed { i, l ->
            val others = lanes.filterIndexed { k, _ -> k != i }.map { it.shape } + listOfNotNull(turn)
            if (l.way.paved) paved(l, others) else if (l.way == Way.GRAVEL || l.way == Way.EARTH) loose(l, others)
        }
    }

    /** Worn ground along both sides. */
    private fun Paint.shoulder(l: Lane) {
        val k = if (l.way == Way.PLANKS || l.way == Way.SLABS) 0.5 else 1.0
        listOf(0.5 to 0.28, 0.26 to 0.45).forEach { (more, a) -> fill(open(l.outline(more * k)), DUST.times(1.0, a)) }
    }

    /** Holes, cracks and the line in the middle, which ends where another road crosses ([others]). */
    private fun Paint.paved(l: Lane, others: List<Shape>) {
        val old = l.way == Way.OLD
        l.points.zipWithNext { a, b ->
            val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
            val nx = (a.y - b.y) / d
            val ny = (b.x - a.x) / d
            fun across() = (r.nextDouble() - 0.5) * l.width
            if (r.nextDouble() < if (old) 0.5 else 0.12) across().let { o -> blob(r, a.x + nx * o, a.y + ny * o, 0.06 + r.nextDouble() * 0.2, if (old && r.nextBoolean()) rgb(124, 108, 78, 0.55) else rgb(44, 44, 50, 0.36)) }
            if (r.nextDouble() < if (old) 0.24 else 0.10) across().let { o -> crack(P(a.x + nx * o, a.y + ny * o)) }
        }
        if (old || l.width < 1) return
        listOf(-1, 1).forEach { s ->
            aside(l, s * (l.width / 2 - 0.09)).zipWithNext { a, b -> if (others.none { it.contains(a.x, a.y) || it.contains(b.x, b.y) }) stroke(line(a, b), rgb(206, 203, 190, 0.5), 0.022, round = false) }
        }
        l.every(0.72).forEach { (q, along) ->
            if (others.any { it.contains(q.x, q.y) }) return@forEach
            stroke(line(P(q.x - along.x * 0.17, q.y - along.y * 0.17), P(q.x + along.x * 0.17, q.y + along.y * 0.17)), rgb(214, 190, 112, 0.82), 0.045, round = false)
        }
    }

    private fun Paint.crack(from: P) {
        var p = from
        val points = mutableListOf(p)
        repeat(4) {
            p = P(p.x + (r.nextDouble() - 0.5) * 0.35, p.y + (r.nextDouble() - 0.5) * 0.35)
            points += p
        }
        stroke(path(points), rgb(26, 26, 30, 0.55), 0.018)
    }

    /** Tracks of wheels or feet, pebbles and grass in the middle where nobody steps. */
    private fun Paint.loose(l: Lane, others: List<Shape>) {
        val gravel = l.way == Way.GRAVEL
        val track = if (l.width > 0.6) 0.17 else 0.0
        val sides = if (track > 0) listOf(-track, track) else listOf(0.0)
        sides.forEach { o ->
            stroke(path(aside(l, o)), rgb(84, 70, 48, if (gravel) 0.20 else 0.26), if (track > 0) 0.15 else 0.2)
            stroke(path(aside(l, o)), rgb(84, 70, 48, if (gravel) 0.16 else 0.2), if (track > 0) 0.08 else 0.1)
        }
        l.every(0.09).forEach { (q, along) ->
            repeat(if (gravel) 9 else 3) {
                val o = (r.nextDouble() - 0.5) * l.width * 0.96
                val c = if (r.nextDouble() < 0.45) rgb(70, 62, 48, 0.42) else rgb(204, 194, 168, 0.5)
                blob(r, q.x - along.y * o + r.nextDouble() * 0.09, q.y + along.x * o + r.nextDouble() * 0.09, 0.012 + r.nextDouble() * 0.024, c)
            }
            if (track > 0 && r.nextDouble() < 0.5 && others.none { it.contains(q.x, q.y) }) r.between(-0.05, 0.05).let { o ->
                blob(r, q.x - along.y * o, q.y + along.x * o, 0.03 + r.nextDouble() * 0.04, rgb(104, 114, 62, 0.62))
            }
        }
    }

    /** Whatever has to stay sharp: it lies on top of the finished ground. */
    fun edges(p: Paint) = with(p) {
        saved {
            g.clip(inside)
            lanes.forEachIndexed { i, l ->
                val others = lanes.filterIndexed { k, _ -> k != i }.map { it.shape } + listOfNotNull(turn)
                // Of two paths of the same kind the first one goes through.
                val stronger = lanes.filterIndexed { k, o -> o.way > l.way || o.way == l.way && k < i }.map { it.shape } + listOfNotNull(turn.takeIf { lanes[0].way > l.way })
                when (l.way) {
                    Way.PLANKS -> planks(l, stronger)
                    Way.SLABS -> slabs(l, stronger)
                    Way.ASPHALT, Way.OLD -> kerbs(l.every(KERB_LONG), l.width / 2, l.way == Way.OLD, others)
                    Way.GRAVEL -> stones(l.every(0.115), l.width / 2, 0.85, others)
                    Way.EARTH -> stones(l.every(0.17), l.width / 2, 0.42, others)
                }
            }
            turn?.let { around() }
            puddles()
        }
    }

    /** The edge of the place where the cars turn. */
    private fun Paint.around() {
        val n = (2 * PI * TURN / if (lanes[0].way.paved) KERB_LONG else 0.115).toInt()
        val ring = List(n) { val a = it * 2 * PI / n; P(layout.turn.x + cos(a) * TURN, layout.turn.y + sin(a) * TURN) to P(-sin(a), cos(a)) }
        val others = lanes.map { it.shape }
        // Only the outer side of the circle: to the right of the way around it lies its middle.
        if (lanes[0].way.paved) kerbs(ring, 0.0, lanes[0].way == Way.OLD, others, listOf(-1)) else stones(ring, 0.0, 0.85, others, listOf(-1))
    }

    private fun P.beside(along: P, o: Double) = P(x - along.y * o, y + along.x * o)

    /** Bright stones along both sides, [half] away from the middle, with a dark seam to the asphalt. Of an [old] road many are missing. */
    private fun Paint.kerbs(at: List<Pair<P, P>>, half: Double, old: Boolean, others: List<Shape>, sides: List<Int> = listOf(-1, 1)) = sides.forEach { s ->
        at.forEachIndexed { k, (q, along) ->
            val m = q.beside(along, s * (half + KERB / 2))
            if (others.any { it.contains(m.x, m.y) } || old && r.nextDouble() < 0.42) return@forEachIndexed
            val l = KERB_LONG / 2 + 0.004
            fun corners(from: Double, to: Double, off: Double = 0.0) = path(
                listOf(-l to from, l to from, l to to, -l to to).map { (a, o) -> P(q.x + along.x * a, q.y + along.y * a).beside(along, s * (half + o) + off) }, closed = true,
            )
            val off = if (old) r.between(-0.012, 0.012) else 0.0
            fill(corners(-0.045, 0.0), rgb(28, 28, 30, 0.42))
            fill(corners(KERB, KERB + 0.035), rgb(34, 30, 24, 0.30))
            fill(corners(0.0, KERB, off), (if (old) rgb(146, 141, 129) else rgb(172, 168, 157)).times(r.between(0.92, 1.05)))
            fill(corners(KERB * 0.72, KERB, off), rgb(60, 56, 48, 0.25))
            // Every stone is as long as three of these pieces.
            if (k % 3 == 0) q.let { stroke(line(P(it.x - along.x * l, it.y - along.y * l).beside(along, s * half), P(it.x - along.x * l, it.y - along.y * l).beside(along, s * (half + KERB))), rgb(58, 54, 48, 0.7), 0.012, round = false) }
        }
    }

    /** Field stones along both sides. [often]: how many of the places have one. */
    private fun Paint.stones(at: List<Pair<P, P>>, half: Double, often: Double, others: List<Shape>, sides: List<Int> = listOf(-1, 1)) = sides.forEach { s ->
        at.forEach { (q, along) ->
            val m = q.beside(along, s * (half + r.between(-0.015, 0.035)))
            if (r.nextDouble() > often || others.any { it.contains(m.x, m.y) }) return@forEach
            stone(m, r.between(0.030, 0.052))
        }
    }

    private fun Paint.stone(m: P, size: Double) {
        val turn = r.nextDouble() * PI
        val flat = r.between(0.72, 1.0)
        val c = listOf(rgb(148, 143, 131), rgb(130, 124, 112), rgb(160, 151, 134)).random(r)
        fill(oval(m.x - BaseGround.SUN_X * 0.05, m.y - BaseGround.SUN_Y * 0.05, size * 1.1, size * flat * 1.1, turn), rgb(22, 18, 12, 0.42))
        // It stands up a little: what lies on the ground is dark, the top is moved up on the screen.
        fill(oval(m.x, m.y, size, size * flat, turn), c.times(0.62))
        fill(oval(m.x - 0.014, m.y - 0.014, size * 0.94, size * flat * 0.94, turn), c)
        fill(oval(m.x - 0.014 + BaseGround.SUN_X * 0.02, m.y - 0.014 + BaseGround.SUN_Y * 0.02, size * 0.5, size * flat * 0.45, turn), c.times(1.18, 0.8))
    }

    /** Boards across the way, laid on the mud. */
    private fun Paint.planks(l: Lane, stronger: List<Shape>) {
        val step = 0.105
        l.every(step).forEach { (q, along) ->
            if (stronger.any { it.contains(q.x, q.y) } || concrete.contains(q.x, q.y)) return@forEach
            val w = l.width / 2 * r.between(0.92, 1.06)
            val a = step / 2 - 0.009
            val skew = r.between(-0.012, 0.012)
            fun board(up: Double) = path(listOf(-a to -w, a to -w, a to w, -a to w).map { (u, o) -> P(q.x + along.x * (u + o * skew * 4), q.y + along.y * (u + o * skew * 4)).beside(along, o).let { P(it.x - up, it.y - up) } }, closed = true)
            fill(board(-0.012), rgb(28, 21, 14, 0.55))
            fill(board(0.0), rgb(70, 54, 36))
            if (r.nextDouble() < 0.03) return@forEach
            val c = listOf(rgb(142, 117, 83), rgb(128, 105, 75), rgb(150, 128, 96), rgb(120, 104, 82)).random(r).times(r.between(0.92, 1.08))
            fill(board(0.014), c)
            // Grain and nails.
            repeat(2) { r.between(-a * 0.7, a * 0.7).let { u -> stroke(line(P(q.x + along.x * u, q.y + along.y * u).beside(along, -w).up(), P(q.x + along.x * u, q.y + along.y * u).beside(along, w).up()), c.times(0.72, 0.5), 0.007) } }
            listOf(-0.8, 0.8).forEach { o -> P(q.x, q.y).beside(along, w * o).up().let { fill(oval(it.x, it.y, 0.008, 0.008), rgb(48, 42, 36, 0.8)) } }
        }
    }

    private fun P.up() = P(x - 0.014, y - 0.014)

    /** Two rows of concrete slabs. */
    private fun Paint.slabs(l: Lane, stronger: List<Shape>) {
        val step = l.width / 2
        l.every(step).forEach { (q, along) ->
            listOf(-1, 1).forEach { s ->
                val m = q.beside(along, s * step / 2)
                if (stronger.any { it.contains(m.x, m.y) } || concrete.contains(m.x, m.y)) return@forEach
                val h = step / 2 - 0.008
                fun slab(k: Double) = path(listOf(-h to -h, h to -h, h to h, -h to h).map { (u, o) -> P(m.x + along.x * u * k, m.y + along.y * u * k).beside(along, o * k) }, closed = true)
                fill(slab(1.14), rgb(58, 54, 44, 0.75))
                val c = rgb(156, 152, 142).times(r.between(0.88, 1.06))
                fill(slab(1.0), c.times(0.86))
                fill(slab(0.93), c)
                if (r.nextDouble() < 0.2) crack2(m, h, c)
                if (r.nextDouble() < 0.22) blob(r, m.x + r.between(-h, h), m.y + r.between(-h, h), 0.03 + r.nextDouble() * 0.03, rgb(98, 108, 62, 0.6))
            }
        }
    }

    private fun Paint.crack2(m: P, h: Double, c: Color) = stroke(line(P(m.x - h * r.nextDouble(), m.y - h), P(m.x + h * r.between(-0.4, 0.4), m.y), P(m.x + h * r.nextDouble(), m.y + h)), c.times(0.5, 0.7), 0.009)

    /** Rain that is left over beside the roads and in the wheel tracks. */
    private fun Paint.puddles() = repeat(PUDDLES) { i ->
        val l = lanes[listOf(0, 1, 2, 4, 7)[i % 5]]
        val (q, along) = l.every(0.5).filter { (q, _) -> inside.contains(q.x, q.y) && q.y < layout.gateY - 1 }.random(r)
        val m = q.beside(along, listOf(-1, 1).random(r) * if (l.way == Way.GRAVEL || l.width > 0.6 && l.way == Way.EARTH) 0.17 else l.width / 2 - 0.12)
        val size = r.between(0.08, 0.15)
        val turn = kotlin.math.atan2(along.y, along.x)
        val shape = path(List(26) { val a = it / 26.0 * 2 * PI; val k = size * (1 + 0.18 * sin(3 * a + i) + 0.1 * sin(5 * a)); P(m.x + (cos(a) * 1.7 * cos(turn) - sin(a) * sin(turn)) * k, m.y + (cos(a) * 1.7 * sin(turn) + sin(a) * cos(turn)) * k) }, closed = true)
        stroke(shape, rgb(52, 46, 36, 0.35), 0.05)
        fill(shape, rgb(50, 58, 62, 0.92))
        saved {
            g.clip(shape)
            // The bright sky in the part closer to us.
            for (k in 0..3) fill(oval(m.x + 0.03 + k * 0.012, m.y + 0.03 + k * 0.012, size * (1.3 - k * 0.2), size * (0.9 - k * 0.15), turn), rgb(150, 162, 170, 0.14))
        }
    }

    private fun aside(l: Lane, o: Double): List<P> = l.points.indices.map { i ->
        val a = l.points[maxOf(0, i - 1)]
        val b = l.points[minOf(l.points.size - 1, i + 1)]
        val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
        P(l.points[i].x + (a.y - b.y) / d * o, l.points[i].y + (b.x - a.x) / d * o)
    }

    private fun colorOf(way: Way): Color = when (way) {
        Way.ASPHALT -> rgb(74, 75, 79)
        Way.OLD -> rgb(86, 84, 80)
        Way.GRAVEL -> rgb(166, 156, 132)
        Way.EARTH -> rgb(156, 134, 96)
        Way.PLANKS -> rgb(92, 76, 54, 0.9)
        Way.SLABS -> rgb(120, 112, 92, 0.9)
    }

    private companion object {
        val DUST = rgb(114, 100, 71)
        const val KERB = 0.085
        const val KERB_LONG = 0.12
        const val PUDDLES = 9

        /** Width of a paved side road. */
        const val NARROW = 0.84

        /** Radius of the place where the cars turn, and the first stage that has one. */
        const val TURN = 1.15
        const val TURN_FROM = 3
    }
}
