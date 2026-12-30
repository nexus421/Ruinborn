package bayern.kickner.ruinborn.client.render

/**
 * Pictures that may wait. Figures are on another page than the landscape, and every change of the page costs time. So they wait here until something is
 * drawn that touches them, or until the end. Whatever overlaps is still drawn in the order it came in, the finished picture is the same.
 */
class Later<C, T>(private val draw: (C, T) -> Unit) {
    private val things = ArrayList<T>()

    /** Left, bottom, right and top of each of them. */
    private var boxes = FloatArray(4 * 64)

    fun add(thing: T, x: Float, y: Float, width: Float, height: Float) {
        val i = things.size * 4
        if (i == boxes.size) boxes = boxes.copyOf(boxes.size * 2)
        boxes[i] = x
        boxes[i + 1] = y
        boxes[i + 2] = x + width
        boxes[i + 3] = y + height
        things += thing
    }

    /** Has to be called before anything else is drawn into this rectangle. */
    fun touch(canvas: C, x: Float, y: Float, width: Float, height: Float) {
        for (i in 0 until things.size * 4 step 4) {
            if (x < boxes[i + 2] && x + width > boxes[i] && y < boxes[i + 3] && y + height > boxes[i + 1]) return flush(canvas)
        }
    }

    /** Draws all of them. */
    fun flush(canvas: C) {
        for (i in things.indices) draw(canvas, things[i])
        things.clear()
    }
}
