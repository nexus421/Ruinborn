package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.MapRenderer
import bayern.kickner.ruinborn.client.render.Scatter
import bayern.kickner.ruinborn.client.render.ScatterKind
import bayern.kickner.ruinborn.client.render.Shown
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.OutpostSprite
import bayern.kickner.ruinborn.client.render.gfx.PlaceSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.OrthographicCamera
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The world map the way the renderer really draws it (E-132 to E-136): what stands where and in which color, what a tap means, and nothing missing. */
class MapPictureTest {
    private val assets = TestApp.game.assets
    private val renderer by lazy { MapRenderer(assets) }
    private val sites = RULES.balance.outposts.sites

    private fun state(objects: List<MapObjectDto>, marches: List<MarchDto> = emptyList()): GameState = normalWorld.state.let { s ->
        s.copy(player = s.player!!.copy(marches = emptyList(), incoming = emptyList(), boss = null), map = MapData(objects = objects.associateBy { it.id }, marches = marches.associateBy { it.id }))
    }

    private fun outposts(alliance: Long?) = sites.map { MapObjectDto(900L + it.id, MapObjectKind.OUTPOST, it.x, it.y, it.level, allianceId = alliance, allianceTag = "FLK", site = it.id) }

    private fun camera(x: Float, y: Float, zoom: Float, w: Float, h: Float) = OrthographicCamera(w, h).apply { this.zoom = zoom; position.set(x, y, 0f); update() }

    private fun draw(s: GameState, cam: OrthographicCamera, selected: Pair<Int, Int>? = null): List<Shot> {
        load(OutpostSprite.entries.flatMap { listOf(it.ruin, it.held) } + PlaceSprite.entries.map { it.def })
        val seen = RecordedBatch()
        renderer.prepare(seen.batch, cam, s, RULES, 0, 0f, 0f)
        renderer.render(seen.batch, cam, s, RULES, 0, 0f, selected, lively = false)
        return seen.shots
    }

    private fun draw(s: GameState, at: Pair<Int, Int>, selected: Pair<Int, Int>? = null): List<Shot> = draw(s, camera(middleX(at), middleY(at), 1f, 1_400f, 1_600f), selected)

    private fun load(needed: List<SpriteDef>) {
        val pictures = assets.pictures
        val end = System.currentTimeMillis() + 10_000
        while (needed.any { pictures.get("${it.region}.png") == null }) {
            assertTrue(System.currentTimeMillis() < end, "Bilder laden nicht")
            Thread.sleep(1)
            pictures.update()
        }
    }

    private fun middleX(t: Pair<Int, Int>) = Iso.screenX(t.first + 0.5f, t.second + 0.5f)
    private fun middleY(t: Pair<Int, Int>) = Iso.screenY(t.first + 0.5f, t.second + 0.5f)
    private fun List<Shot>.landscape() = filter { it.name.startsWith("city/") || it.name.startsWith("deco/") && it.name != DecoSprite.FLAG.def.region }.map { it.toString() }
    private fun close(a: Color, r: Float, g: Float, b: Float) = abs(a.r - r) < 0.02f && abs(a.g - g) < 0.02f && abs(a.b - b) < 0.02f

    /** Everything of the landscape: its kind and the tile it is drawn with. */
    private val things: List<Triple<ScatterKind, Int, Int>> by lazy {
        val kinds = ScatterKind.read(Gdx.files.internal("world/scatter.txt").readString("UTF-8"))
        val scatter = Scatter(Gdx.files.internal("world/scatter.bin").readBytes(), 116, 8)
        (0 until 100).flatMap { x -> (0 until 100).flatMap { y -> buildList { scatter.each(x, y) { k, _, _, _ -> add(Triple(kinds[k], x, y)) } } } }
    }

    @Test
    fun ruinsAndTreesMakeRoomForABase() {
        val houses = things.filter { (k, _, _) -> k.footprint > 1 }
        houses.shuffled(Random(3)).take(12).forEach { (kind, tx, ty) ->
            val at = kind.tilesUnder(tx, ty).first { (x, y) -> WorldPlan.at(x, y).base }
            val before = draw(state(emptyList()), at)
            val after = draw(state(listOf(MapObjectDto(1, MapObjectKind.BASE, at.first, at.second, playerId = ME, playerName = "max", hq = 10))), at)
            val gone = before.landscape() - after.landscape().toSet()
            assertTrue(gone.any { it.startsWith("${kind.region} ") }, "${kind.region} steht noch mit der Basis auf $at")
            // Somebody who only stands beside it leaves the house alone.
            val beside = (at.first - 3) to at.second
            val far = draw(state(listOf(MapObjectDto(1, MapObjectKind.BASE, beside.first, beside.second, playerId = ME, playerName = "max", hq = 10))), at)
            if (beside !in kind.tilesUnder(tx, ty)) assertTrue(before.landscape().filter { it.startsWith("${kind.region} ") }.any { it in far.landscape() }, "${kind.region} an $at fehlt ohne Grund")
        }
        val (_, x, y) = things.first { (k, x, y) -> k.region == "deco/pine" && WorldPlan.at(x, y) == Tile.OPEN && x in 10..20 && y in 40..50 }
        val forest = draw(state(emptyList()), x to y).landscape()
        val cleared = draw(state(listOf(MapObjectDto(1, MapObjectKind.BASE, x, y, playerId = ME, playerName = "max", hq = 10))), x to y).landscape()
        assertTrue(cleared.size < forest.size)
        assertEquals(emptyList(), cleared - forest.toSet(), "nichts kommt dazu")
    }

    @Test
    fun outpostsAreRuinsUntilAnAllianceHoldsThem() {
        val visible = things.filter { it.first.shown != Shown.ALWAYS }
        sites.forEach { site ->
            val look = SpriteMap.outpost(site)
            val at = site.x to site.y
            val near = visible.filter { (_, x, y) -> abs(x - site.x) <= 6 && abs(y - site.y) <= 6 }
            fun List<Shot>.guards() = count { it.name.startsWith("unit/") }
            val ruin = draw(state(outposts(null)), at)
            val own = draw(state(outposts(5)), at)
            val foreign = draw(state(outposts(6)), at)
            assertEquals(listOf(1, 0, 0, 1), listOf(look.ruin to ruin, look.held to ruin, look.ruin to own, look.held to own).map { (d, shots) -> shots.count { it.name == d.region } }, site.name)
            assertEquals(listOf(2, 0, 0), listOf(ruin, own, foreign).map { it.guards() }, "${site.name}: Zombies stehen nur vor der Ruine")
            assertEquals(0, ruin.count { it.name == DecoSprite.FLAG.def.region })
            assertTrue(own.single { it.name == DecoSprite.FLAG.def.region }.let { close(it.color, 0.35f, 0.66f, 0.93f) }, "${site.name}: die eigene Fahne ist blau")
            assertTrue(foreign.single { it.name == DecoSprite.FLAG.def.region }.let { close(it.color, 0.93f, 0.42f, 0.34f) }, "${site.name}: eine fremde Fahne ist rot")
            // The car park fills up, the wrecks disappear.
            val (held, wrecks) = near.count { it.first.shown == Shown.HELD } to near.count { it.first.shown == Shown.RUIN }
            assertEquals(held - wrecks, own.landscape().size - ruin.landscape().size, site.name)
        }
    }

    @Test
    fun specialPlacesAreDrawnAndTapped() = WorldPlace.entries.forEach { place ->
        val at = place.x to place.y
        val s = state(emptyList())
        val picture = draw(s, at).single { it.name == SpriteMap.place(place).def.region }
        renderer.forgetLabels()
        // Every solid point above its own ground means the place.
        val points = (0..20).flatMap { i -> (0..20).map { j -> picture.left + picture.width * i / 20 to picture.bottom + picture.height * j / 20 } }
            .filter { (x, y) -> picture.solid(x, y) && WorldPlan.placeAt(kotlin.math.floor(Iso.worldX(x, y)).toInt(), kotlin.math.floor(Iso.worldY(x, y)).toInt()) == place }
        assertTrue(points.size > 10, "$place: ${points.size}")
        assertEquals(setOf(at), points.map { (x, y) -> renderer.tapped(x, y, s) }.toSet(), "$place")
    }

    /** Tall places and outposts rise above the tiles behind them. Whoever taps what stands there means that and not the picture. */
    @Test
    fun aTapMeansWhatIsSeenThere() {
        val held = outposts(5)
        val open = (1 until 99).flatMap { x -> (1 until 99).map { y -> x to y } }
        val s = state(held)
        draw(s, 50 to 50)
        renderer.forgetLabels()
        val wrong = open.filter { (x, y) -> WorldPlan.at(x, y) == Tile.OPEN }.filter { renderer.tapped(middleX(it), middleY(it), s) != it }
        assertEquals(emptyList(), wrong, "die Mitte eines offenen Feldes meint etwas anderes")

        val sitesAndPlaces = sites.map { it.x to it.y } + WorldPlace.entries.map { it.x to it.y }
        val behind = open.filter { (x, y) -> WorldPlan.at(x, y).monsters && sitesAndPlaces.any { (a, b) -> a - x in -1..6 && b - y in -1..6 } }
        assertTrue(behind.size > 200)
        val hidden = behind.filter { at ->
            val zombies = state(held + MapObjectDto(1, MapObjectKind.ZOMBIE, at.first, at.second, 12))
            val x = middleX(at)
            val y = middleY(at)
            (-2..2).any { i -> (1..5).any { j -> renderer.tapped(x + i * 5f, y + j * 7f, zombies) != at } }
        }
        assertEquals(emptyList(), hidden, "Zombies hinter einem Ort lassen sich nicht antippen")
    }

    @Test
    fun ringsHaveTheColorOfWhatTheyWarnAbout() {
        val at = FREE_TILE
        fun ring(o: MapObjectDto, marches: List<MarchDto> = emptyList()) = draw(state(listOf(o), marches), at).single { it.name == "ring" }.color
        assertTrue(close(ring(MapObjectDto(1, MapObjectKind.NEST, at.first, at.second, 3)), 0.93f, 0.42f, 0.34f), "Nester sind rot")
        val field = MapObjectDto(1, MapObjectKind.FIELD, at.first, at.second, 2, Resource.WOOD, amount = 100)
        val free = ring(field)
        assertTrue(abs(free.r - free.b) < 0.12f, "ein freies Feld ist grau: $free")
        val march = MarchDto(95, ENEMY, MarchKind.GATHER, MarchState.GATHERING, 45, 41, at.first, at.second, 0, 0, 400, playerName = "Kim", allianceId = 6)
        assertTrue(close(ring(field.copy(occupiedByMarchId = 95), listOf(march)), 0.93f, 0.42f, 0.34f), "dort sammelt jemand Fremdes")
        // Weak ones are green, those nobody can beat are red.
        val (weak, strong) = listOf(1, 30).map { ring(MapObjectDto(1, MapObjectKind.ZOMBIE, at.first, at.second, it)) }
        assertTrue(weak.g > weak.r && strong.r > strong.g, "$weak $strong")
    }

    @Test
    fun theChosenTargetGetsAWhiteRing() {
        val at = FREE_TILE
        fun white(o: MapObjectDto?, tile: Pair<Int, Int> = at) = draw(state(listOfNotNull(o)), tile, selected = tile).filter { it.name == "ring" && close(it.color, 1f, 1f, 1f) }
        assertEquals(1, white(MapObjectDto(1, MapObjectKind.ZOMBIE, at.first, at.second, 5)).size)
        val outpost = sites.first()
        val large = white(MapObjectDto(1, MapObjectKind.OUTPOST, outpost.x, outpost.y, 1, site = outpost.id), outpost.x to outpost.y).single()
        assertTrue(large.width > 300f, "um den ganzen Hof: ${large.width}")
        assertEquals(0, white(null).size)
        assertEquals(1, draw(state(emptyList()), at, selected = at).count { it.name == "tile/select" }, "ein leeres Feld hat seinen eigenen Umriss")
    }

    /** Whatever reaches into the display by a few units is drawn, on all four sides. */
    @Test
    fun nothingIsMissingAtTheEdges() {
        val skins = Cosmetic.entries.filter { it.isSkin }
        val bases = things.filter { (_, x, y) -> WorldPlan.at(x, y) == Tile.OPEN && x in 10..90 && y in 10..90 }.map { it.second to it.third }.distinct().shuffled(Random(5)).take(skins.size)
            .mapIndexed { i, (x, y) -> MapObjectDto(i + 1L, MapObjectKind.BASE, x, y, playerId = ENEMY, playerName = "Kim", hq = 100, skin = skins[i]) }
        val houses = things.filter { it.first.footprint > 1 }.distinctBy { it.first.region }
        val targets = houses.map { it.first.region to (it.second to it.third) } + WorldPlace.entries.map { SpriteMap.place(it).def.region to (it.x to it.y) } +
            sites.map { SpriteMap.outpost(it).held.region to (it.x to it.y) } + bases.map { SpriteMap.base(it.skin, it.hq).region to (it.x to it.y) }
        assertTrue(targets.size > 40, "${targets.size}")
        val s = state(outposts(5) + bases)
        val missing = targets.flatMap { (name, at) ->
            val shot = draw(s, at).filter { it.name == name }.minBy { abs(it.left + it.width / 2 - middleX(at)) + abs(it.bottom + it.height / 2 - middleY(at)) }
            val (cx, cy) = shot.left + shot.width / 2 to shot.bottom + shot.height / 2
            val (w, h) = 360f + shot.width / 2 - VISIBLE to 640f + shot.height / 2 - VISIBLE
            listOf("links" to (cx + w to cy), "rechts" to (cx - w to cy), "oben" to (cx to cy - h), "unten" to (cx to cy + h)).filter { (_, c) ->
                draw(s, camera(c.first, c.second, 1f, 720f, 1_280f)).none { it.toString() == shot.toString() }
            }.map { "$name am Rand ${it.first}" }
        }
        assertEquals(emptyList(), missing, "${missing.size} Bilder fehlen am Rand")
    }

    /** Every change of the texture costs a draw call. Whoever marches, works or stands guard comes from the same one as the landscape. */
    @Test
    fun everythingOnTheMapComesFromOneTexture() {
        val fields = (0 until 8).map { MapObjectDto(100L + it, MapObjectKind.FIELD, 44 + it, 60, 3, Resource.WOOD, amount = 10, occupiedByMarchId = 200L + it) }
        val gatherers = fields.mapIndexed { i, f -> MarchDto(200L + i, ENEMY, MarchKind.GATHER, MarchState.GATHERING, 45, 41, f.x, f.y, 0, 0, 400, allianceId = 6) }
        val walking = (0 until 12).map { MarchDto(300L + it, ENEMY, if (it % 3 == 0) MarchKind.GATHER else MarchKind.ATTACK, MarchState.OUTBOUND, 40, 40 + it, 60, 60 - it, -1_000, 1_000, 400, allianceId = 6) }
        val zombies = (0 until 6).map { MapObjectDto(400L + it, MapObjectKind.ZOMBIE, 46 + it, 45, 5 * it + 1) }
        val shots = draw(state(outposts(null) + fields + zombies, gatherers + walking), 50 to 50)
        val units = shots.filter { it.name.startsWith("unit/") }
        assertTrue(units.size > 40, "${units.size}")
        assertEquals(emptyList(), units.filter { "world" !in it.file }.map { it.name }.distinct())
        assertEquals(emptyList(), shots.landscape().zip(shots.filter { it.name.startsWith("city/") || it.name.startsWith("deco/") }).filter { "world" !in it.second.file }.map { it.first })
    }

    private companion object {
        /** So much of a picture reaches into the display, in units. */
        const val VISIBLE = 6f
    }
}
