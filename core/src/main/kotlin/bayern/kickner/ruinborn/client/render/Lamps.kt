package bayern.kickner.ruinborn.client.render

/** A light that belongs to somebody on the map or in the base (E-171). Places and lengths are in tiles, so it lies flat on the ground. */
sealed class Lamp {
    abstract val glow: Glow
    abstract val power: Float

    /** From ([x], [y]) towards [yaw]. It is [near] wide on both sides where it begins and [far] where it ends. */
    data class Beam(val x: Float, val y: Float, val yaw: Float, val length: Float, val near: Float, val far: Float, override val power: Float = 1f, override val glow: Glow = Glow.LAMP) : Lamp()

    /** Around a lamp that hangs [up] units above ([x], [y]). [radius] in units. */
    data class Spot(val x: Float, val y: Float, val up: Float, val radius: Float, override val power: Float, override val glow: Glow) : Lamp()
}

/** What somebody carries: the [light] that makes the night around him brighter, and a [shine] on the ground that whatever stands there covers. */
class Lit(val light: List<Lamp>, val shine: Lamp.Beam? = null)

/** Who has which lamp. Only people who live there have one, abandoned places stay dark. */
object Lamps {
    /** Headlights and tail lights of a jeep that is on its way. */
    fun jeep(x: Float, y: Float, yaw: Float): Lit {
        val fx = x + Yaw.x(yaw) * JEEP_FRONT
        val fy = y + Yaw.y(yaw) * JEEP_FRONT
        fun beam(length: Float, far: Float, power: Float = 1f) = Lamp.Beam(fx, fy, yaw, length, JEEP_LAMPS, far, power)
        return Lit(
            listOf(
                // Bright right in front of it and fainter with every step.
                beam(3.2f, 1.05f), beam(2.4f, 0.75f), beam(1.5f, 0.45f),
                Lamp.Spot(fx, fy, 9f, 26f, 1f, Glow.LAMP),
                Lamp.Spot(x - Yaw.x(yaw) * JEEP_BACK, y - Yaw.y(yaw) * JEEP_BACK, 6f, 24f, 0.8f, Glow.RED),
            ),
            beam(2.6f, 0.8f, SHINE),
        )
    }

    /** The first of a march shows the others the way. */
    fun torch(x: Float, y: Float, yaw: Float): Lit {
        val fx = x + Yaw.x(yaw) * HAND
        val fy = y + Yaw.y(yaw) * HAND
        fun beam(length: Float, far: Float, power: Float) = Lamp.Beam(fx, fy, yaw, length, 0.05f, far, power)
        return Lit(listOf(beam(1.8f, 0.5f, 0.85f), beam(1.1f, 0.3f, 0.85f), Lamp.Spot(x, y, 8f, 42f, 0.6f, Glow.LAMP)), beam(1.5f, 0.42f, SHINE))
    }

    /** Beside whoever works on a field. */
    fun gatherer(x: Float, y: Float): Lit = Lit(listOf(Lamp.Spot(x, y, 6f, 80f, 0.9f, Glow.LAMP)))

    /** From the middle of the jeep to its headlights and to its tail lights, and from its middle line to one of them. */
    private const val JEEP_FRONT = 0.3f
    private const val JEEP_BACK = 0.36f
    private const val JEEP_LAMPS = 0.16f
    private const val HAND = 0.08f
    private const val SHINE = 0.34f
}
