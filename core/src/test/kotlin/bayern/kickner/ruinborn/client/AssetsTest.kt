package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.BaseLayout
import bayern.kickner.ruinborn.client.render.Relation
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.FxSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.TileSprite
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.outpostRelation
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Plot
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.utils.I18NBundle
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Checks the assets without OpenGL: atlas ↔ sprite catalog, fonts, texts, base layout. */
class AssetsTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/atlas/game.atlas").isFile }
    private fun asset(path: String) = FileHandle(File(root, "assets/$path"))
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun atlasContainsEveryCatalogSpriteWithCorrectFramesAndSize() {
        val atlases = listOf("game", "ui").map { TextureAtlas.TextureAtlasData(asset("atlas/$it.atlas"), asset("atlas"), false) }
        val regions = atlases.flatMap { it.regions }.groupBy { it.name }
        val problems = mutableListOf<String>()
        fun check(region: String, frames: Int, w: Int, h: Int) {
            val list = regions[region]
            if (list == null) { problems += "$region fehlt"; return }
            if (list.size != frames) problems += "$region: ${list.size} statt $frames Frames"
            list.forEach { r -> if (r.originalWidth != w || r.originalHeight != h) problems += "$region[${r.index}]: ${r.originalWidth}x${r.originalHeight} statt ${w}x$h" }
        }
        fun check(d: SpriteDef) = check(d.region, d.frames, d.width, d.height)
        BuildingSprite.entries.forEach { b -> b.looks.forEach { check(it.def) } }
        TileSprite.entries.forEach { check(it.def) }
        DecoSprite.entries.forEach { check(it.def) }
        IconSprite.entries.forEach { check(it.def) }
        FxSprite.entries.forEach { check(it.def) }
        UnitSprite.entries.forEach { u -> u.actions.forEach { (a, spec) -> Dir.entries.forEach { d -> check(u.region(a, d), spec.frames, u.width, u.height) } } }
        assertEquals(emptyList(), problems)
        assertTrue(atlases.flatMap { it.pages }.all { it.width <= 2048 && it.height <= 2048 }, "Seiten höchstens 2048 × 2048 (Android)")
    }

    /** The font has no arrows, for example. A missing character just disappears on screen. */
    @Test
    fun fontsCanDrawEveryText() {
        val used = asset("i18n/strings.properties").readString("UTF-8").filter { it.isISOControl().not() }.toSet()
        listOf("noto-16", "noto-20", "noto-28", "noto-bold-20", "noto-bold-28").forEach { name ->
            val font = BitmapFont.BitmapFontData(asset("fonts/$name.fnt"), false)
            // hasGlyph() is always true for a font with a placeholder glyph.
            assertEquals(emptySet(), used.filter { c -> font.getGlyph(c).let { it == null || it === font.missingGlyph } }.toSet(), name)
        }
    }

    @Test
    fun everyBuildingTypeHasASprite() {
        BuildingType.entries.forEach { assertNotNull(SpriteMap.building(it)) }
    }

    @Test
    fun everyOutpostHasItsOwnSprite() {
        val sprites = BalanceCodec.default.outposts.sites.map { SpriteMap.outpost(it) }
        assertEquals(sprites.size, sprites.toSet().size, sprites.toString())
    }

    @Test
    fun outpostColorsShowOwnAndForeignAlliances() {
        assertEquals(Relation.NEUTRAL, outpostRelation(null, 7))
        assertEquals(Relation.NEUTRAL, outpostRelation(null, null))
        assertEquals(Relation.ALLY, outpostRelation(7, 7))
        assertEquals(Relation.ENEMY, outpostRelation(7, 8))
        assertEquals(Relation.ENEMY, outpostRelation(7, null))
    }

    @Test
    fun fontsContainGermanCharacters() {
        listOf("noto-16", "noto-20", "noto-28", "noto-bold-20", "noto-bold-28").forEach { name ->
            val data = BitmapFont.BitmapFontData(asset("fonts/$name.fnt"), false)
            "ÄÖÜäöüß€–„“…·×•".forEach { c -> assertNotNull(data.getGlyph(c), "$name: Zeichen '$c' fehlt") }
        }
    }

    @Test
    fun everyBaseBuildingHasItsPictures() {
        val problems = BaseSprite.entries.flatMap { it.looks }.map { it.def }.mapNotNull { d ->
            val file = File(root, "assets/${d.region}.png")
            if (file.isFile.not()) return@mapNotNull "${d.region} fehlt"
            // Width and height stand in the PNG header.
            val (w, h) = java.io.DataInputStream(file.inputStream()).use { it.skipBytes(16); it.readInt() to it.readInt() }
            if (w == d.width * d.frames && h == d.height) null else "${d.region}: ${w}x$h"
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun baseLayoutCoversAllPlotsWithoutOverlap() {
        val plots = json.decodeFromString(BaseLayout.serializer(), asset("base_layout.json").readString("UTF-8")).plots
        assertEquals(Plot.entries.toSet(), plots.map { it.plot }.toSet())
        assertEquals(Plot.entries.size, plots.size)
        val overlaps = plots.flatMapIndexed { i, a -> plots.drop(i + 1).filter { b -> a.x < b.x + b.size && b.x < a.x + a.size && a.y < b.y + b.size && b.y < a.y + a.size }.map { a.plot to it.plot } }
        assertEquals(emptyList(), overlaps)
    }

    @Test
    fun allTextKeysUsedInCodeExist() {
        val bundle = I18NBundle.createBundle(asset("i18n/strings"), Locale.GERMAN, "UTF-8")
        val keys = bundle.keys().toSet()
        val used = File(root, "core/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> Regex("""tr\("([A-Za-z0-9_.]+)"""").findAll(f.readText()).map { it.groupValues[1] } }
            .filterNot { it.endsWith(".") }.toSet()
        assertEquals(emptySet(), used - keys)
        // Dynamic keys (enum names, achievements, daily tasks)
        val dynamic = listOf(BuildingType.entries.map { "BuildingType.$it" }, Plot.entries.map { "Plot.$it" },
            bayern.kickner.ruinborn.shared.model.AchievementId.entries.map { "achievement.$it" },
            bayern.kickner.ruinborn.shared.model.DailyTask.entries.flatMap { listOf("daily.$it", "daily.desc.$it") },
            bayern.kickner.ruinborn.shared.model.ItemId.entries.map { "ItemId.$it" },
            bayern.kickner.ruinborn.shared.model.MarchKind.entries.map { "MarchKind.$it" },
            bayern.kickner.ruinborn.shared.model.Tech.entries.map { "Tech.$it" },
            bayern.kickner.ruinborn.shared.model.BonusKind.entries.map { "BonusKind.$it" },
            bayern.kickner.ruinborn.shared.model.Cosmetic.entries.map { "Cosmetic.$it" },
            BuildingType.entries.map { "desc.$it" },
            bayern.kickner.ruinborn.shared.model.HeroId.entries.flatMap { listOf("HeroId.$it", "hero.$it") },
            bayern.kickner.ruinborn.shared.model.FightRating.entries.map { "FightRating.$it" },
            bayern.kickner.ruinborn.shared.model.UnitType.entries.map { "UnitType.$it" },
            bayern.kickner.ruinborn.client.ui.QueueKind.entries.map { "queue.$it" },
            bayern.kickner.ruinborn.client.ui.Protection.entries.flatMap { listOf("hud.shield.$it", "shield.text.$it") },
            bayern.kickner.ruinborn.client.ui.LightMode.entries.map { "settings.light.$it" },
            bayern.kickner.ruinborn.client.ui.LevelBadges.entries.map { "settings.badges.$it" },
            BuildingSprite.MAPBASE.looks.indices.map { "stage.${it + 1}" },
            listOf("invite", "players", "gift", "announce").map { "admin.$it" },
            listOf("speed", "chest", "shield", "other").map { "admin.gift.$it" },
            listOf("build", "resources", "troops", "zombies", "gather", "heroes", "alliance", "shield", "relocate", "outposts").flatMap { listOf("guide.$it", "guide.$it.text") },
            listOf("basics", "levels", "fight").map { "guide.$it" }).flatten()
        assertEquals(emptyList(), dynamic.filterNot { it in keys })
    }

    /** Of two lines with the same key only the last one counts, a change of the other one would do nothing. */
    @Test
    fun everyTextIsThereOnce() {
        val keys = File(root, "assets/i18n/strings.properties").readLines().filter { it.startsWith("#").not() && "=" in it }.map { it.substringBefore("=").trim() }
        assertEquals(emptySet(), keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys)
    }

    /** "Der Schild" protects, "das Schild" stands beside a road. */
    @Test
    fun aShieldThatProtectsIsMasculine() {
        val wrong = Regex("(dieses|neues|jedes) (Friedenss|S)child|rechtzeitig ein Friedensschild|Schilde addieren sich nicht: Es ")
        assertEquals(emptyList(), File(root, "assets/i18n/strings.properties").readLines().filter { wrong in it }.map { it.substringBefore("=") })
    }
}
