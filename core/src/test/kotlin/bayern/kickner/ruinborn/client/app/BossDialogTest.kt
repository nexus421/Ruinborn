package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.dialog.ReportDetailDialog
import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.client.screen.BaseScreen
import bayern.kickner.ruinborn.client.screen.MapScreen
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.combat.bossForecast
import bayern.kickner.ruinborn.shared.dto.BattleParticipant
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BossResult
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.dto.StackReport
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The boss in the app: announced for everybody, with a forecast before the fight and a clear report after it (E-124). */
class BossDialogTest {
    /** [infantry] infantry at home, one hero, enough places in the hospital. */
    private fun world(infantry: Int, here: Boolean = true) = normalWorld.with { p ->
        p.copy(
            troops = listOf(TroopDto(UnitType.INFANTRY, 1, infantry, 0)), marches = emptyList(), limits = p.limits.copy(hospitalCapacity = 5_000),
            heroes = listOf(HeroDto(HeroId.RHEA, 1, 0, 100, null, unlocked = true, unlockHq = 1)),
        )
    }.withBoss(here)

    private fun texts() = (TestApp.dialog?.texts() ?: TestApp.stage.root.texts()).map { it.shown() }
    private fun has(part: String) = assertTrue(texts().any { part in it }, "„$part“ fehlt: ${texts()}")

    private fun tile(w: World) {
        TestApp.start(w.state, w::answer)
        TestApp.open { TileInfoDialog(it, BOSS.first, BOSS.second) }
    }

    // ---------------------------------------------------------------- Main screen

    @Test
    fun everybodySeesWhenAndWhereItComes() {
        val w = world(100, here = false)
        TestApp.start(w.state, w::answer)
        has("Heute ${Fmt.time(w.player.boss!!.startsAt)} Uhr: Boss bei (46, 41)")
        TestApp.tap("Heute ${Fmt.time(w.player.boss!!.startsAt)} Uhr: Boss bei (46, 41)")
        assertTrue(TestApp.game.shownScreen is MapScreen, "ein Tipp führt zum Ort")
        has("Boss bei (46, 41)")
    }

    @Test
    fun theHourCountsDownWithWhatIsLeft() {
        val w = world(100)
        TestApp.start(w.state, w::answer)
        TestApp.stage.act(0.1f)
        (TestApp.game.shownScreen as BaseScreen).hud.act()
        has("Boss bei (46, 41)")
        assertTrue(texts().any { Fmt.percent(0.64) in it && "38:" in it }, "${texts()}")
    }

    @Test
    fun withoutABossNothingIsShown() {
        TestApp.start(normalWorld.state, normalWorld::answer)
        assertFalse(texts().any { "Boss" in it })
    }

    // ---------------------------------------------------------------- Tile

    @Test
    fun theTileSaysWhatIsLeftAndWhatThereIsToGain() {
        tile(world(100))
        val loot = RULES.bossLoot(20, 1.0)
        has("704 von 1.100")
        has(Fmt.percent(0.64))
        has(Fmt.num(loot.value.food))
        has(Fmt.duration(600 * 60_000L))
        has("Letzter Schlag")
        has("Umzugsgutschein")
        has("Trophäe")
        assertTrue("Angreifen" in texts() && "Sammelangriff starten" in texts())
    }

    @Test
    fun withoutAnAllianceNobodyFightsTheBoss() {
        val w = world(100)
        tile(World(w.state.copy(player = w.player.copy(alliance = null)), emptyMap()))
        assertTrue("Angreifen" !in texts() && "Sammelangriff starten" !in texts())
        has("Den Boss kann nur angreifen, wer in einer Allianz ist.")
        has("nur für dich gründen")
    }

    @Test
    fun beforeItAppearsTheTileNamesTheTime() {
        val w = world(100, here = false)
        tile(w)
        has("${Fmt.time(w.player.boss!!.startsAt)} Uhr")
        assertFalse("Angreifen" in texts())
    }

    // ---------------------------------------------------------------- March

    private fun forecast(w: World, n: Int) = w.player.boss!!.let { b ->
        RULES.bossForecast(listOf(TroopCount(UnitType.INFANTRY, 1, n)), w.player.bonuses(RULES) + Bonuses.hero(RULES.balance, HeroId.RHEA, 1), MonsterStats(b.unitsLeft, b.atk, b.def, b.hp), b.unitsAtStart)!!
    }

    @Test
    fun aWeakMarchLearnsHowMuchItWeakensTheBoss() {
        val w = world(400)
        tile(w)
        TestApp.tap("Angreifen")
        TestApp.tap("Maximum")
        val f = forecast(w, 400)
        has("Mit einem Marsch nicht zu schaffen")
        has("Schwächt den Boss um etwa ${Fmt.percent(Math.round((f.damageMin + f.damageMax) / 2 * 100) / 100.0)}")
        has("Genug Platz im Lazarett")
        TestApp.tap("Angreifen")
        assertNull(TestApp.dialog, "keine Rückfrage zum Schutz")
        val sent = ApiJson.decodeFromString(MarchRequest.serializer(), TestApp.sent.single().body)
        assertEquals(MarchKind.ATTACK to BOSS, sent.kind to (sent.x to sent.y))
    }

    @Test
    fun aStrongMarchLearnsThatItIsEnough() {
        val w = world(3_000)
        tile(w)
        TestApp.tap("Angreifen")
        TestApp.tap("Maximum")
        has("Reicht für den letzten Schlag")
        assertTrue("Überlegen" in texts() || "Im Vorteil" in texts(), "${texts()}")
    }

    @Test
    fun aRallyStartsFromTheTile() {
        val w = world(400)
        tile(w)
        TestApp.tap("Sammelangriff starten")
        TestApp.tap("Maximum")
        has("Schwächt den Boss um etwa")
        TestApp.tap("Starten")
        val sent = ApiJson.decodeFromString(RallyRequest.serializer(), TestApp.sent.single().body)
        assertEquals(BOSS, sent.x to sent.y)
    }

    /** The state may be newer than the dialog. */
    @Test
    fun theDialogSurvivesTheEndOfTheBoss() {
        val w = world(400)
        TestApp.start(w.state, w::answer)
        TestApp.open { MarchDialog(it, MarchMode.Normal(MarchKind.ATTACK), BOSS.first, BOSS.second) }
        TestApp.game.client.store.update { it.copy(player = it.player!!.copy(boss = null)) }
        TestApp.tap("Maximum")
        assertFalse(texts().any { "Schwächt den Boss" in it })
    }

    // ---------------------------------------------------------------- Report

    private fun report(boss: BossResult): List<String> {
        fun side(name: String, before: Int, left: Int, type: UnitType?) = BattleParticipant(null, name, stacks = listOf(StackReport(type, 20, before, 0, before - left, left)))
        val b = BattleReport(
            0, BOSS.first, BOSS.second, MarchKind.ATTACK, MapObjectKind.BOSS, 20, isAttacker = true, won = boss.lastHit, attackerWon = boss.lastHit, fought = true, rounds = 9,
            attackers = listOf(side("max", 400, 0, UnitType.INFANTRY)), defenders = listOf(side("Boss", 1_100, boss.unitsLeft, null)), boss = boss,
        )
        val json = ApiJson.encodeToString(ReportDto.serializer(), ReportDto(500, ReportKind.BATTLE, 0, true, "Titel", b))
        TestApp.start(normalWorld.state) { if (it.path == "/api/reports/500") json else normalWorld.answer(it) }
        TestApp.open { ReportDetailDialog(it, 500) {} }
        return texts()
    }

    @Test
    fun theReportNamesTheOwnPart() {
        report(BossResult(0.30, 704, 1_100))
        has(Fmt.percent(0.3))
        has("${Fmt.percent(0.64)} sind noch übrig")
        assertFalse(texts().any { "Letzter Schlag" in it || "Zombies Stufe" in it }, "${texts()}")
    }

    /** What is gone and what is left are 100 % together, as in the title that comes from the server. */
    @Test
    fun bothPercentagesFitTogether() {
        report(BossResult(1_821 / 6_700.0, 4_879, 6_700))
        has("Dieser Kampf hat ${Fmt.percent(0.27)} des Bosses erledigt. ${Fmt.percent(0.73)} sind noch übrig.")
    }

    @Test
    fun theReportCelebratesTheLastHit() {
        report(BossResult(0.30, 0, 1_100, lastHit = true, trophy = true))
        has("Letzter Schlag")
        has("Bautempo")
        report(BossResult(0.30, 0, 1_100, lastHit = true, trophy = false))
        has("Anteil am Sammelangriff")
    }

    // ---------------------------------------------------------------- Trophy

    @Test
    fun theTrophyCountsAndShowsAtTheBase() {
        val w = normalWorld.with { it.copy(trophyBonuses = mapOf(BonusKind.BUILD_SPEED to 0.1)) }
        assertEquals(normalWorld.player.bonuses(RULES)[BonusKind.BUILD_SPEED] + 0.1, w.player.bonuses(RULES)[BonusKind.BUILD_SPEED], 1e-9)
        val objects = normalWorld.state.map.objects.mapValues { (_, o) -> if (o.x to o.y == ENEMY_BASE) o.copy(trophy = true) else o }
        TestApp.start(normalWorld.state.copy(map = normalWorld.state.map.copy(objects = objects)), normalWorld::answer)
        TestApp.open { TileInfoDialog(it, ENEMY_BASE.first, ENEMY_BASE.second) }
        has("Boss-Trophäe")
    }
}
