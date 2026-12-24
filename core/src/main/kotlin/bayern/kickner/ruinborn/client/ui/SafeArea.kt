package bayern.kickner.ruinborn.client.ui

import kotlin.math.max
import kotlin.math.sqrt

/** What the display hides at its edges, in pixels: camera cutouts and rounded corners. The launcher reports it. */
data class DisplayEdges(val cutoutTop: Int = 0, val cutoutBottom: Int = 0, val cornerTop: Int = 0, val cornerBottom: Int = 0)

/** Distance of bars and dialogs to the display edges in stage units (concept section 12, E-60). */
data class SafeArea(val top: Float = 0f, val bottom: Float = 0f, val side: Float = 0f) {
    companion object {
        /** Side margin on displays with rounded corners. Every unit here saves several at the top and bottom. */
        const val SIDE = 10f

        /** Corner radius of the bars (`Theme.panel`). */
        const val PANEL_RADIUS = 14f

        fun of(edges: DisplayEdges, unitsPerPixel: Float): SafeArea {
            val side = if (max(edges.cornerTop, edges.cornerBottom) > 0) SIDE else 0f
            return SafeArea(
                top = max(edges.cutoutTop * unitsPerPixel, cornerMargin(edges.cornerTop * unitsPerPixel, side)),
                bottom = max(edges.cutoutBottom * unitsPerPixel, cornerMargin(edges.cornerBottom * unitsPerPixel, side)),
                side = side,
            )
        }

        /**
         * Smallest distance to the upper or lower edge at which a bar with rounded corners, [side] away from the left and
         * right edge, lies completely inside a display corner with this [radius].
         */
        fun cornerMargin(radius: Float, side: Float): Float {
            val r = radius - PANEL_RADIUS
            val dx = r - side
            return if (dx <= 0f) 0f else r - sqrt(r * r - dx * dx)
        }
    }
}

/** Vertical space for a dialog in stage units: at most [maxHeight] high, centered around [centerY]. */
data class DialogSpace(val maxHeight: Float, val centerY: Float) {
    companion object {
        const val MIN_HEIGHT = 220f
        private const val GAP = 10f

        /** Without a keyboard the dialog stays between the bars, with one it uses all the space above it. */
        fun of(stageHeight: Float, keyboardTop: Float, safe: SafeArea): DialogSpace {
            val open = keyboardTop > 0f
            val top = max(if (open) 35f else 140f, safe.top + GAP)
            val bottom = if (open) keyboardTop + 55f else max(160f, safe.bottom + GAP)
            return DialogSpace((stageHeight - top - bottom).coerceAtLeast(MIN_HEIGHT), (stageHeight - top + bottom) / 2)
        }
    }
}
