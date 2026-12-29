package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.AdminDialog
import bayern.kickner.ruinborn.client.dialog.AdminPlayerDialog
import bayern.kickner.ruinborn.client.dialog.AllianceDialog
import bayern.kickner.ruinborn.client.dialog.BuildingDialog
import bayern.kickner.ruinborn.client.dialog.ChatDialog
import bayern.kickner.ruinborn.client.dialog.ChatMessageMenu
import bayern.kickner.ruinborn.client.dialog.ConfirmDialog
import bayern.kickner.ruinborn.client.dialog.DeleteAccountDialog
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.GuideDialog
import bayern.kickner.ruinborn.client.dialog.HeroesDialog
import bayern.kickner.ruinborn.client.dialog.HospitalDialog
import bayern.kickner.ruinborn.client.dialog.HqGiftDialog
import bayern.kickner.ruinborn.client.dialog.InventoryDialog
import bayern.kickner.ruinborn.client.dialog.MarchActionDialog
import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.dialog.MoreDialog
import bayern.kickner.ruinborn.client.dialog.ProfileDialog
import bayern.kickner.ruinborn.client.dialog.QueueDialog
import bayern.kickner.ruinborn.client.dialog.RankingGroup
import bayern.kickner.ruinborn.client.dialog.RankingsDialog
import bayern.kickner.ruinborn.client.dialog.ReportDetailDialog
import bayern.kickner.ruinborn.client.dialog.ReportsDialog
import bayern.kickner.ruinborn.client.dialog.ResearchDialog
import bayern.kickner.ruinborn.client.dialog.RulesDialog
import bayern.kickner.ruinborn.client.dialog.SettingsDialog
import bayern.kickner.ruinborn.client.dialog.ShieldDialog
import bayern.kickner.ruinborn.client.dialog.ShopDialog
import bayern.kickner.ruinborn.client.dialog.TasksDialog
import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.dialog.TimerActionDialog
import bayern.kickner.ruinborn.client.dialog.TrainDialog
import bayern.kickner.ruinborn.client.dialog.UpdateDialog
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Nothing in a dialog may be wider than the dialog, whatever the numbers and names are. The march dialog of 0.2.0 grew with the number of
 * chosen troops until both sides of it were outside of the display.
 */
class DialogWidthTest {
    private fun march(at: Pair<Int, Int>, mode: MarchMode): (RuinbornGame) -> GameDialog = { MarchDialog(it, mode, at.first, at.second) }
    private fun march(at: Pair<Int, Int>, kind: MarchKind) = march(at, MarchMode.Normal(kind))

    private val dialogs: Map<String, (RuinbornGame) -> GameDialog> = buildMap {
        Plot.entries.forEach { p -> put("Gebäude $p") { BuildingDialog(it, p) } }
        BuildingType.entries.filter { it.trains != null }.forEach { b -> put("Ausbildung $b") { TrainDialog(it, b) } }
        BuildingType.entries.filter { it.trains != null }.forEach { b -> put("Aufwertung $b") { TrainDialog(it, b, upgrading = true) } }
        put("Forschung", ::ResearchDialog)
        put("Lazarett", ::HospitalDialog)
        put("Helden", ::HeroesDialog)
        put("Inventar", ::InventoryDialog)
        put("Schutz", ::ShieldDialog)
        QueueKind.entries.forEach { k -> put("Warteschlange $k") { QueueDialog(it, k) } }
        listOf(BUILD_TIMER, TRAIN_TIMER).forEach { t -> put("Auftrag $t") { TimerActionDialog(it, t) } }
        listOf(FREE_TILE, ZOMBIES, NEST, FIELD, ALLY_BASE, ENEMY_BASE, OWN_OUTPOST, HORDE_OUTPOST, BOSS, ROAD_TILE, HOUSE_TILE, PLACE_TILE).forEach { (x, y) -> put("Kartenfeld $x, $y") { TileInfoDialog(it, x, y) } }
        put("Marsch gegen Zombies", march(ZOMBIES, MarchKind.ATTACK))
        put("Marsch gegen Spieler", march(ENEMY_BASE, MarchKind.ATTACK))
        put("Marsch zum Sammeln", march(FIELD, MarchKind.GATHER))
        put("Marsch zum Aufklären", march(ENEMY_BASE, MarchKind.SCOUT))
        put("Marsch zum Verstärken", march(ALLY_BASE, MarchKind.REINFORCE))
        put("Marsch gegen einen Außenposten", march(HORDE_OUTPOST, MarchKind.ATTACK))
        put("Marsch gegen den Boss", march(BOSS, MarchKind.ATTACK))
        put("Sammelangriff auf den Boss", march(BOSS, MarchMode.RallyCreate))
        put("Marsch als Besatzung", march(OWN_OUTPOST, MarchKind.GARRISON))
        put("Sammelangriff auf Nest", march(NEST, MarchMode.RallyCreate))
        put("Sammelangriff auf Spieler", march(ENEMY_BASE, MarchMode.RallyCreate))
        put("Beitritt zum Sammelangriff", march(NEST, MarchMode.RallyJoin(32, 44, 41)))
        listOf(82, GATHER_MARCH).forEach { m -> put("Marsch $m") { MarchActionDialog(it, m) } }
        listOf("overview", "members", "requests", "progress", "territory", "help", "rallies", "gifts").forEach { t -> put("Allianz $t") { AllianceDialog(it, t) } }
        put("Chat", ::ChatDialog)
        put("Chatnachricht") { g -> ChatMessageMenu(g, hugeWorld.state.chat.getValue("world").last(), Role.ADMIN) }
        put("Berichte", ::ReportsDialog)
        (101L..104L).forEach { r -> put("Bericht $r") { ReportDetailDialog(it, r) {} } }
        listOf("daily", "achievements").forEach { t -> put("Aufgaben $t") { TasksDialog(it, t) } }
        RankingGroup.entries.forEach { r -> put("Ranglisten $r") { RankingsDialog(it, r) } }
        put("Eigenes Profil") { ProfileDialog(it, null) }
        put("Fremdes Profil") { ProfileDialog(it, ENEMY) }
        put("Mehr", ::MoreDialog)
        listOf("basics", "levels", "fight").forEach { t -> put("Spielhilfe $t") { GuideDialog(it, t) } }
        listOf(9, 10, 50, 100).forEach { l -> put("Geschenk $l") { HqGiftDialog(it, listOf(l), preview = true) } }
        put("Einstellungen", ::SettingsDialog)
        put("Konto löschen", ::DeleteAccountDialog)
        put("Shop", ::ShopDialog)
        put("Regeln") { RulesDialog(it) }
        put("Frage") { ConfirmDialog(it, "Gebäude abreißen", "Wirklich?", danger = true) {} }
        put("Update", ::UpdateDialog)
        listOf("invite", "players", "gift", "announce").forEach { t -> put("Verwaltung $t") { AdminDialog(it, t) } }
        put("Verwaltung eines Spielers") { g -> AdminPlayerDialog(g, ADMIN_PLAYER, AdminDialog(g)) }
    }

    /** Everything that sticks out of its dialog or of the display, and every text that is wider than its place. */
    private fun tooWide(d: Group, width: Float = d.width): List<String> = d.all().filter { it !== d }.mapNotNull { a ->
        val left = a.localToAscendantCoordinates(d, Vector2()).x
        val right = left + a.width
        val text = (a as? Label)?.takeIf { it.wrap.not() && it.ellipsis.not() }?.let { it.glyphLayout.width - it.width } ?: 0f
        when {
            left < -TOLERANCE || right > width + TOLERANCE -> "${a.describe()} liegt bei ${left.toInt()} bis ${right.toInt()} von ${width.toInt()}"
            text > TOLERANCE -> "${a.describe()} braucht ${text.toInt()} mehr als da ist"
            else -> null
        }
    }.toList()

    private val Label.ellipsis: Boolean get() = ELLIPSIS.get(this) != null

    private fun Actor.describe() = (this as? Label)?.let { "„${it.shown().take(60)}“" } ?: "${this::class.simpleName ?: "Knopf"} mit „${texts().joinToString(" | ") { it.shown() }.take(80)}“"

    private fun check(world: World) {
        TestApp.start(world.state, world::answer)
        fun bars(where: String) = tooWide(TestApp.stage.root, TestApp.stage.width).map { "Leisten der $where: $it" }
        val base = bars("Basis")
        TestApp.showMap()
        val problems = base + bars("Karte") + dialogs.flatMap { (name, create) ->
            TestApp.start(world.state, world::answer)
            val d = TestApp.open(create)
            val before = tooWide(d)
            // The sliders all the way to the right: only then the numbers are as long as they get.
            val full = if (d.texts().any { it.shown() == "Maximum" }) {
                TestApp.tap("Maximum")
                tooWide(d)
            } else emptyList()
            (before + full).distinct().take(3).map { "$name: $it" }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n", "${problems.size} Stellen sind zu breit:\n"))
    }

    @Test
    fun fitsWithEverydayNumbers() = check(normalWorld)

    @Test
    fun fitsWithTheBiggestNumbersAndLongestNames() = check(hugeWorld)

    @Test
    fun fitsForANewAccount() = check(emptyWorld)

    @Test
    fun fitsWithTheBoss() {
        check(normalWorld.withBoss())
        check(hugeWorld.withBoss(units = 999_999, tier = 8))
        check(hugeWorld.withBoss(here = false))
    }

    /** The banner of an attack with its button, and the list of marches with the emergency recall. */
    @Test
    fun fitsWithTheEmergencyRecall() = listOf(0L, System.currentTimeMillis() + 14_000_000).forEach { ready ->
        check(hugeWorld.with { p -> p.copy(emergencyRecallAt = ready, incoming = p.incoming.map { it.copy(target = null) }) })
    }

    @Test
    fun fitsWhereSomebodyElseGathers() = listOf(hugeWorld.contested(), hugeWorld.contested().with { it.copy(shieldUntil = Long.MAX_VALUE) }).forEach { w ->
        TestApp.start(w.state, w::answer)
        assertEquals(emptyList(), tooWide(TestApp.open { TileInfoDialog(it, FIELD.first, FIELD.second) }))
    }

    /** The longest name an order can have. */
    @Test
    fun fitsWhileTroopsAreUpgraded() = check(hugeWorld.with { p -> p.copy(timers = p.timers.map { if (it.kind == TimerKind.TRAIN) it.copy(fromTier = 7, unitType = UnitType.VEHICLE) else it }) })

    /** The scrolling part is narrower than the dialog. Whatever is wider than it looks cut off, even if it still fits into the dialog. */
    @Test
    fun nothingIsCutOffAtTheSides() = listOf(normalWorld, hugeWorld).forEach { world ->
        val problems = dialogs.flatMap { (name, create) ->
            TestApp.start(world.state, world::answer)
            val d = TestApp.open(create)
            if (d.texts().any { it.shown() == "Maximum" }) TestApp.tap("Maximum")
            d.all().filterIsInstance<ScrollPane>().flatMap { pane -> (pane.actor as Group).let { inner -> tooWide(inner, pane.scrollWidth) } }.map { "$name: $it" }.distinct().take(3).toList()
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n", "${problems.size} Stellen sind abgeschnitten:\n"))
    }

    /** A tap on such a button also counts for the row around it, then two things happen at once. */
    @Test
    fun noButtonSitsInARowThatCanBeTapped() {
        fun Group.nested(where: String) = all().filterIsInstance<Button>().filter { b ->
            generateSequence(b.parent) { it.parent }.any { p -> p.listeners.any { it is ClickListener } }
        }.map { "$where: ${it.describe()}" }.toList()
        val world = normalWorld
        TestApp.start(world.state, world::answer)
        val base = TestApp.stage.root.nested("Leisten der Basis")
        TestApp.showMap()
        val problems = base + TestApp.stage.root.nested("Leisten der Karte") + dialogs.flatMap { (name, create) ->
            TestApp.start(world.state, world::answer)
            TestApp.open(create).nested(name)
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    /** A new dialog has to be added to the list above, otherwise nobody measures it. */
    @Test
    fun knowsEveryDialog() {
        val folder = File(GameDialog::class.java.protectionDomain.codeSource.location.toURI()).resolve(GameDialog::class.java.packageName.replace('.', '/'))
        val existing = folder.listFiles()!!.map { it.nameWithoutExtension }.map { Class.forName("${GameDialog::class.java.packageName}.$it", false, javaClass.classLoader) }
            .filter { GameDialog::class.java.isAssignableFrom(it) && Modifier.isAbstract(it.modifiers).not() }.map { it.simpleName }.toSet()
        TestApp.start(normalWorld.state, normalWorld::answer)
        assertEquals(existing, dialogs.values.map { it(TestApp.game)::class.java.simpleName }.toSet())
    }

    private companion object {
        const val TOLERANCE = 1f
        val ELLIPSIS = Label::class.java.getDeclaredField("ellipsis").apply { isAccessible = true }
    }
}
