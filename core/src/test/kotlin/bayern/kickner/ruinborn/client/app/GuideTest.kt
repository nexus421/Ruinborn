package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.AlarmDialog
import bayern.kickner.ruinborn.client.dialog.BuildingDialog
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.GuideDialog
import bayern.kickner.ruinborn.client.dialog.HeroesDialog
import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.dialog.QueueDialog
import bayern.kickner.ruinborn.client.dialog.ResearchDialog
import bayern.kickner.ruinborn.client.dialog.ShieldDialog
import bayern.kickner.ruinborn.client.dialog.ShopDialog
import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.HelpCategory
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.client.ui.numbers
import bayern.kickner.ruinborn.client.ui.searchHelp
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The help: categories, search, articles, and a „?“ in dialogs that opens the right one (E-170). */
class GuideTest {
    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }.toList()

    private fun open(w: World = normalWorld, dialog: (RuinbornGame) -> GameDialog) {
        TestApp.start(w.state, w::answer)
        TestApp.open(dialog)
    }

    private fun search(text: String): List<String> {
        val field = TestApp.dialog!!.all().filterIsInstance<TextField>().single()
        // Otherwise only real keys count as typing.
        field.programmaticChangeEvents = true
        field.text = text
        TestApp.settle()
        return listed()
    }

    /** Titles in the order of the list. A category may have the same name, but no line below it. */
    private fun listed(): List<String> = texts().zipWithNext().filter { (title, line) -> HelpArticle.entries.any { it.title() == title && tr("guide.${it.key}.line") == line } }.map { it.first }

    private fun HelpArticle.title() = tr("guide.$key")

    @Test
    fun everyArticleIsComplete() {
        open { GuideDialog(it) }
        HelpArticle.entries.forEach { a ->
            listOf("guide.${a.key}", "guide.${a.key}.line", "guide.${a.key}.text").forEach { assertFalse(tr(it).isBlank() || "???" in tr(it), it) }
            val text = tr("guide.${a.key}.text", *a.numbers(RULES))
            assertFalse(Regex("\\{\\d}").containsMatchIn(text), "${a.key}: $text")
            // A number too many would never be read.
            val used = Regex("\\{(\\d)}").findAll(raw("guide.${a.key}.text")).map { it.groupValues[1].toInt() }.toSet()
            assertEquals(a.numbers(RULES).indices.toSet(), used, a.key)
        }
        assertEquals(HelpArticle.entries.size, HelpArticle.entries.map { it.title() }.toSet().size)
        assertTrue(HelpCategory.entries.all { c -> HelpArticle.entries.any { it.category == c } })
    }

    private fun raw(key: String) = java.io.File(generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "assets/i18n").isDirectory }, "assets/i18n/strings.properties")
        .readLines().first { it.startsWith("$key=") }

    @Test
    fun theListShowsEverythingUntilACategoryIsChosen() {
        open { GuideDialog(it) }
        assertEquals(HelpArticle.entries.map { it.title() }, listed())
        TestApp.tap("Truppen und Helden")
        assertEquals(HelpArticle.entries.filter { it.category == HelpCategory.TROOPS }.map { it.title() }, listed())
        TestApp.tap("Alles")
        assertEquals(HelpArticle.entries.size, listed().size)
    }

    @Test
    fun theSearchFindsTitlesTextsAndOtherWords() {
        open { GuideDialog(it) }
        assertEquals("Umziehen", search("umzieh").first())
        assertEquals(search("umzieh"), search("UMZIEH"))
        assertContains(search("teleport"), "Umziehen")
        assertEquals(search("Außenposten"), search("aussenposten"))
        assertContains(search("abzeichen"), "Ehrenabzeichen")
        assertContains(search("horde außenposten"), "Außenposten")
        assertEquals(emptyList(), search("xyzxyz"))
        assertContains(texts(), "Dazu gibt es nichts. Versuche ein anderes Wort.")
        assertTrue(search("").size == HelpArticle.entries.size)
    }

    /** What has the word in its title comes first. */
    @Test
    fun titlesComeFirst() {
        open { GuideDialog(it) }
        assertEquals(HelpArticle.SHIELD, searchHelp("schutz") { a -> tr("guide.${a.key}.text", *a.numbers(RULES)) }.first())
        assertEquals(HelpArticle.BOSS, searchHelp("boss") { a -> tr("guide.${a.key}.text", *a.numbers(RULES)) }.first())
    }

    /** The search looks everywhere, whatever category was open. */
    @Test
    fun aSearchLeavesTheCategory() {
        open { GuideDialog(it) }
        TestApp.tap("Truppen und Helden")
        assertContains(search("umziehen"), "Umziehen")
    }

    @Test
    fun anArticleOpensAndLeadsBack() {
        open { GuideDialog(it) }
        TestApp.tap("Umziehen")
        assertEquals("Umziehen", texts().first())
        assertTrue(texts().any { it.startsWith("Mit einem Umzugsgutschein") }, "${texts()}")
        TestApp.dialog!!.close()
        assertContains(texts(), "Nachschlagen")
    }

    /** Every dialog whose explanation has moved to the help leads there, and back again. */
    @Test
    fun theQuestionMarkOpensTheRightArticle() {
        val dialogs: List<Triple<World, (RuinbornGame) -> GameDialog, HelpArticle>> = listOf(
            Triple(normalWorld, { HeroesDialog(it) }, HelpArticle.HEROES),
            Triple(normalWorld, { ShieldDialog(it) }, HelpArticle.SHIELD),
            Triple(normalWorld, { ShopDialog(it) }, HelpArticle.BADGES),
            Triple(normalWorld, { ResearchDialog(it) }, HelpArticle.RESEARCH),
            Triple(normalWorld, { QueueDialog(it, QueueKind.BUILD) }, HelpArticle.BUILD),
            Triple(normalWorld, { BuildingDialog(it, Plot.HQ) }, HelpArticle.BUILD),
            Triple(normalWorld, { BuildingDialog(it, Plot.LAGER) }, HelpArticle.RESOURCES),
            Triple(normalWorld, { BuildingDialog(it, Plot.LABOR) }, HelpArticle.RESEARCH),
            Triple(normalWorld, { TileInfoDialog(it, NEST.first, NEST.second) }, HelpArticle.NESTS),
            Triple(normalWorld, { TileInfoDialog(it, FIELD.first, FIELD.second) }, HelpArticle.GATHER),
            Triple(normalWorld, { TileInfoDialog(it, ENEMY_BASE.first, ENEMY_BASE.second) }, HelpArticle.SHIELD),
            Triple(normalWorld, { TileInfoDialog(it, OWN_OUTPOST.first, OWN_OUTPOST.second) }, HelpArticle.OUTPOSTS),
            Triple(normalWorld.withBoss(), { TileInfoDialog(it, BOSS.first, BOSS.second) }, HelpArticle.BOSS),
            Triple(normalWorld, { MarchDialog(it, MarchMode.RallyCreate, NEST.first, NEST.second) }, HelpArticle.RALLIES),
            Triple(normalWorld, { MarchDialog(it, MarchMode.Normal(MarchKind.GATHER), FIELD.first, FIELD.second) }, HelpArticle.GATHER),
        )
        dialogs.forEach { (w, dialog, article) ->
            open(w, dialog)
            val before = TestApp.dialog!!
            TestApp.tap("?")
            assertIs<GuideDialog>(TestApp.dialog, "$article")
            assertEquals(article.title(), texts().first())
            TestApp.dialog!!.close()
            assertEquals(before, TestApp.dialog, "back where one came from")
        }
    }

    /** A tile without anything to explain has no question mark. */
    @Test
    fun noneWhereThereIsNothingToExplain() {
        open { TileInfoDialog(it, FREE_TILE.first, FREE_TILE.second) }
        assertFalse("?" in texts())
    }
}
