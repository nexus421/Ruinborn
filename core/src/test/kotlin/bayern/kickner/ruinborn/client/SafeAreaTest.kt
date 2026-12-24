package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.ui.DialogSpace
import bayern.kickner.ruinborn.client.ui.DisplayEdges
import bayern.kickner.ruinborn.client.ui.SafeArea
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SafeAreaTest {
    @Test
    fun squareDisplayKeepsTheFullWidthAndHeight() {
        assertEquals(SafeArea(), SafeArea.of(DisplayEdges(), 0.67f))
    }

    /** The corner circle of the bar must lie inside the corner circle of the display, and touch it (no wasted space). */
    @Test
    fun barsTouchTheRoundedCornerFromInside() {
        for (radius in listOf(40f, 60f, 87f, 120f)) {
            val side = SafeArea.SIDE
            val margin = SafeArea.cornerMargin(radius, side)
            val bar = SafeArea.PANEL_RADIUS
            val distance = hypot(radius - side - bar, radius - margin - bar)
            assertTrue(margin > 0f)
            assertEquals(radius, distance + bar, 0.01f)
        }
    }

    @Test
    fun smallCornersNeedNoMargin() {
        assertEquals(0f, SafeArea.cornerMargin(SafeArea.PANEL_RADIUS + SafeArea.SIDE, SafeArea.SIDE))
        assertEquals(0f, SafeArea.cornerMargin(5f, SafeArea.SIDE))
    }

    @Test
    fun theLargerOfCutoutAndCornerCounts() {
        val a = SafeArea.of(DisplayEdges(cutoutTop = 150, cornerTop = 130, cornerBottom = 130), 0.5f)
        assertEquals(75f, a.top)
        assertEquals(SafeArea.cornerMargin(65f, SafeArea.SIDE), a.bottom)
        assertEquals(SafeArea.SIDE, a.side)
        val b = SafeArea.of(DisplayEdges(cutoutTop = 2, cornerTop = 130), 0.5f)
        assertEquals(SafeArea.cornerMargin(65f, SafeArea.SIDE), b.top)
        assertEquals(0f, b.bottom)
    }

    @Test
    fun dialogsStayInsideTheSafeArea() {
        for (safe in listOf(SafeArea(), SafeArea(100f, 36f, 10f), SafeArea(200f, 180f, 10f))) for (keyboard in listOf(0f, 500f)) {
            val s = DialogSpace.of(1600f, keyboard, safe)
            assertTrue(s.centerY + s.maxHeight / 2 <= 1600f - safe.top, "top with $safe and keyboard $keyboard")
            assertTrue(s.centerY - s.maxHeight / 2 >= maxOf(keyboard, safe.bottom), "bottom with $safe and keyboard $keyboard")
        }
    }

    /** Positions on displays without cutout and rounded corners stay as they were. */
    @Test
    fun dialogsOnSquareDisplaysAreUnchanged() {
        assertEquals(DialogSpace(980f, 650f), DialogSpace.of(1280f, 0f, SafeArea()))
        assertEquals(DialogSpace(690f, 900f), DialogSpace.of(1280f, 500f, SafeArea()))
    }
}
