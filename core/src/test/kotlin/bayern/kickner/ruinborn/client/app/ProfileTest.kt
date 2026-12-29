package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.BuildingDialog
import bayern.kickner.ruinborn.client.dialog.HqGiftDialog
import bayern.kickner.ruinborn.client.dialog.ProfileDialog
import bayern.kickner.ruinborn.client.dialog.ReportDetailDialog
import bayern.kickner.ruinborn.client.render.BasePicture
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.PlayerProfileDto
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.dto.StatDto
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Stat
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Profile with the fortress and what somebody has done so far, and what a battle report says about light wounds (E-126, E-130, E-137). */
class ProfileTest {
    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }

    private fun pictures() = TestApp.dialog!!.all().filterIsInstance<Image>().mapNotNull { ((it.drawable as? TextureRegionDrawable)?.region as? TextureAtlas.AtlasRegion)?.name }.toList()

    private fun open(id: Long?, world: World = normalWorld, change: (PlayerProfileDto) -> PlayerProfileDto) {
        val path = "/api/players/${id ?: ME}"
        val profile = change(ApiJson.decodeFromString(PlayerProfileDto.serializer(), world.answers.getValue(path)))
        TestApp.start(world.state) { s -> if (s.path == path) ApiJson.encodeToString(PlayerProfileDto.serializer(), profile) else world.answer(s) }
        TestApp.open { ProfileDialog(it, id) }
    }

    @Test
    fun theProfileShowsTheFortress() {
        open(ENEMY) { it.copy(skin = Cosmetic.SKIN_FROST) }
        assertEquals(listOf("fortress/rocket-base"), pictures().filter { it.startsWith("fortress/") })
        assertTrue("Raketenbasis" in texts(), "${texts()}")
        open(ENEMY) { it.copy(skin = Cosmetic.SKIN_DEFAULT, hqLevel = 50) }
        assertEquals(listOf(BuildingSprite.MAPBASE.at(50).region), pictures().filter { "mapbase" in it }, "der Standard so, wie er auf der Karte aussieht")
    }

    @Test
    fun theProfileShowsWhatThePlayerHasDone() {
        val stats = listOf(StatDto(Stat.KILLS, 3_480, 412), StatDto(Stat.PLUNDER, 95_000, 0), StatDto(Stat.BOSSES, 3, 1), StatDto(Stat.ZOMBIES, 812, 57))
        open(ENEMY) { it.copy(stats = stats) }
        listOf("Besiegte Einheiten", "Erbeutete Rohstoffe", "Besiegte Bosse", "Besiegte Zombiegruppen", "Diese Woche", "Insgesamt", "3.480", "412", "812", "57").forEach { t -> assertTrue(t in texts(), "$t fehlt: ${texts()}") }
        // A server that does not count yet.
        open(ENEMY) { it.copy(stats = emptyList()) }
        assertFalse("Insgesamt" in texts())
    }

    @Test
    fun everyDesignIsShownWithItsPictureAndHowToGetIt() {
        val world = normalWorld.with { it.copy(cosmetics = it.cosmetics.copy(unlocked = listOf(Cosmetic.SKIN_DEFAULT, Cosmetic.SKIN_TIN), skin = Cosmetic.SKIN_TIN)) }
        open(null, world) { it.copy(skin = Cosmetic.SKIN_TIN) }
        val wanted = Cosmetic.entries.mapNotNull { SpriteMap.fortress(it) }
        assertEquals(wanted.map { it.def.region }.toSet(), pictures().filter { it.startsWith("fortress/") }.toSet())
        listOf("Wellblech", "Alte Burg", "Zitadelle", "Zeche", "Kraftwerk", "Raketenbasis", "Forschungszentrum", "Fusionsfestung").forEach { assertTrue(it in texts(), "$it fehlt: ${texts()}") }
        listOf(15, 20, 30, 50, 70, 90, 100).forEach { assertTrue("Ab HQ $it" in texts(), "Ab HQ $it fehlt: ${texts()}") }
        assertEquals(1, texts().count { it == "Angelegt" } - 1, "eine Festung und ein Rahmen")
        TestApp.tap("Anlegen", near = "Standard")
        assertEquals("""POST /api/cosmetics/equip {"skin":"SKIN_DEFAULT"}""", TestApp.sent.single().toString())
    }

    /** The profile is loaded once, but what the player puts on shows at once. */
    @Test
    fun whateverIsPutOnShowsInTheProfile() {
        val before = normalWorld.with { it.copy(cosmetics = it.cosmetics.copy(skin = Cosmetic.SKIN_DEFAULT)) }
        val after = before.with { it.copy(cosmetics = it.cosmetics.copy(skin = Cosmetic.SKIN_FORT, frame = Cosmetic.FRAME_EMBER)) }
        TestApp.start(before.state) { s -> (if (s.path == "/api/cosmetics/equip") after else before).answer(s) }
        TestApp.open { ProfileDialog(it, null) }
        assertEquals(1, pictures().count { it == "fortress/castle" }, "nur in der Liste")
        TestApp.tap("Anlegen", near = "Alte Burg")
        assertEquals(2, pictures().count { it == "fortress/castle" }, "auch oben im Profil: ${pictures()}")
        assertEquals(2, texts().count { it == "Alte Burg" }, "${texts()}")
        val name = TestApp.dialog!!.texts().first { it.shown() == "max" }
        assertEquals(SpriteMap.frameColor(Cosmetic.FRAME_EMBER), name.color)
    }

    /** With a fortress on, the headquarters looks the same at every level (E-137). */
    @Test
    fun nobodyIsPromisedANewLookWithAFortressOn() {
        val fortress = normalWorld.with { it.copy(cosmetics = it.cosmetics.copy(skin = Cosmetic.SKIN_MINE)) }
        fun headquarters(w: World): List<String> {
            TestApp.start(w.state, w::answer)
            TestApp.open { BuildingDialog(it, Plot.HQ) }
            return texts()
        }
        assertTrue(headquarters(normalWorld).any { "Aussehen" in it }, "${texts()}")
        assertFalse(headquarters(fortress).any { "Aussehen" in it }, "${texts()}")
        fun gift(w: World): String {
            TestApp.start(w.state, w::answer)
            TestApp.open { HqGiftDialog(it, listOf(50), preview = true) }
            return TestApp.dialog!!.all().filterIsInstance<BasePicture>().single().def.region
        }
        assertEquals(BaseSprite.HQ.at(50).region, gift(normalWorld))
        assertEquals("building/fort-mine-hq", gift(fortress))
    }

    @Test
    fun aReportNamesTheLightlyWounded() {
        fun open(light: Int) {
            val report = ApiJson.decodeFromString(ReportDto.serializer(), normalWorld.answers.getValue("/api/reports/101"))
            val battle = report.payload as BattleReport
            val side = battle.attackers.map { p -> p.copy(stacks = p.stacks.map { it.copy(light = light) }) }
            val text = ApiJson.encodeToString(ReportDto.serializer(), report.copy(payload = battle.copy(attackers = side)))
            TestApp.start(normalWorld.state) { s -> if (s.path == "/api/reports/101") text else normalWorld.answer(s) }
            TestApp.open { ReportDetailDialog(it, 101) {} }
        }
        open(light = 12)
        assertEquals(1, texts().count { it == "Leicht verwundet, aber weiter dabei: 36" }, "${texts()}")
        open(light = 0)
        assertFalse(texts().any { "leicht verwundet" in it })
    }
}
