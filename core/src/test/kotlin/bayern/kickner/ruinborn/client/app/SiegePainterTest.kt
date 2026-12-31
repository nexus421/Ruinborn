package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.KeyValueStore
import bayern.kickner.ruinborn.client.siege.FieldSelection
import bayern.kickner.ruinborn.client.siege.FieldView
import bayern.kickner.ruinborn.client.siege.SiegeEffects
import bayern.kickner.ruinborn.client.siege.SiegePainter
import bayern.kickner.ruinborn.client.siege.SiegePictures
import bayern.kickner.ruinborn.client.siege.siegeWall
import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTile
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.Zombie
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The order in which the field of the minigame is drawn, where everybody stands, and how much work it is. */
class SiegePainterTest {
    private val numbers = RULES.balance.siege
    private val saved = HashMap<String, String?>()
    private val settings = DisplaySettings(object : KeyValueStore {
        override fun get(key: String) = saved[key]
        override fun put(key: String, value: String?) { saved[key] = value }
    })
    private val pictures = SiegePictures(TestApp.game.assets)
    private val effects = SiegeEffects(settings, Random(1))
    private val painter = SiegePainter(pictures, effects, settings).apply { view = FieldView(0f, 100f, 720f, 1200f) }

    @AfterTest
    fun tearDown() = pictures.dispose()

    private fun run(hq: Int = 100, seed: Int = 3): SiegeRun = SiegeRun(numbers, SiegeConfig(seed, hq, start = if (hq == 100) 50 else 0)).apply {
        listener = effects
        while (offer != null) act(SiegeMove.Pick(0))
    }

    private fun shots(run: SiegeRun, between: Float = 1f, selection: FieldSelection? = null) = RecordedBatch().also { painter.draw(it.batch, run, between, 0.03f, selection) }.shots
    private fun List<Shot>.named(part: String) = filter { it.name.startsWith(part) }
    private fun List<Shot>.first(part: String) = indexOfFirst { it.name.startsWith(part) }.also { assertTrue(it >= 0, "$part fehlt") }
    private fun List<Shot>.last(part: String) = indexOfLast { it.name.startsWith(part) }.also { assertTrue(it >= 0, "$part fehlt") }

    private fun SiegeRun.put(kind: SiegeZombie, x: Double, y: Double, boss: SiegeBoss? = null, hp: Double = 50.0) = Zombie(1000 + zombies.size, kind, boss, 1, 0, 100.0, 0.5, 0.0, 0.0, 1.0).also {
        it.x = x
        it.y = y
        it.lastX = x
        it.lastY = y
        it.hp = hp
        zombies += it
    }

    /** Two coils that reach the same tiles, one of them round a bend. */
    @Test
    fun wireLiesOnceOnEveryTileItWorksOn() {
        val r = run()
        val reach = r.plots.associateWith { r.preview(SiegeTower.WIRE, it).wire }
        val (near, other) = r.plots.flatMap { a -> r.plots.map { a to it } }.first { (a, b) -> a !== b && reach.getValue(a).intersect(reach.getValue(b)).isNotEmpty() }
        listOf(near, other).forEach { assertTrue(r.act(SiegeMove.Build(it.index, SiegeTower.WIRE))) }
        val covered = r.towers.map { it.power.wire }
        assertTrue(covered[0].intersect(covered[1]).isNotEmpty(), "beide reichen auf dasselbe Feld")
        val tiles = covered.flatten().toSet().filter { it.y in 0..12 }
        val drawn = shots(r).named("wire/")
        assertEquals(tiles.size, drawn.size)
        val lanes = r.map.lanes.map { it.tiles }
        fun bent(t: SiegeTile) = lanes.any { l -> l.indices.any { i -> l[i] == t && i in 1 until l.size - 1 && l[i - 1].x != l[i + 1].x && l[i - 1].y != l[i + 1].y } }
        assertEquals(tiles.count(::bent), drawn.count { it.name == "wire/bend" }, "schräg nur in Kurven")
    }

    @Test
    fun beforeBuildingOneSeesWhereTheWireWillLie() {
        val r = run()
        val plot = r.plots.first()
        assertEquals(emptyList(), shots(r).named("wire/"))
        val wire = shots(r, selection = FieldSelection(plot, SiegeTower.WIRE)).named("wire/")
        assertEquals(r.preview(SiegeTower.WIRE, plot).wire.count { it.y in 0..12 }, wire.size)
        assertTrue(wire.all { it.color.a < 0.7f }, "nur angedeutet")
        assertEquals(emptyList(), shots(r, selection = FieldSelection(plot, SiegeTower.MG)).named("wire/"))
    }

    @Test
    fun whatLiesBelowIsDrawnFirst() {
        val r = run()
        SiegeTower.entries.take(6).forEachIndexed { i, t -> assertTrue(r.act(SiegeMove.Build(i, t)), "$t") }
        r.put(SiegeZombie.WALKER, 4.0, 5.0).burnUntil = 1e9
        val s = shots(r)
        assertTrue(s.last("ground/plot") < s.first("wire/"))
        assertTrue(s.last("wire/") < s.first("zombie/"))
        assertTrue(s.last("tower/wire/base") < s.first("zombie/"), "auf dem Draht wird gelaufen")
        assertTrue(s.last("zombie/") < s.first("siege/fire"))
        assertTrue(s.last("siege/fire") < s.first("tower/mg/base"), "Feuer schlägt nicht über einen Turm")
        assertTrue(s.last("tower/mg/base") < s.first("tower/mg/head"))
        // Whoever is closer to the gate stands in front.
        r.put(SiegeZombie.BITER, 4.0, 4.7)
        assertTrue(shots(r).let { it.last("zombie/biter") < it.first("zombie/walker") })
    }

    @Test
    fun figuresGlideBetweenTwoSteps() {
        val r = run()
        val z = r.put(SiegeZombie.WALKER, 4.0, 6.0)
        z.lastY = 5.5
        fun y(between: Float) = shots(r, between).named("zombie/").last().let { it.bottom + it.height / 2 }
        val (from, half, to) = listOf(0f, 0.5f, 1f).map(::y)
        assertEquals((from + to) / 2, half, 0.01f)
        assertEquals(0.5f * painter.view.tile, from - to, 0.01f, "nach unten")
    }

    /** Nobody turns by jumping, and everybody goes the short way round. */
    @Test
    fun figuresTurnTheShortWay() {
        val r = run()
        val z = r.put(SiegeZombie.WALKER, 4.0, 6.0)
        val angles = SiegePainter::class.java.getDeclaredField("zombieAngles").apply { isAccessible = true }
        fun angle() = (angles.get(painter) as Map<*, *>)[z.id] as Float
        z.dx = -1; z.dy = 0
        shots(r)
        val begin = angle()
        z.dx = 0; z.dy = -1
        shots(r)
        val next = angle()
        assertTrue(next > begin && next < begin + 0.8f, "$begin → $next")
        repeat(60) { shots(r) }
        assertEquals((begin + Math.PI / 2).toFloat(), angle(), 0.01f)
    }

    /** Not everybody wants to see blood, and in the saver mode only what the game needs moves. The rules stay the same. */
    @Test
    fun theSettingsOfTheDeviceCount() {
        val r = run()
        val z = r.put(SiegeZombie.WALKER, 4.0, 6.0)
        fun happens() {
            effects.clear()
            effects.onBlast(4.0, 5.0, 1.0, SiegeTower.MORTAR)
            effects.onDeath(z, burning = false)
            effects.onLeak(z, 4)
            effects.update(0.05f)
        }
        happens()
        val all = shots(r)
        listOf("siege/smoke", "stain", "zombie/walker_b/die", "zombie/walker_a/die", "zombie/walker_c/die").let { names -> assertTrue(names.take(2).all { n -> all.any { it.name == n } } && names.drop(2).any { n -> all.any { it.name == n } }) }
        assertTrue(abs(effects.shakeX()) + abs(effects.shakeY()) > 0f)

        settings.dead = false
        happens()
        assertEquals(emptyList(), shots(r).filter { it.name == "stain" || it.name.endsWith("/die") })
        settings.dead = true
        settings.saver = true
        happens()
        assertEquals(emptyList(), shots(r).named("siege/smoke"))
        assertEquals(0f, abs(effects.shakeX()) + abs(effects.shakeY()))
        assertTrue(shots(r).any { it.name == "siege/flash" }, "die Explosion selbst sieht man")
    }

    /** Fog hides nothing from the towers' side that the rules do not already say, but it must not cover the field in the saver mode. */
    @Test
    fun fogOnlyWithoutTheSaverMode() {
        val r = SiegeRun(numbers, numbers.alarm.list.first { it.theme.name == "FOG" }.let { SiegeConfig(it.seed, 20, bayern.kickner.ruinborn.shared.siege.SiegeMode.ALARM, theme = it.theme) })
        while (r.offer != null) r.act(SiegeMove.Pick(0))
        r.act(SiegeMove.Call)
        repeat(60) { r.step() }
        assertTrue(r.fog)
        assertEquals(9, shots(r).named("siege/fog").size)
        settings.saver = true
        assertEquals(emptyList(), shots(r).named("siege/fog"))
    }

    /** The biggest fight there is: a page change costs more than hundreds of pictures of the same page. */
    @Test
    fun aFullFieldNeedsFewRenderCalls() {
        val r = run()
        // More scrap than a run could have at this point.
        SiegeRun::class.java.getDeclaredField("scrap").apply { isAccessible = true }.setDouble(r, 1e6)
        r.plots.forEachIndexed { i, p -> assertTrue(r.act(SiegeMove.Build(p.index, SiegeTower.entries[i % 8]))) }
        assertTrue(r.towers.size >= 17)
        val kinds = SiegeZombie.entries
        repeat(60) { i -> r.put(kinds[i % kinds.size], 1 + i % 7.0, i / 6.0, if (kinds[i % kinds.size] == SiegeZombie.BOSS) SiegeBoss.entries[i % 3] else null).burnUntil = if (i % 4 == 0) 1e9 else 0.0 }
        r.towers.first { it.kind == SiegeTower.FLAME }.shots = 1
        effects.onBlast(4.0, 5.0, 1.2, SiegeTower.ROCKET)
        repeat(8) { effects.onShot(r.towers.first { it.kind == SiegeTower.MG }, r.zombies[it], false, false) }
        effects.onDeath(r.zombies[1], true)
        effects.update(0.02f)
        val s = shots(r)
        assertTrue(s.named("zombie/").size >= 120 && s.any { it.name == "siege/fire" } && s.any { it.name == "siege/smoke" })
        // Fire is light that is added, so it is a call of its own.
        val calls = s.map { it.file to (it.name == "siege/fire") }.fold(emptyList<Pair<String, Boolean>>()) { a, k -> if (a.lastOrNull() == k) a else a + k }
        assertTrue(calls.size <= 8, "${calls.size} Aufrufe: $calls")
    }

    /** Painted from the real files: the road is gray where the zombies walk, the meadow is green, and no color got into the place of another one. */
    @Test
    fun theLandscapeHasTheColorsOfItsFiles() {
        val r = run(hq = 30)
        val v = painter.view.pixels(1f)
        kotlinx.coroutines.runBlocking { pictures.paintGround(this, coroutineContext[kotlin.coroutines.ContinuationInterceptor] as kotlinx.coroutines.CoroutineDispatcher, r.map, r.config.seed, 30, v) }
        assertNotNull(pictures.ground)
        val picture = SiegePictures::class.java.getDeclaredField("pixels").apply { isAccessible = true }.get(pictures) as com.badlogic.gdx.graphics.Pixmap
        assertEquals(v.width to v.height, picture.width to picture.height)
        fun colors(tiles: List<SiegeTile>) = tiles.flatMap { t -> listOf(-0.2f, 0.2f).map { d -> picture.getPixel((v.left + (t.x + d) * v.tile).toInt(), (v.top + (t.y + 0.2f) * v.tile).toInt()) } }.map { c -> Triple(c ushr 24, c ushr 16 and 255, c ushr 8 and 255) }
        val road = colors(r.map.tiles.filter { it.y in 0..10 }.distinct())
        assertTrue(road.count { (red, green, blue) -> maxOf(red, green, blue) - minOf(red, green, blue) < 26 && red in 30..140 } > road.size * 0.9, "$road")
        val meadow = colors(r.plots.map { SiegeTile(it.x, it.y) })
        val (red, green, blue) = Triple(meadow.sumOf { it.first }, meadow.sumOf { it.second }, meadow.sumOf { it.third }).toList().map { it / meadow.size }
        assertTrue(green > blue + 15 && red > blue + 10, "Wiese: $red $green $blue")
    }

    /** Left in the very moment the picture is done, on its way to the thread that shows it. */
    @Test
    fun aLandscapeThatComesTooLateGivesItsMemoryBack() {
        val r = run()
        val made = mutableListOf<com.badlogic.gdx.graphics.Pixmap>()
        pictures.onPicture = { made += it }
        val late = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                pictures.dispose()
                block.run()
            }
        }
        kotlinx.coroutines.runBlocking { pictures.paintGround(this, late, r.map, 1, 30, painter.view.pixels(1f)) }
        assertTrue(made.single().isDisposed)
    }

    /** Whoever leaves at once, or drags the window of the desktop app: a picture nobody needs any more has to give its memory back. */
    @Test
    fun aCancelledLandscapeLeavesNothingBehind() {
        val r = run()
        val made = java.util.Collections.synchronizedList(mutableListOf<com.badlogic.gdx.graphics.Pixmap>())
        pictures.onPicture = { made += it }
        kotlinx.coroutines.runBlocking {
            val ui = coroutineContext[kotlin.coroutines.ContinuationInterceptor] as kotlinx.coroutines.CoroutineDispatcher
            repeat(12) { i ->
                pictures.paintGround(this, ui, r.map, i, 30, painter.view.pixels(1f))
                kotlinx.coroutines.delay(i * 4L)
            }
        }
        val shown = SiegePictures::class.java.getDeclaredField("pixels").apply { isAccessible = true }.get(pictures)
        assertTrue(made.size > 1, "${made.size}")
        assertEquals(1, made.count { it.isDisposed.not() })
        assertTrue(made.single { it.isDisposed.not() } === shown)
        pictures.dispose()
        assertTrue(made.all { it.isDisposed })
    }

    @Test
    fun aTapFindsThePlot() {
        val r = run()
        val v = painter.view
        r.plots.forEach { p ->
            assertEquals(p, painter.plotAt(r, v.x(p.x.toFloat()), v.y(p.y.toFloat())))
            assertEquals(p, painter.plotAt(r, v.x(p.x + 0.4f), v.y(p.y - 0.3f)), "ein Finger ist dicker als das Feld")
            assertFalse(painter.isWall(v.y(p.y.toFloat())))
        }
        val road = r.map.lanes.first().tiles.first { t -> r.plots.all { abs(it.x - t.x) + abs(it.y - t.y) > 1 } }
        assertNull(painter.plotAt(r, v.x(road.x.toFloat()), v.y(road.y.toFloat())))
        assertTrue(painter.isWall(v.y(12.7f)))
    }

    /** On wide and on narrow displays: the whole field is visible, stands on the lower edge and its picture is no larger than a texture may be. */
    @Test
    fun theFieldFitsOnEveryDisplay() {
        listOf(FieldView(0f, 130f, 720f, 1330f), FieldView(0f, 130f, 720f, 900f), FieldView(0f, 100f, 1600f, 800f)).forEach { v ->
            assertTrue(v.x(-0.5f) >= v.left - 0.01f && v.x(8.5f) <= v.left + v.width + 0.01f)
            assertTrue(v.y(-0.5f) <= v.bottom + v.height + 0.01f)
            assertEquals(v.bottom, v.y(13.25f), 0.01f)
            assertEquals(3.2f, v.tileX(v.x(3.2f)), 0.001f)
            assertEquals(7.7f, v.tileY(v.y(7.7f)), 0.001f)
            val p = v.pixels(2f)
            assertTrue(p.width <= 2048 && p.height <= 2048 && p.width > 700)
            assertEquals(p.width / v.width, p.tile / v.tile, 0.01f)
        }
    }

    @Test
    fun theWallGrowsWithTheHq() {
        assertEquals(listOf("logs", "logs", "scrap", "scrap", "concrete", "concrete", "steel", "steel"), listOf(1, 4, 5, 19, 20, 74, 75, 100).map(::siegeWall))
        assertNotNull(pictures.base(SiegeTower.TESLA))
        assertNull(pictures.head(SiegeTower.TESLA), "nichts daran dreht sich")
    }
}
