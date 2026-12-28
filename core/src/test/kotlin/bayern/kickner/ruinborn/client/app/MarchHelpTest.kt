package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.combat.guardForecast
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The march dialog helps with the choice: a recommendation, buttons that stay in place and what the heroes are good at (E-115). */
class MarchHelpTest {
    private val heroes = HeroId.entries.map { HeroDto(it, 20, 0, 100, null, unlocked = true, unlockHq = 1) }
    private val army = listOf(TroopDto(UnitType.INFANTRY, 5, 9_000, 0), TroopDto(UnitType.VEHICLE, 4, 9_000, 0), TroopDto(UnitType.SHOOTER, 2, 9_000, 0))
    private val world = normalWorld.with { it.copy(troops = army, heroes = heroes, marches = emptyList()) }

    /** [level]: another level for the zombie group or nest there. */
    private fun open(w: World, at: Pair<Int, Int>, mode: MarchMode = MarchMode.Normal(MarchKind.ATTACK), level: Int? = null): GameDialog {
        val map = w.state.map.let { m -> m.copy(objects = m.objects.mapValues { (_, o) -> if (o.x to o.y == at && level != null) o.copy(level = level) else o }) }
        TestApp.start(w.state.copy(map = map), w::answer)
        return TestApp.open { MarchDialog(it, mode, at.first, at.second) }
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }
    private fun label(text: String) = TestApp.dialog!!.texts().first { it.shown() == text || it.shown().startsWith("$text,") }
    private fun Actor.top() = localToStageCoordinates(Vector2(0f, height)).y
    private fun Actor.scrolls() = generateSequence(parent) { it.parent }.any { it is ScrollPane }

    private fun bonuses(w: World, hero: HeroId) = w.player.bonuses(RULES) + Bonuses.hero(RULES.balance, hero, 20)

    @Test
    fun theRecommendationIsJustEnoughToBeSuperior() {
        val w = world
        open(w, ZOMBIES, level = 12)
        TestApp.tap("Empfehlung")
        assertTrue("Überlegen" in texts(), "${texts()}")
        TestApp.tap("Angreifen")
        val sent = ApiJson.decodeFromString(MarchRequest.serializer(), TestApp.sent.single().body)
        fun rating(minus: Int): FightRating? {
            val weakest = sent.troops.last()
            val less = sent.troops.dropLast(1) + weakest.copy(count = weakest.count - minus)
            return RULES.zombieForecast(less, bonuses(w, sent.heroId!!), 12)?.rating
        }
        assertEquals(FightRating.SUPERIOR, rating(0))
        assertTrue(rating(1) != FightRating.SUPERIOR, "eine Einheit weniger reicht nicht: ${sent.troops}")
    }

    @Test
    fun ifNothingIsEnoughItSaysSoAndTakesTheStrongestArmy() {
        open(world, ZOMBIES, level = 50)
        TestApp.tap("Empfehlung")
        assertTrue(TestApp.toasts.single().contains("reicht"), "${TestApp.toasts}")
        val chosen = texts().first { "Einheiten" in it }
        TestApp.tap("Maximum")
        assertEquals(chosen, texts().first { "Einheiten" in it })
    }

    @Test
    fun nestsAndGuardedOutpostsHaveARecommendationToo() {
        val w = world
        open(w, NEST, MarchMode.RallyCreate, level = 1)
        TestApp.tap("Empfehlung")
        assertTrue("Überlegen" in texts(), "${texts()}")
        TestApp.tap("Starten")
        val sent = ApiJson.decodeFromString(RallyRequest.serializer(), TestApp.sent.single().body)
        assertEquals(FightRating.SUPERIOR, RULES.guardForecast(sent.troops, bonuses(w, sent.heroId), 1)?.rating)
        open(world, HORDE_OUTPOST)
        assertTrue("Empfehlung" in texts())
    }

    @Test
    fun thereIsNoneWhereNobodyKnowsTheOutcome() {
        open(world, ENEMY_BASE)
        assertTrue("Empfehlung" !in texts() && "Maximum" in texts())
        open(world, FIELD, MarchMode.Normal(MarchKind.GATHER))
        assertTrue("Empfehlung" !in texts() && "Maximum" in texts())
    }

    @Test
    fun theButtonsStayBelowTheHeroes() = listOf(1, 2, 7).forEach { n ->
        val w = normalWorld.with { it.copy(troops = army, heroes = heroes.take(n), marches = emptyList()) }
        open(w, ZOMBIES)
        listOf("Empfehlung", "Maximum", "Leeren").forEach { b -> assertTrue(label(b).scrolls().not(), "„$b“ scrollt bei $n Helden weg") }
        assertTrue(label("Athene").top() > label("Maximum").top(), "Knöpfe unter dem Helden")
        // As wide as the button at the bottom, not cut off at the sides.
        fun edges(text: String) = label(text).parent.let { b -> b.localToStageCoordinates(Vector2()).x.let { it to it + b.width } }
        val (left, right) = edges("Angreifen")
        assertTrue(edges("Empfehlung").first >= left - 1 && edges("Leeren").second <= right + 1, "${edges("Empfehlung")} ${edges("Leeren")} in $left bis $right")
        val troop = TestApp.dialog!!.texts().first { it.shown() == "Infanterie T5" }
        assertTrue(label("Maximum").top() > troop.top(), "und über den Truppen")
        assertTrue(troop.scrolls())
    }

    @Test
    fun theChosenHeroTellsWhatItIsGoodAt() {
        open(world, ZOMBIES)
        TestApp.tap("Athene")
        assertTrue(texts().any { "Infanterie" in it && "%" in it }, "${texts()}")
        TestApp.tap("Herakles")
        assertTrue(texts().any { "Zombies" in it && "%" in it }, "${texts()}")
        // Every card says in a word or two what its hero is for, so nobody has to try them all.
        assertTrue(texts().containsAll(listOf("Infanterie", "Zombies", "Rohstoffe", "Fahrzeuge", "Schützen", "Marschtempo", "Alle Truppen")), "${texts()}")
    }
}
