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

        /** Corner radius of the bars (`Theme.bar`). */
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

/** Vertical space for a dialog in stage units: at most [maxHeight] high, with its lower edge at [bottom]. */
data class DialogSpace(val maxHeight: Float, val bottom: Float, val padBottom: Float) {
    companion object {
        const val MIN_HEIGHT = 220f

        /** A strip above the dialog stays free, tapping it closes the dialog. */
        const val FREE_TOP = 90f
        private const val PAD = 22f

        /** Phones report the keyboard a little too low when it shows suggestions. */
        private const val KEYBOARD_PAD = 55f

        /** Dialogs stand on the lower edge of the screen, or on the keyboard while it is open. */
        fun of(stageHeight: Float, keyboardTop: Float, safe: SafeArea): DialogSpace {
            val top = safe.top + if (keyboardTop > 0f) FREE_TOP / 3 else FREE_TOP
            return DialogSpace((stageHeight - top - keyboardTop).coerceAtLeast(MIN_HEIGHT), keyboardTop, if (keyboardTop > 0f) KEYBOARD_PAD else PAD + safe.bottom)
        }
    }
}
