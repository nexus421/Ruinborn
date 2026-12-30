package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import kotlin.math.abs

/** Marches that have to do with the gate of the base at ([x], [y]): a rally starts at the base of its leader. */
fun List<MarchDto>.throughTheGateOf(x: Int, y: Int): List<MarchDto> = filter { it.state != MarchState.OUTBOUND || it.fromX == x && it.fromY == y }

/** Somebody of an own march on the way through the gate. [walked] tiles since he started, for his legs. */
class Marcher(val unit: UnitSprite, val x: Float, val y: Float, val yaw: Float, val walked: Float, val speed: Float, val fade: Float)

/**
 * Own marches leave the base through the gate and come back the same way, seen from inside. Where they are only depends on the time of the server:
 * whoever sets out starts at the rally point, whoever comes home is in the gate at the moment he arrives. Whoever is called back or finds his target
 * before he has vanished in the fog turns around on the spot.
 */
class Convoy(points: List<List<Float>>, private val gateY: Float) {
    private val way = Way(points.flatten())
    private val back = Way(points.reversed().flatten())

    /** Way from the fog to the gate. */
    private val untilGate = (0..400).map { back.length * it / 400 }.first { back.at(it); back.y <= gateY }

    /**
     * Whoever has arrived is no longer in the state, but still walks through the yard. The same goes for those who have set out: the state may already
     * know what has become of them while they are still on their way to the fog. By the id of the march.
     */
    private val arrived = LinkedHashMap<Long, MarchDto>()
    private val left = LinkedHashMap<Long, MarchDto>()

    fun marchers(marches: List<MarchDto>, now: Long): List<Marcher> = buildList {
        marches.forEach { m ->
            if (m.state == MarchState.OUTBOUND) left[m.id] = m
            if (m.state == MarchState.RETURNING && m.arriveAt - now < COMING_MS) arrived[m.id] = m
        }
        arrived.values.removeAll { abs(now - it.arriveAt) > COMING_MS }
        left.values.removeAll { turned(it) == null && (it.departAt - now > COMING_MS || walked(it, now - it.departAt) > way.length + count(it) * GAP) }
        listOf(arrived, left).forEach { while (it.size > MOST) it -= it.keys.first() }
        left.values.forEach { m ->
            val turned = turned(m)
            if (turned == null) walk(m, walked(m, now - m.departAt), way, this) else walkBack(m, turned, walked(m, now - arrived.getValue(m.id).departAt), this)
        }
        arrived.values.forEach { m ->
            // The state can come when they are in the middle of the way already: nobody stands there from one moment to the next.
            if (left[m.id]?.let(::turned) == null) walk(m, walked(m, now - m.arriveAt) + untilGate, back, this, smooth((now - m.departAt) / 1000f))
        }
    }

    private fun walked(m: MarchDto, ms: Long) = ms / 1000f * speed(unit(m))

    /** How far [m] had walked when it turned around, `null` if it was behind the fog by then. */
    private fun turned(m: MarchDto): Float? = arrived[m.id]?.let { walked(m, it.departAt - m.departAt) }?.takeIf { it < way.length }

    /** [far] = how many tiles the first one has walked. The others follow in a line. */
    private fun walk(m: MarchDto, far: Float, on: Way, all: MutableList<Marcher>, fade: Float = 1f) = repeat(count(m)) { i ->
        val s = far - i * GAP
        if (s <= 0f || s >= on.length) return@repeat
        on.at(s)
        all += Marcher(unit(m), on.x, on.y, on.yaw, s, speed(unit(m)), fade * smooth(s / 0.4f) * smooth((on.length - s) / 1.2f))
    }

    /** They turned around after [turned] tiles and have walked [far] since then. */
    private fun walkBack(m: MarchDto, turned: Float, far: Float, all: MutableList<Marcher>) = repeat(count(m)) { i ->
        val s = turned - i * GAP - far
        if (s <= 0f) return@repeat
        way.at(s)
        all += Marcher(unit(m), way.x, way.y, Yaw.norm(way.yaw + 180f * smooth(far / 0.24f)), turned - i * GAP + far, speed(unit(m)), smooth(s / 0.4f) * smooth((way.length - s) / 1.2f))
    }

    private fun count(m: MarchDto) = if (unit(m) == UnitSprite.JEEP) 1 else if (m.kind == MarchKind.GATHER) 2 else figuresOf(m.troopCount)

    private fun unit(m: MarchDto) = when (m.kind) {
        MarchKind.SCOUT -> UnitSprite.JEEP
        MarchKind.GATHER -> UnitSprite.WORKER
        else -> UnitSprite.SOLDIER
    }

    private fun speed(unit: UnitSprite) = if (unit == UnitSprite.JEEP) 0.8f else 0.3f

    private companion object {
        const val COMING_MS = 45_000L

        /** More marches at once are not kept. */
        const val MOST = 8

        /** Distance from one to the next in tiles. */
        const val GAP = 0.46f
    }
}
