package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.HospitalLoad
import bayern.kickner.ruinborn.client.render.Labels
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertTrue

/** Bars inside a rounded label are rounded themselves. Square corners would stick out of it. */
class LabelBarsTest {
    private class Part(val region: Any?, val x: Float, val w: Float, val h: Float)

    /** Everything [paint] draws as a region with a place and a size. */
    private fun parts(paint: (Batch) -> Unit): List<Part> {
        val drawn = mutableListOf<Part>()
        val batch = Proxy.newProxyInstance(Batch::class.java.classLoader, arrayOf(Batch::class.java)) { _, m, args ->
            if (m.name == "draw" && args.size == 5 && args[0] is TextureRegion) drawn += Part(args[0], args[1] as Float, args[3] as Float, args[4] as Float)
            when (m.returnType) {
                Color::class.java -> Color.WHITE
                Float::class.java -> 0f
                Boolean::class.java -> false
                Int::class.java -> 0
                else -> null
            }
        } as Batch
        paint(batch)
        return drawn
    }

    @Test
    fun noBarHasSquareCorners() {
        TestApp.start(normalWorld.state, normalWorld::answer)
        val assets = TestApp.game.assets
        val labels = Labels(assets)
        val white = assets.sprites.white
        val glow = assets.sprites.shape("glow").keyFrames[0]
        listOf(0.01f, 0.3f, 0.64f, 0.97f, 1f).forEach { share ->
            mapOf<String, (Batch) -> Unit>(
                "Boss" to { b -> labels.boss(b, 0f, 0f, "Boss 64 % · 38:00", share) },
                "Bauzeit" to { b -> labels.progress(b, 0f, 0f, "12:34", share, Labels.BLUE) },
                "Lazarett" to { b -> labels.wounded(b, 0f, 0f, HospitalLoad((share * 1_000).toLong(), 1_001), 1f) },
            ).forEach { (name, paint) ->
                // A warning shines behind everything else.
                val all = parts(paint).dropWhile { it.region === glow }
                // The edge comes first, then the plate itself: two round ends and the middle each.
                val plate = all.drop(3).take(3)
                val height = plate.first().h
                val left = plate.minOf { it.x }
                val right = plate.maxOf { it.x + it.w }
                val square = all.drop(6).filter { it.region === white && it.h == height && it.w > 0f }
                square.forEach { p ->
                    assertTrue(p.x >= left + height / 2 - 0.01f && p.x + p.w <= right - height / 2 + 0.01f, "$name bei $share: eckig von ${p.x} bis ${p.x + p.w} in $left bis $right")
                }
                val ends = all.drop(6).filter { it.region !== white && it.h == height && it.w == height / 2 }
                assertTrue(ends.size == 2, "$name bei $share: zwei runde Enden, nicht ${ends.size}")
                assertTrue(ends.all { it.x >= left - 0.01f && it.x + it.w <= right + 0.01f }, "$name bei $share ragt heraus")
            }
        }
    }
}
