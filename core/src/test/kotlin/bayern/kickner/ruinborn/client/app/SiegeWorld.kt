package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.FakeServer
import bayern.kickner.ruinborn.client.SIEGE
import bayern.kickner.ruinborn.client.screen.SiegeScreen
import bayern.kickner.ruinborn.client.screen.UiScreen
import bayern.kickner.ruinborn.client.siege.OnlineSiegeServer
import bayern.kickner.ruinborn.client.siege.SiegeDesk
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegePlot
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.math.Vector2

/** The rules every test run of the minigame is played by. */
const val SIEGE_TEST_RULES = "4-test"

/** This world with the minigame, which a server of the last version does not have yet. Every run it hands out has number 5. */
fun World.withSiege(siege: SiegeDto = SiegeDto(record = 23, recordHq = 9, kills = 1_234, rules = SIEGE_TEST_RULES), config: SiegeConfig = SiegeConfig(3, 10, seeds = listOf(4)), result: SiegeResultDto = SiegeResultDto(0, true, siege.record, false)): World =
    with { it.copy(siege = siege) }.let { w ->
        World(
            w.state,
            w.answers + mapOf(
                "/api/siege/runs" to ApiJson.encodeToString(SiegeRunDto.serializer(), SiegeRunDto(5, SIEGE_TEST_RULES, config)),
                "/api/siege/runs/5/report" to ApiJson.encodeToString(SiegeResultDto.serializer(), result),
            ),
        )
    }

val siegeDesk: SiegeDesk get() = checkNotNull(TestApp.game.siegeDesk) { "ohne Zombie-Säuberung" }

/** Starts with this world and nothing saved. */
fun World.startSiegeWorld() {
    TestApp.start(state, ::answer)
    siegeDesk.useServer(OnlineSiegeServer(TestApp.game.client))
    SiegeMode.entries.forEach { siegeDesk.store.save(it, null) }
    siegeDesk.store.pending = emptyList()
    TestApp.game.settings.siegeHelpSeen = true
}

/** The minigame on the screen, played with real fingers. */
class SiegeField(val session: SiegeSession, server: FakeServer? = null) {
    init {
        if (server != null) siegeDesk.useServer(server)
        TestApp.game.showSiege(session)
        frames(2)
        TestApp.settle()
        frames()
    }

    val run: SiegeRun get() = session.run
    val screen: SiegeScreen get() = TestApp.game.shownScreen as SiegeScreen

    /** Everything a finger or a key goes through. */
    private val input: InputMultiplexer get() = UiScreen::class.java.getDeclaredField("input").apply { isAccessible = true }.get(TestApp.game.shownScreen) as InputMultiplexer

    fun frames(n: Int = 1, delta: Float = 1f / 30) = repeat(n) { (TestApp.game.shownScreen as UiScreen).render(delta) }

    fun tap(tx: Float, ty: Float) {
        val p = screen.placeOf(tx, ty)
        val s = screen.stage.stageToScreenCoordinates(Vector2(p.x, p.y))
        input.touchDown(s.x.toInt(), s.y.toInt(), 0, 0)
        input.touchUp(s.x.toInt(), s.y.toInt(), 0, 0)
        TestApp.settle()
        frames()
    }

    fun tap(p: SiegePlot) = tap(p.x.toFloat(), p.y.toFloat())
    fun tapWall() = tap(1f, 12.9f)

    fun back() {
        input.keyDown(com.badlogic.gdx.Input.Keys.BACK)
        TestApp.settle()
        frames()
    }

    fun press(text: String, near: String? = null) {
        TestApp.tap(text, near)
        frames()
    }

    fun texts(): List<String> = (TestApp.dialog ?: TestApp.stage.root).texts().map { it.shown() }
    fun onScreen(): List<String> = TestApp.stage.root.texts().map { it.shown() }

    companion object {
        fun of(hq: Int = 10, start: Int = 0, seeds: List<Int> = listOf(11), seed: Int = 7, server: FakeServer? = FakeServer(), recordBefore: Int = 0) =
            SiegeField(SiegeSession(SiegeRun(SIEGE, SiegeConfig(seed, hq, start = start, seeds = seeds)), 5, SIEGE_TEST_RULES, siegeDesk.store, recordBefore), server)
    }
}
