package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.BaseContent
import bayern.kickner.ruinborn.client.render.BaseLook
import bayern.kickner.ruinborn.client.render.BaseRenderer
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.Spot
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.FortressSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.Plot
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Texture
import kotlin.math.max
import kotlin.math.min
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The own base the way the renderer really draws it (E-72, E-137), pixel by pixel: every wall is closed and ends in its towers, and nothing
 * that stands behind is drawn over something in front. For all eight looks of the standard base and all eight fortresses on each of them.
 */
class BasePictureTest {
    private val layout by lazy { TestApp.game.assets.layout }
    private val renderer by lazy { BaseRenderer(TestApp.game.assets) }

    /** The light of the night is a frame buffer. One that is left over makes `BossOnThePhoneTest` fail if it runs later. */
    @AfterTest
    fun free() = renderer.dispose()

    /** Ground something stands on, in tiles. */
    private class Box(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        fun behind(o: Box) = (x1 <= o.x0 + EDGE || y1 <= o.y0 + EDGE) && (o.x1 <= x0 + EDGE || o.y1 <= y0 + EDGE).not()
    }

    /** A drawn picture and the point ([x], [y]) in tiles it stands on. */
    private class Thing(val shot: Shot, sx: Float, sy: Float) {
        val name = shot.name
        val x = Iso.worldX(sx, sy)
        val y = Iso.worldY(sx, sy)
        val wall = name.startsWith("wall-")
        val tower = name.startsWith("tower")
        val barrier = wall || tower || name.startsWith("post") || name == "gate"
        private val alongX = "-x" in name

        fun solid(px: Float, py: Float) = shot.solid(px, py)

        private fun box(hx: Float, hy: Float = hx) = Box(x - hx, y - hy, x + hx, y + hy)

        /** A wall runs from tile to tile. [inLine]: only its middle, next to other walls and to the towers it ends in. */
        fun ground(inLine: Boolean): Box = when {
            wall -> (if (inLine) 0.1f else 0.5f).let { if (alongX) box(it, 0.15f) else box(0.15f, it) }
            tower -> box(0.25f)
            name == "gate" -> box(1.4f, 0.15f)
            name.startsWith("post") -> box(0.08f)
            name.startsWith("building/home") -> box(0.35f)
            name.startsWith("building/watchtower") -> box(0.25f)
            name.startsWith("building/hq") || name.startsWith("building/fort") -> box(1.3f)
            name.startsWith("building/") -> box(0.8f)
            name.startsWith("container") || name.startsWith("tent") -> box(0.3f)
            else -> box(0f)
        }

        override fun toString() = "$name %.1f/%.1f".format(x, y)
    }

    private val defs: Map<String, SpriteDef> = (BaseSprite.entries.flatMap { b -> b.looks.map { it.def } } + FortressSprite.entries.map { it.hq }).associateBy { it.region } +
        DecoSprite.entries.associate { it.def.region to it.def }

    /** Everything drawn for a base with a headquarters of [level]. */
    private fun shots(level: Int, skin: Cosmetic? = null, night: Float = 0f, lively: Boolean = false): List<Shot> {
        val types = layout.plots.associate { it.plot to (it.type ?: it.plot.fixedType!!) }
        renderer.show(BaseContent(level, layout.arrange(types).values.map { Spot(it, types[it.plot], level, null) }))
        val cam = OrthographicCamera(4_000f, 3_000f).apply { position.set(0f, Iso.screenY(10f, 10f), 0f); update() }
        val look = BaseLook(0f, 0, night = night, skin = skin, lively = lively)
        load(types.values.map { SpriteMap.building(it).at(level) } + (BaseSprite.HOME.looks + BaseSprite.WATCHTOWER.looks).map { it.def } + listOfNotNull(SpriteMap.fortress(skin)?.hq))
        val seen = RecordedBatch()
        renderer.prepare(seen.batch, cam, look)
        renderer.render(seen.batch, cam, look)
        return seen.shots
    }

    /** Everything that stands in the base, in the order it is drawn. People, lights and signs are left out. */
    private fun drawn(level: Int, skin: Cosmetic? = null): List<Thing> = shots(level, skin).mapNotNull { s ->
        val def = defs[s.name]
        val r = s.region
        val k = s.width / s.w
        when {
            s.name == DecoSprite.FLAG.def.region -> null
            def != null -> Thing(s, s.left + (def.anchorX - (r?.offsetX ?: 0f)) * k, s.bottom + (def.anchorY - (r?.offsetY ?: 0f)) * k)
            // Everything else in the atlas of the base and of a fortress stands on the middle of its uncut picture.
            r != null && ("base/" in s.file || "building/" in s.file) -> Thing(s, s.left + (r.originalWidth / 2 - r.offsetX) * k, s.bottom + (r.originalHeight / 2 - r.offsetY) * k)
            else -> null
        }
    }

    /** The pictures of the buildings load in the background, the app takes them over once per frame. */
    private fun load(needed: List<SpriteDef>) {
        val pictures = TestApp.game.assets.pictures
        val end = System.currentTimeMillis() + 10_000
        while (true) {
            val missing = needed.map { it.region }.distinct().filter { pictures.get("$it.png") == null }
            if (missing.isEmpty()) return
            assertTrue(System.currentTimeMillis() < end, "Bilder laden nicht: $missing")
            Thread.sleep(1)
            pictures.update()
        }
    }

    private fun wrong(things: List<Thing>): List<String> = things.flatMapIndexed { i, first ->
        things.drop(i + 1).filter { second ->
            val inLine = first.barrier && second.barrier
            second.ground(inLine).behind(first.ground(inLine)) && overlap(first, second) > FEW || second.wall && first.tower && second.growsOutOf(first)
        }.map { "$it über $first" }
    }

    /** A wall starts at the side of a tower, not in the middle of it. */
    private fun Thing.growsOutOf(tower: Thing) = HEIGHTS.any { z -> solid(Iso.screenX(tower.x, tower.y), Iso.screenY(tower.x, tower.y) + z) }

    /** Points of the screen at which both are solid. */
    private fun overlap(a: Thing, b: Thing): Int {
        var n = 0
        val (p, q) = a.shot to b.shot
        var y = max(p.bottom, q.bottom)
        while (y < min(p.bottom + p.height, q.bottom + q.height)) {
            var x = max(p.left, q.left)
            while (x < min(p.left + p.width, q.left + q.width)) {
                if (a.solid(x, y) && b.solid(x, y)) n++
                x += STEP
            }
            y += STEP
        }
        return n
    }

    /** Places along the wall that let the light through, in tiles. The gate is open. */
    private fun holes(things: List<Thing>): List<String> {
        val barrier = things.filter { it.barrier }
        return layout.wall.flatMapIndexed { i, (ax, ay) ->
            val (bx, by) = layout.wall[(i + 1) % layout.wall.size]
            val steps = ((max(ax, bx) - min(ax, bx) + max(ay, by) - min(ay, by)) * 20).toInt()
            (0..steps).map { ax + (bx - ax) * it / steps to ay + (by - ay) * it / steps }
        }.filterNot { (x, y) -> y == layout.gate.y && x > layout.gate.from + 0.1f && x < layout.gate.to - 0.1f }.flatMap { (x, y) ->
            HEIGHTS.filter { z -> barrier.none { it.solid(Iso.screenX(x, y), Iso.screenY(x, y) + z) } }.map { "%.2f/%.2f in Höhe %.0f".format(x, y, it) }
        }
    }

    private val skins = Cosmetic.entries.filter { SpriteMap.fortress(it) != null }

    @Test
    fun standardBasesAreClosedAndInOrder() {
        val problems = BaseRenderer.STAGES.flatMap { level ->
            val things = drawn(level)
            assertTrue(things.size > 120 && things.any { it.wall }, "$level: ${things.size}")
            // The palisade of the first camp is not finished yet, it has gaps on purpose.
            (if (level == 1) emptyList() else holes(things)) + wrong(things).map { "HQ $level: $it" }
        }
        assertEquals(emptyList(), problems.take(20), "${problems.size} Fehler")
    }

    @Test
    fun fortressesAreClosedAndInOrderAtEveryLevel() {
        assertEquals(FortressSprite.entries.size, skins.size)
        val problems = skins.flatMap { skin ->
            BaseRenderer.STAGES.flatMap { level ->
                val things = drawn(level, skin)
                val look = SpriteMap.fortress(skin)!!
                // Nothing of the standard wall is left, and all levels wear the same.
                val worn = things.filter { it.barrier || it.name == look.hq.region }
                assertEquals(listOf(75, 7, 1, 1), listOf("wall-", "tower", "gate", look.hq.region).map { n -> worn.count { it.name.startsWith(n) } })
                assertTrue(things.none { it.name.startsWith("building/hq") || it.name.startsWith("building/watchtower") || it.name.startsWith("post") })
                (holes(things) + wrong(things)).map { "$look, HQ $level: $it" }
            }
        }
        assertEquals(emptyList(), problems.take(20), "${problems.size} Fehler")
    }

    /** A tall headquarters is tapped at its top, not only on its plot. */
    @Test
    fun theWornHeadquartersIsTappedWhereItIsSeen() {
        val hq = layout.plots.single { it.plot == Plot.HQ }
        val x = Iso.screenX(hq.cx, hq.cy)
        val y = Iso.screenY(hq.cx, hq.cy)
        /** Everything one taps along the middle of a headquarters with this height, where no other plot lies on the ground. */
        fun tapped(def: SpriteDef) = (0..((def.height - def.anchorY) / def.scale * 0.8f).toInt() step 4).map { it.toFloat() }
            .filter { up -> layout.plots.none { it.plot != Plot.HQ && it.contains(Iso.worldX(x, y + up), Iso.worldY(x, y + up)) } }.map { renderer.plotAt(x, y + it) }
        skins.forEach { skin ->
            drawn(1, skin)
            assertEquals(setOf<Plot?>(Plot.HQ), tapped(SpriteMap.fortress(skin)!!.hq).toSet(), "$skin")
        }
        // Without it the hut of a new base is far lower, there is the grass behind it.
        drawn(1)
        assertTrue(tapped(FortressSprite.ROCKET_BASE.hq).any { it != Plot.HQ })
    }

    /** With a fortress nobody stands on a wall that is not there, and its own lamps shine where they are painted. */
    @Test
    fun aFortressBringsItsOwnLightAndFlag() {
        val tower = layout.wall[4].let { (x, y) -> Iso.screenX(x, y) to Iso.screenY(x, y) }
        fun List<Shot>.halos() = filter { it.name == "glow" && it.width == it.height && it.width < 60f }.map { it.left + it.width / 2 to it.bottom + it.height / 2 }
        fun List<Shot>.soldiers() = count { it.name.startsWith("unit/soldier") }
        BaseRenderer.STAGES.filter { it >= 35 }.forEach { level ->
            val standard = shots(level, night = 1f)
            assertEquals(0, standard.count { it.name == DecoSprite.FLAG.def.region }, "die Fahne gehört zur Festung")
            skins.forEach { skin ->
                val look = SpriteMap.fortress(skin)!!
                val worn = shots(level, skin, night = 1f)
                val flag = worn.single { it.name == DecoSprite.FLAG.def.region }
                assertTrue(flag.color.b > flag.color.r, "blau wie alles Eigene")
                val hq = worn.single { it.name == look.hq.region }
                assertTrue(flag.left > hq.left && flag.left < hq.left + hq.width && flag.bottom < hq.bottom + hq.height + 40f && flag.bottom > hq.bottom + 40f, "$look: Fahne $flag, Hauptquartier $hq")
                if (level == 35) assertTrue(worn.soldiers() < standard.soldiers(), "auf den Türmen der alten Mauer steht niemand mehr")
                // The lamp of the front tower: right on its picture, or on the post just above it.
                val lamp = worn.halos().filter { (x, _) -> kotlin.math.abs(x - tower.first) < 2f }.filter { (_, y) -> y > tower.second }
                assertEquals(if (look.lamp > 0f) 1 else 0, lamp.size, "$look: $lamp")
                val picture = worn.filter { it.name == "tower" }.minBy { kotlin.math.abs(it.left + it.width / 2 - tower.first) + kotlin.math.abs(it.bottom - tower.second) }
                lamp.forEach { (x, y) -> assertTrue((-4..4).any { dy -> (-6..6).any { dx -> picture.solid(x + dx, y + dy) } }, "$look: die Lampe hängt in der Luft") }
            }
        }
    }

    @Test
    fun onlyTheWornFortressStaysInMemory() {
        skins.forEach { drawn(50, it) }
        val before = Texture.getNumManagedTextures()
        repeat(3) { skins.forEach { drawn(50, it) } }
        assertEquals(before, Texture.getNumManagedTextures())
    }

    private companion object {
        const val EDGE = 0.02f

        /** Grid on the screen in units, and how many common points are only the outlines. */
        const val STEP = 2f
        const val FEW = 8

        /** Between the ground and the top of the lowest wall. */
        val HEIGHTS = listOf(6f, 16f, 26f)
    }
}
