package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.HelpCategory
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.Unlock
import bayern.kickner.ruinborn.client.ui.icon
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.numbers
import bayern.kickner.ruinborn.client.ui.searchHelp
import bayern.kickner.ruinborn.client.ui.text
import bayern.kickner.ruinborn.client.ui.title
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.client.ui.unlocksAt
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import ktx.actors.onChange

/**
 * How the game works (E-69, E-170): articles to look up, with categories and a search, what comes at which level, and the rules of a fight. Numbers and
 * levels come from the balance values of the server. With an [article] it only shows that one, the dialog below is the way back.
 */
class GuideDialog(game: RuinbornGame, private var tab: String = "basics", private val article: HelpArticle? = null) :
    GameDialog(game, tr(article?.let { "guide.${it.key}" } ?: "guide.title")) {
    /** Nothing in here changes by itself, and nobody should lose the keyboard while typing. */
    override val rebuildOnState = false
    private var category: HelpCategory? = null
    private var query = ""

    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        if (article != null) return content.add(ui.label(article.text(rules), wrap = true)).padBottom(12f).run { row() }
        content.add(ui.segments(listOf("basics" to tr("guide.basics"), "levels" to tr("guide.levels"), "fight" to tr("guide.fight")), tab) { tab = it; refresh() }).row()
        when (tab) {
            "basics" -> articles(rules)
            "levels" -> levels(p, rules)
            else -> fight(rules)
        }
    }

    private fun HelpArticle.text(rules: Rules) = tr("guide.$key.text", *numbers(rules))

    private fun articles(rules: Rules) {
        val field = ui.field(tr("guide.search"), query, max = 40)
        val chapters = Table()
        val list = Table()
        list.defaults().growX().padBottom(8f)
        fun fill() {
            chapters.clearChildren()
            // Whoever searches looks everywhere.
            if (query.isBlank()) (listOf(null) + HelpCategory.entries).forEachIndexed { i, c ->
                val name = tr(c?.let { "guide.category.${it.name}" } ?: "guide.category.all")
                chapters.add(ui.button(name, if (c == category) "default" else "secondary") { category = c; fill() }).growX().uniformX().minWidth(0f).prefWidth(0f).pad(4f)
                if (i % 2 == 1) chapters.row()
            }
            list.clearChildren()
            val found = searchHelp(query) { it.text(rules) }.filter { query.isNotBlank() || category == null || it.category == category }
            if (found.isEmpty()) list.add(ui.label(tr("guide.nothing"), "muted", wrap = true)).row()
            found.forEach { a ->
                list.add(ui.tapRow { GuideDialog(game, article = a).show(stage) }.apply {
                    add(ui.icon(a.icon)).size(48f).padRight(16f)
                    val col = Table()
                    col.add(ui.label(tr("guide.${a.key}"), "bold", wrap = true)).growX().row()
                    col.add(ui.label(tr("guide.${a.key}.line"), "muted", wrap = true)).growX()
                    add(col).growX()
                }).row()
            }
            stage?.let { layoutIn(it) }
        }
        field.onChange { query = text; fill() }
        content.add(field).row()
        content.add(chapters).row()
        content.add(list).row()
        fill()
    }

    private fun levels(p: PlayerState, rules: Rules) {
        val hq = p.hq()
        val milestones = rules.balance.hqGifts.milestones.keys
        val list = Table()
        var here = false
        fun row(level: Int, title: String, text: String?, icon: IconSprite, state: String) {
            val number = Table().apply {
                background = when (state) {
                    "here" -> ui.theme.buttonUp
                    "done" -> ui.theme.done
                    "special" -> ui.theme.gold
                    else -> ui.theme.pill
                }
                add(ui.label(level.toString(), "bold", align = Align.center).apply { if (state == "here" || state == "special") color = Palette.onAccent })
            }
            list.add(number).width(92f).height(62f).padRight(18f).padTop(8f).padBottom(8f)
            val col = Table()
            col.add(ui.label(title, "bold", wrap = true)).growX().row()
            if (text != null) col.add(ui.label(text, "muted", wrap = true)).growX()
            list.add(col).growX()
            list.add(ui.icon(icon, 52f)).size(52f).padLeft(12f).row()
        }
        for (level in 2..rules.building(BuildingType.HQ).maxLevel) {
            if (here.not() && level > hq) {
                here = true
                row(hq, tr("guide.here"), tr("guide.here.text", hq), IconSprite.BASE, "here")
            }
            val unlocks = rules.unlocksAt(level)
            val text = unlocks.drop(1).joinToString(", ") { it.title() }.ifEmpty { null }
            val first = unlocks.firstOrNull()
            if (first != null) row(level, first.title(), text ?: first.shortText(), first.icon(), if (level <= hq) "done" else if (first is Unlock.Stage) "special" else "")
            else if (level in milestones && level > hq) row(level, tr("guide.gift"), null, IconSprite.GIFT, "")
        }
        if (here.not()) row(hq, tr("guide.here"), tr("guide.max"), IconSprite.TROPHY, "here")
        content.add(list).row()
        hint(tr("guide.everyLevel"))
    }

    /** Descriptions of buildings are too long for the list. */
    private fun Unlock.shortText(): String? = if (this is Unlock.Building) null else text()

    private fun fight(rules: Rules) {
        val combat = rules.balance.combat
        fun text(key: String, vararg args: Any) {
            content.add(ui.entry(null, tr("guide.$key"), tr("guide.$key.text", *args), textStyle = "small")).row()
        }
        text("counter", Fmt.percent(combat.counterMultiplier - 1))
        val circle = Table()
        UnitType.entries.forEach { u ->
            val line = Table()
            line.background = ui.theme.card
            line.pad(10f, 18f, 12f, 18f)
            line.add(ui.label(u.label(), "bold").apply { color = u.color() }).growX().uniformX()
            line.add(ui.label(tr("guide.beats"), "muted")).padLeft(10f).padRight(10f)
            line.add(ui.label(rules.counterOf(u).first.label(), "bold", align = Align.right).apply { color = rules.counterOf(u).first.color() }).growX().uniformX()
            circle.add(line).growX().padBottom(8f).row()
        }
        content.add(circle).row()
        text("luck", Fmt.percent(combat.luck))
        text("mass")
        text("power")
        text("scout")
        text("wounded")
        rules.balance.siege.alarm.let { text("alarm", it.fromHq, it.hours.toInt()) }
        content.add(ui.label(tr("guide.units"), "accent")).padTop(10f).row()
        UnitType.entries.forEach { u ->
            content.add(ui.label(u.label(), "bold").apply { color = u.color() }).row()
            content.add(unitBars(rules, u, 1)).row()
        }
        text("load")
    }
}
