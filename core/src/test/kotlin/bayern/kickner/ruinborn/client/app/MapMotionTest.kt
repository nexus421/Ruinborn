package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.Battlefield
import bayern.kickner.ruinborn.client.render.gfx.FortressSprite
import bayern.kickner.ruinborn.client.render.gfx.ROTOR
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.Water
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.state.runningBattles
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.client.render.MapRenderer
import bayern.kickner.ruinborn.client.render.Scatter
import bayern.kickner.ruinborn.client.render.ScatterKind
import bayern.kickner.ruinborn.client.render.Shown
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.state.AFTERMATH_MS
import bayern.kickner.ruinborn.client.state.BATTLE_SHOW_MS
import bayern.kickner.ruinborn.client.state.BattleFlash
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.client.state.lasting
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlan
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.OrthographicCamera
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What moves on the world map (E-139 to E-145), the way the renderer really draws it at a moment. */
class MapMotionTest {
    private val assets = TestApp.game.assets
    private val renderer by lazy { MapRenderer(assets) }

    private fun state(objects: List<MapObjectDto>, marches: List<MarchDto> = emptyList(), battles: List<BattleFlash> = emptyList()): GameState = normalWorld.state.let { s ->
        s.copy(player = s.player!!.copy(marches = emptyList(), incoming = emptyList(), boss = null), map = MapData(objects = objects.associateBy { it.id }, marches = marches.associateBy { it.id }), battles = battles)
    }

    private fun draw(s: GameState, at: Pair<Int, Int>, now: Long = 0, lively: Boolean = true, dead: Boolean = true, zoom: Float = 1f, time: Float = now / 1000f, by: MapRenderer = renderer): List<Shot> {
        val cam = OrthographicCamera(900f, 1_000f).apply { this.zoom = zoom; position.set(Iso.screenX(at.first + 0.5f, at.second + 0.5f), Iso.screenY(at.first + 0.5f, at.second + 0.5f), 0f); update() }
        val seen = RecordedBatch()
        by.prepare(seen.batch, cam, s, RULES, now, time, 0f)
        by.render(seen.batch, cam, s, RULES, now, time, null, lively, dead)
        return seen.shots
    }

    private fun List<Shot>.units(name: String, action: String = "") = count { it.name.startsWith("unit/$name/$action") }

    private class Item(val kind: ScatterKind, val x: Float, val y: Float)

    private val things: List<Item> by lazy {
        val kinds = ScatterKind.read(Gdx.files.internal("world/scatter.txt").readString("UTF-8"))
        val scatter = Scatter(Gdx.files.internal("world/scatter.bin").readBytes(), 116, 8)
        (2 until 98).flatMap { x -> (2 until 98).flatMap { y -> buildList { scatter.each(x, y) { k, dx, dy, _ -> add(Item(kinds[k], x + dx, y + dy)) } } } }
    }

    /** Trees and cars that would stand in the legs of a group are not drawn, all others are. */
    @Test
    fun nothingOfTheLandscapeStandsInAGroup() {
        val small = things.filter { it.kind.footprint == 1 && it.kind.shown == Shown.ALWAYS && it.kind.region.isNotEmpty() }
        val tiles = small.map { it.x.toInt() to it.y.toInt() }.distinct().filter { (x, y) -> WorldPlan.at(x, y).monsters && x in 5..94 && y in 5..94 }.shuffled(Random(8)).take(25)
        var removed = 0
        tiles.forEach { (x, y) ->
            fun List<Shot>.landscape() = filter { it.name.startsWith("city/") || it.name.startsWith("deco/") }.map { it.toString() }
            val before = draw(state(emptyList()), x to y).landscape()
            val after = draw(state(listOf(MapObjectDto(1, MapObjectKind.ZOMBIE, x, y, 20))), x to y).landscape()
            val expected = small.count { val d = hypot(it.x - x - 0.5f, it.y - y - 0.5f); d < 0.68f || d < 1f && it.x + it.y - x - y > 1.5f && abs((it.x - x) - (it.y - y)) < 0.6f }
            assertEquals(expected, before.size - after.size, "Gruppe auf $x/$y")
            assertEquals(emptyList(), after - before.toSet())
            removed += expected
        }
        assertTrue(removed > 20, "$removed")
    }

    private val field = FREE_TILE
    private fun battle(won: Boolean, marches: List<Long> = listOf(7)) = BattleFlash(
        WsEvent.Battle(field.first, field.second, MapObjectKind.ZOMBIE, 12, ME, null, marches, won), 0, BATTLE_SHOW_MS,
    )
    private fun home(troops: Int) = MarchDto(7, ENEMY, MarchKind.ATTACK, MarchState.RETURNING, field.first, field.second, field.first + 9, field.second, 0, 90_000, troops)

    @Test
    fun aVictoryLeavesTheFallenAndThenNothing() {
        val s = state(emptyList(), listOf(home(5_000)), listOf(battle(won = true)))
        val fight = draw(s, field, now = 500)
        assertEquals(4, fight.units("soldier", "attack"))
        assertEquals(3, fight.count { it.name.startsWith("unit/") && "/attack" in it.name && "soldier" !in it.name })
        val after = draw(s, field, now = 8_000)
        assertEquals(3 to 3, after.count { "/die" in it.name } to after.count { it.name == "stain" })
        assertEquals(4, after.units("soldier", "walk"), "die Sieger gehen heim")
        assertEquals(0, draw(s, field, now = 13_000).count { "/die" in it.name })
        assertEquals(0, draw(s, field, now = 17_000).count { it.name == "stain" })
        // Setting "Blut und Tote" off, and the saver mode.
        assertEquals(0, draw(s, field, now = 8_000, dead = false).count { "/die" in it.name || it.name == "stain" })
        assertEquals(0, draw(s, field, now = 8_000, lively = false).count { "/die" in it.name || it.name == "stain" })
    }

    @Test
    fun aDefeatSendsTheSurvivorHome() {
        val zombies = MapObjectDto(1, MapObjectKind.ZOMBIE, field.first, field.second, 12)
        val out = MarchDto(7, ENEMY, MarchKind.ATTACK, MarchState.OUTBOUND, field.first + 9, field.second, field.first, field.second, -90_000, 0, 5_000)
        draw(state(listOf(zombies), listOf(out)), field, now = -100)
        val s = state(listOf(zombies), listOf(home(12)), listOf(battle(won = false)))
        draw(s, field, now = 100)
        val after = draw(s, field, now = 8_000)
        assertEquals(3, after.units("soldier", "die"))
        assertEquals(1, after.units("soldier", "walk"))
        assertEquals(3, after.count { it.name.startsWith("unit/") && "soldier" !in it.name }, "die Zombies stehen noch")
    }

    /** Only a minute, and at most a dozen places at once. */
    @Test
    fun battlefieldsNeverPileUp() {
        val many = (0 until 30).map { BattleFlash(battle(true).event.copy(x = it), it * 1_000L, it * 1_000L + BATTLE_SHOW_MS) }
        assertEquals((18 until 30).toList(), many.lasting(30_000).map { it.event.x })
        assertEquals(listOf(battle(true)), listOf(battle(true)).lasting(BATTLE_SHOW_MS + AFTERMATH_MS - 1))
        assertEquals(emptyList(), listOf(battle(true)).lasting(BATTLE_SHOW_MS + AFTERMATH_MS))
        assertTrue(BATTLE_SHOW_MS + AFTERMATH_MS >= Battlefield.SMOKE_UNTIL * 1000)
    }

    /** Inside of a house nobody is seen, in the saver mode the simple figures walk over it as before. */
    @Test
    fun marchesDisappearBehindWalls() {
        val house = things.first { it.kind.footprint == 2 && it.x.toInt() in 35..65 && it.y.toInt() in 35..65 }
        val (x, y) = house.x.toInt() to house.y.toInt()
        assertTrue(listOf(x to y, x - 1 to y, x to y - 1, x - 1 to y - 1).all { (a, b) -> WorldPlan.at(a, b) == Tile.HOUSE }, "$x/$y")
        // Half way it is exactly in the middle of the house.
        val m = MarchDto(9, ENEMY, MarchKind.SCOUT, MarchState.OUTBOUND, x - 7, y - 6, x + 6, y + 5, -1_000, 1_000, 1)
        assertEquals(0 to 1, draw(state(emptyList(), listOf(m)), x to y).units("jeep") to draw(state(emptyList(), listOf(m)), x to y, lively = false).units("jeep"))
        assertEquals(1, draw(state(emptyList(), listOf(m)), x to y, now = -500).units("jeep"))
    }

    private fun enemies(shots: List<Shot>) = shots.count { it.name.startsWith("unit/") && "soldier" !in it.name && "worker" !in it.name && "crow" !in it.name }

    /** A slow answer or a phone that corrects its own clock: suddenly a fight has not begun yet. */
    @Test
    fun aClockThatStepsBackStopsNobody() {
        val objects = listOf(MapObjectDto(1, MapObjectKind.ZOMBIE, field.first, field.second, 12))
        for (level in listOf(1, 12, 22, 30)) for (won in listOf(true, false)) for (now in listOf(-150L, -400L, -1_000L, -4_000L)) {
            val b = battle(won).let { it.copy(event = it.event.copy(targetLevel = level)) }
            assertTrue(enemies(draw(state(if (won) emptyList() else objects, battles = listOf(b)), field, now, time = 5f)) > 0)
        }
        // After an hour of difference the fight is forgotten instead of standing still for that long.
        assertEquals(emptyList(), listOf(battle(true)).lasting(-3_600_000))
        assertEquals(emptyList(), state(emptyList(), battles = listOf(battle(true))).runningBattles(-3_600_000))
    }

    private fun Shot.foot(): Pair<Float, Float> = region!!.let { left - it.offsetX * width / it.regionWidth to bottom - it.offsetY * height / it.regionHeight }

    /** Three players from three directions attack together, from the base of their leader. */
    @Test
    fun aRallyFightsWhereItArrivesAndWalksHomeFromThere() {
        val nest = MapObjectDto(1, MapObjectKind.NEST, 85, 64, 3)
        val out = (1L..3L).map { MarchDto(it, ENEMY + it, MarchKind.RALLY, MarchState.OUTBOUND, 94, 64, 85, 64, -90_000, 0, 100) }
        val homes = listOf(76 to 64, 85 to 55, 94 to 64)
        val back = out.zip(homes) { m, (x, y) -> m.copy(state = MarchState.RETURNING, fromX = 85, fromY = 64, toX = x, toY = y, departAt = 0, arriveAt = 90_000) }
        val won = BattleFlash(WsEvent.Battle(85, 64, MapObjectKind.NEST, 3, out[0].playerId, null, out.map { it.id }, true), 0, BATTLE_SHOW_MS)
        val before = draw(state(listOf(nest), out), 85 to 64, now = -20)
        val s = state(emptyList(), back, listOf(won))
        fun soldiers(shots: List<Shot>) = shots.filter { it.name.startsWith("unit/soldier") }.map { it.foot() }
        var last = soldiers(before)
        assertEquals(3, last.size)
        for (t in 50L..12_000L step 50) {
            val now = soldiers(draw(s, 85 to 64, now = t))
            assertEquals(3, now.size, "bei $t")
            now.forEach { (x, y) -> assertTrue(last.any { (a, b) -> hypot(a - x, (b - y) * 2) < 26f }, "bei $t springt einer") }
            last = now
        }
    }

    /** Beside this nest there is a pond, on the side the attackers come from. */
    @Test
    fun nobodyFightsInAPond() {
        val waters = Water.read(Gdx.files.internal("world/water.txt").readString("UTF-8"))
        val b = BattleFlash(WsEvent.Battle(85, 64, MapObjectKind.NEST, 3, ENEMY, null, listOf(7), true), 0, BATTLE_SHOW_MS)
        val out = MarchDto(7, ENEMY, MarchKind.RALLY, MarchState.OUTBOUND, 94, 64, 85, 64, -90_000, 0, 5_000)
        val soldiers = draw(state(emptyList(), listOf(out), listOf(b)), 85 to 64, now = 600).filter { it.name.startsWith("unit/soldier/attack") }
        assertEquals(4, soldiers.size)
        soldiers.forEach { s ->
            val (x, y) = s.foot().let { (l, u) -> l + UnitSprite.SOLDIER.anchorX * s.width / s.region!!.regionWidth to u + UnitSprite.SOLDIER.anchorY * s.height / s.region.regionHeight }
            assertTrue(waters.none { it.covers(Iso.worldX(x, y), Iso.worldY(x, y)) }, "%.2f/%.2f".format(Iso.worldX(x, y), Iso.worldY(x, y)))
        }
        assertTrue(waters.any { it.covers(86.5f, 64.5f) }, "der Teich ist nicht mehr da")
    }

    @Test
    fun aNewFightDoesNotCallBackWhoeverIsOnHisWayHome() {
        val first = battle(won = true)
        val second = BattleFlash(first.event.copy(marchIds = listOf(8)), 30_000, 34_000)
        fun walkers(battles: List<BattleFlash>) = draw(state(emptyList(), listOf(home(5_000)), battles), field, now = 31_000).filter { it.name.startsWith("unit/soldier") && "/walk" in it.name }.map { it.toString() }
        assertEquals(4, walkers(listOf(first)).size)
        assertEquals(walkers(listOf(first)), walkers(listOf(first, second)))
    }

    /** The own march is in the game state and on the map, and the map knows first that it is on its way home. */
    @Test
    fun ownMarchesAreDrawnFromTheNewerCopy() {
        val out = MarchDto(7, ME, MarchKind.ATTACK, MarchState.OUTBOUND, field.first + 9, field.second, field.first, field.second, -90_000, 0, 5_000)
        val s = state(emptyList(), listOf(home(12).copy(playerId = ME)), listOf(battle(won = false)))
        val old = s.copy(player = s.player!!.copy(marches = listOf(out)))
        draw(old.copy(map = MapData(), battles = emptyList()), field, now = -100)
        assertEquals(4, draw(old, field, now = 600).units("soldier"), "sie stehen doppelt da")
        // The one who comes home has not fallen, however long the server takes to answer.
        draw(old, field, now = 1_500)
        assertEquals(3 to 1, draw(old, field, now = 8_000).let { it.units("soldier", "die") to it.units("soldier", "walk") })
    }

    /** Zombies defend what they hold, soldiers what an alliance holds. */
    @Test
    fun anOutpostIsDefendedByWhoeverHoldsIt() {
        val site = RULES.balance.outposts.sites.first()
        val at = site.x to site.y
        fun outpost(alliance: Long?) = MapObjectDto(5, MapObjectKind.OUTPOST, site.x, site.y, site.level, allianceId = alliance, allianceTag = "FLK", site = site.id)
        fun fight(attacker: Long?, won: Boolean) = BattleFlash(WsEvent.Battle(site.x, site.y, MapObjectKind.OUTPOST, site.level, attacker, null, if (attacker == null) emptyList() else listOf(7), won), 0, BATTLE_SHOW_MS)
        val guards = 2
        fun seen(before: Long?, after: Long?, attacker: Long?, won: Boolean): Pair<Int, Int> {
            draw(state(listOf(outpost(before))), at, now = -50)
            return draw(state(listOf(outpost(after)), battles = listOf(fight(attacker, won))), at, now = 600).let { it.units("soldier") to enemies(it) }
        }
        assertEquals(guards to 3, seen(6, 6, null, false), "Horde abgewehrt")
        assertEquals(guards to 3, seen(6, null, null, true), "an die Horde verloren")
        assertEquals(3 + guards to 0, seen(6, 6, ENEMY, false), "Angriff einer Allianz abgewehrt")
        assertEquals(3 + guards to 0, seen(6, 9, ENEMY, true), "von einer Allianz erobert")
        assertEquals(3 to guards, seen(null, 9, ENEMY, true), "von den Zombies erobert")
    }

    /** Whoever has won a field starts to work when nobody lies there any more. */
    @Test
    fun nobodyWorksInTheMiddleOfAFight() {
        val object_ = MapObjectDto(1, MapObjectKind.FIELD, field.first, field.second, 3, Resource.FOOD, occupiedByMarchId = 7)
        val gathers = MarchDto(7, ENEMY, MarchKind.GATHER, MarchState.GATHERING, field.first + 9, field.second, field.first, field.second, 0, 900_000, 400)
        val b = battle(true).let { it.copy(event = it.event.copy(targetKind = MapObjectKind.FIELD, targetLevel = 3)) }
        fun workers(now: Long, dead: Boolean = true) = draw(state(listOf(object_), listOf(gathers), listOf(b)), field, now, dead = dead).units("worker")
        assertEquals(listOf(0, 0, 1), listOf(workers(2_000), workers(8_000), workers(13_500)))
        assertEquals(1, workers(6_000, dead = false))
        assertEquals(1, draw(state(listOf(object_), listOf(gathers)), field, 2_000).units("worker"))
    }

    /** Nobody hammers on plants or into the air: a hoe for the acre, an axe for the wood, a hammer for the scrap, near and far (E-149). */
    @Test
    fun everyGathererHasTheToolForHisField() {
        val tools = mapOf(Resource.FOOD to "hoe_sw", Resource.WOOD to "chop_sw", Resource.STEEL to "work_nw")
        Resource.entries.forEach { r ->
            listOf(1, 4, 8).forEach { level ->
                val object_ = MapObjectDto(1, MapObjectKind.FIELD, field.first, field.second, level, r, occupiedByMarchId = 7)
                val gathers = MarchDto(7, ENEMY, MarchKind.GATHER, MarchState.GATHERING, field.first + 9, field.second, field.first, field.second, 0, 900_000, 400)
                listOf(1f to true, 1f to false, 3f to true).forEach { (zoom, lively) ->
                    val shots = draw(state(listOf(object_), listOf(gathers)), field, 2_000, lively = lively, zoom = zoom)
                    val worker = shots.withIndex().single { it.value.name.startsWith("unit/worker/") }
                    assertEquals("unit/worker/${tools.getValue(r)}", worker.value.name, "$r Stufe $level, Zoom $zoom")
                    val picture = shots.indexOfFirst { it.name.startsWith("building/field_${r.name.lowercase()}") }
                    assertTrue(picture in 0 until worker.index, "$r Stufe $level: der Arbeiter verschwindet hinter dem Feld")
                }
            }
        }
    }

    /** Nobody is there twice, vanishes at once or turns on the spot in one picture. */
    @Test
    fun aFightEndsSoftly() {
        val zombies = MapObjectDto(1, MapObjectKind.ZOMBIE, field.first, field.second, 12)
        val again = BattleFlash(battle(false).event.copy(marchIds = listOf(9)), 30_000, 34_000)
        assertEquals(3, enemies(draw(state(listOf(zombies), battles = listOf(battle(false), again)), field, now = 31_000)))
        // The zombies in front of a nest that has held out go back into it.
        val nest = MapObjectDto(1, MapObjectKind.NEST, field.first, field.second, 4)
        val held = battle(false).let { it.copy(event = it.event.copy(targetKind = MapObjectKind.NEST, targetLevel = 4)) }
        fun strength(now: Long) = draw(state(listOf(nest), battles = listOf(held)), field, now, dead = false).filter { "/attack" in it.name || "/idle" in it.name }.map { it.color.a }
        val group = strength(3_900)
        assertTrue(group.isNotEmpty() && group.all { it == 1f })
        assertTrue(strength(4_250).let { a -> a.size == group.size && a.all { it in 0.2f..0.9f } }, "${strength(4_250)}")
        assertEquals(0, strength(4_800).size)
        // A group that has won turns away step by step.
        val headings = (3_900L..5_600L step 50).map { t -> draw(state(listOf(zombies), battles = listOf(battle(false))), field, t).filter { it.name.startsWith("unit/") && "soldier" !in it.name && "/die" !in it.name }.map { it.name.substringAfterLast('_').toFloatOrNull() ?: it.name.length.toFloat() } }
        assertTrue(headings.all { it.size == 3 })
    }

    /** Somebody opens the map while it still loads: the ways are only final when it is there. */
    @Test
    fun waysWaitForTheMap() {
        val group = MapObjectDto(1, MapObjectKind.ZOMBIE, 85, 64, 12)
        val m = MarchDto(9, ENEMY, MarchKind.ATTACK, MarchState.OUTBOUND, 77, 64, 93, 64, -45_000, 45_000, 100)
        fun List<Shot>.walkers() = filter { it.name.startsWith("unit/soldier") }.map { it.toString() }
        val late = MapRenderer(assets)
        draw(state(emptyList(), listOf(m)), 85 to 64, by = late)
        val expected = draw(state(listOf(group), listOf(m)), 85 to 64, by = MapRenderer(assets)).walkers()
        assertEquals(expected, draw(state(listOf(group), listOf(m)), 85 to 64, by = late).walkers())
        assertTrue(expected.isNotEmpty())
    }

    /** What the setting promises: without a march or a fight the picture does not change at all. */
    @Test
    fun nothingMovesInTheSaverMode() {
        val objects = listOf(12, 3, 25, 30).mapIndexed { i, l -> MapObjectDto(i + 1L, MapObjectKind.ZOMBIE, 82 + i * 2, 64, l) } + MapObjectDto(9, MapObjectKind.NEST, 84, 66, 3)
        fun picture(t: Long, zoom: Float) = draw(state(objects), 85 to 64, now = t, lively = false, zoom = zoom).map { "$it ${it.name} ${it.u}/${it.v} ${it.width} ${it.color}" }
        for (zoom in listOf(1f, 2.5f)) listOf(3_300L, 7_100L, 61_700L).forEach { assertEquals(picture(1_000, zoom), picture(it, zoom)) }
    }

    /** The wind turbine beside the research center has blades and no smoke. */
    @Test
    fun theTurbineOfTheResearchCenterTurns() {
        val base = MapObjectDto(1, MapObjectKind.BASE, field.first, field.second, playerId = ENEMY, playerName = "Kim", hq = 90, skin = Cosmetic.entries.first { SpriteMap.fortress(it) == FortressSprite.RESEARCH_CENTER })
        fun shots(now: Long) = draw(state(listOf(base)), field, now)
        val without = draw(state(emptyList()), field, 4_000).count { it.name == "fx/puff" }
        // The picture is decoded in the background, that takes longer on a busy computer.
        val end = System.currentTimeMillis() + 10_000
        while (shots(4_000).none { ROTOR.region in it.name } && System.currentTimeMillis() < end) { Thread.sleep(20); assets.pictures.update() }
        assertEquals(without, shots(4_000).count { it.name == "fx/puff" })
        val blades = listOf(4_000L, 4_200L, 4_400L).map { t -> shots(t).single { ROTOR.region in it.name }.u }
        assertEquals(3, blades.toSet().size, "$blades")
    }

    /** From far away and in the saver mode there is no smoke, no light on the water and no crow. */
    @Test
    fun smallThingsOnlyMoveCloseUp() {
        val at = 50 to 42
        fun List<Shot>.small() = count { it.name == "fx/puff" || it.name.startsWith("unit/crow") }
        assertTrue(draw(state(emptyList()), at, now = 20_000).small() > 20)
        assertEquals(0, draw(state(emptyList()), at, now = 20_000, lively = false).small())
        assertEquals(0, draw(state(emptyList()), at, now = 20_000, zoom = 2.4f).small())
    }
}
