package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.Later
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Figures of the map wait until something touches them. Nobody may see that. */
class LaterTest {
    private class Box(val id: Int, val waits: Boolean, val x: Float, val y: Float, val w: Float, val h: Float) {
        fun touches(o: Box) = x < o.x + o.w && x + w > o.x && y < o.y + o.h && y + h > o.y
    }

    private fun paint(boxes: List<Box>): List<Box> {
        val canvas = ArrayList<Box>()
        val later = Later<MutableList<Box>, Box> { c, b -> c += b }
        boxes.forEach { b ->
            if (b.waits) later.add(b, b.x, b.y, b.w, b.h) else {
                later.touch(canvas, b.x, b.y, b.w, b.h)
                canvas += b
            }
        }
        later.flush(canvas)
        return canvas
    }

    @Test
    fun whateverOverlapsKeepsItsOrder() {
        val r = Random(5)
        repeat(300) { round ->
            val boxes = List(120) { Box(it, r.nextInt(3) == 0, r.nextFloat() * 900, r.nextFloat() * 900, 5 + r.nextFloat() * 90, 5 + r.nextFloat() * 90) }
            val painted = paint(boxes)
            assertEquals(boxes.map { it.id }.toSet(), painted.map { it.id }.toSet(), "Runde $round")
            assertEquals(boxes.size, painted.size)
            painted.forEachIndexed { i, a -> for (j in i + 1 until painted.size) if (a.touches(painted[j])) assertTrue(a.id < painted[j].id, "Runde $round: ${a.id} liegt unter ${painted[j].id}") }
        }
    }

    @Test
    fun figuresThatNobodyTouchesAreDrawnTogether() {
        val row = List(40) { Box(it, it % 2 == 0, it * 100f, 0f, 60f, 60f) }
        val painted = paint(row)
        assertEquals(1, painted.zipWithNext().count { (a, b) -> a.waits != b.waits })
    }
}
