package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import kotlin.math.hypot
import kotlin.random.Random

/** One of the zombies before the gate. [hammers] = he stands at it. [moment] 0 to 1 = where in his step he stopped. */
class Waiter(val unit: UnitSprite, val x: Float, val y: Float, val yaw: Float, val hammers: Boolean, val moment: Float)

/**
 * The crowd before the gate while an alarm runs (concept section 12). No formation: most of them press against the gate, the others follow in clumps and
 * some come late. Every alarm has an arrangement of its own, and it stays the same until the end.
 */
object Horde {
    /** Place relative to the gate and size in tiles, [n] zombies. */
    private class Clump(val x: Float, val y: Float, val wide: Float, val deep: Float, val n: Int)

    private val CLUMPS = listOf(
        Clump(0.2f, 0.95f, 1.35f, 0.5f, 15), Clump(0.1f, 1.7f, 1.25f, 0.6f, 13), Clump(-0.6f, 2.5f, 0.9f, 0.6f, 7), Clump(0.8f, 2.9f, 0.6f, 0.5f, 3), Clump(-0.2f, 4.2f, 1.4f, 1.1f, 4),
    )

    /** Nobody stands closer to the wall. Whoever is within [AT_THE_GATE] can reach it. */
    private const val FREE = 0.5f
    private const val AT_THE_GATE = 1.2f
    private const val HAMMERS = 0.7f

    /** Everybody looks at the gate, but nobody exactly. In degrees. */
    private const val ASIDE = 28f

    /** Distance on the display in units: shoulder to shoulder, but nobody hides somebody else. A big one needs more room. */
    private const val SIDE = 17f
    private const val UP = 11f
    private const val BIG = 1.5f

    /** What waits here is what comes in the minigame. */
    private fun mix(t: SiegeTheme): List<Pair<UnitSprite, Float>> = when (t) {
        SiegeTheme.FOG -> mix(0.52f, 0.28f, 0.12f, 0.08f)
        SiegeTheme.PACK -> mix(0.32f, 0.58f, 0.05f, 0.05f)
        SiegeTheme.TANK -> mix(0.34f, 0.12f, 0.46f, 0.08f)
        SiegeTheme.TWINS -> mix(0.50f, 0.22f, 0.12f, 0.16f)
    }

    private fun mix(zombie: Float, biter: Float, armored: Float, basher: Float) =
        listOf(UnitSprite.ZOMBIE to zombie, UnitSprite.BITER to biter, UnitSprite.ARMORED to armored, UnitSprite.BASHER to basher)

    /** [seed] = the one of the alarm. ([gateX], [gateY]) = middle of the gate in tiles. */
    fun of(seed: Int, theme: SiegeTheme, gateX: Float, gateY: Float): List<Waiter> = buildList {
        val r = Random(seed)
        fun bell() = (r.nextFloat() + r.nextFloat() + r.nextFloat()) / 1.5f - 1f
        for (c in CLUMPS) {
            var left = c.n
            var tries = 0
            while (left > 0 && tries++ < 400) {
                val x = gateX + c.x + bell() * c.wide
                val y = gateY + c.y + bell() * c.deep
                var share = r.nextFloat()
                val unit = mix(theme).firstOrNull { (_, part) -> share -= part; share < 0f }?.first ?: UnitSprite.ZOMBIE
                val sx = Iso.screenX(x, y)
                val sy = Iso.screenY(x, y)
                val tight = any { o -> hypot((Iso.screenX(o.x, o.y) - sx) / SIDE, (Iso.screenY(o.x, o.y) - sy) / UP) < if (unit == UnitSprite.BASHER || o.unit == UnitSprite.BASHER) BIG else 1f }
                if (y < gateY + FREE || tight) continue
                add(Waiter(unit, x, y, Yaw.norm(Yaw.of(gateX - x, gateY - y) + bell() * ASIDE), y < gateY + AT_THE_GATE && r.nextFloat() < HAMMERS, r.nextFloat()))
                left--
            }
        }
    }
}
