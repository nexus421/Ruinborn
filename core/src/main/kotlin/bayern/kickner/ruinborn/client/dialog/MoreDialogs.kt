package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.BuildInfo
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.render.BasePicture
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.siege.icon
import bayern.kickner.ruinborn.client.siege.iconName
import bayern.kickner.ruinborn.client.siege.siegeIcon
import bayern.kickner.ruinborn.client.siege.text
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.LevelBadges
import bayern.kickner.ruinborn.client.ui.LightMode
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.client.ui.Unlock
import bayern.kickner.ruinborn.client.ui.claimable
import bayern.kickner.ruinborn.client.ui.icon
import bayern.kickner.ruinborn.client.ui.labTooSmall
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.queue
import bayern.kickner.ruinborn.client.ui.researchWaits
import bayern.kickner.ruinborn.client.ui.stageName
import bayern.kickner.ruinborn.client.ui.text
import bayern.kickner.ruinborn.client.ui.title
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.client.ui.unlocksAt
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.Reward
import bayern.kickner.ruinborn.shared.dto.PasswordChangeRequest
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeStep
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align

// ---------------------------------------------------------------- More

/** Menu made of tiles. Every tile says by itself whether there is something new (concept section 12). */
class MoreDialog(game: RuinbornGame) : GameDialog(game, tr("nav.more")) {
    private var rank: Int? = null
    private var asked = false

    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        if (asked.not()) {
            asked = true
            fetch({ ranking("player-power") }) { r -> rank = r.own?.rank; if (rank != null) refresh() }
        }
        val grid = Table()
        var column = 0
        /** [news] = text of the badge, `null` without news. */
        fun tile(icon: IconSprite, title: String, text: String, news: String? = null, open: () -> GameDialog) {
            val t = ui.tapRow(20f) { replaceBy(open()) }
            val head = Table()
            head.add(ui.icon(icon, 68f)).size(68f).left().expandX()
            if (news != null) head.add(ui.badge(news)).top()
            t.add(head).growX().row()
            t.add().growY().row()
            t.add(ui.label(title, "bold", wrap = true)).growX().row()
            t.add(ui.label(text, "small", wrap = true).apply { color = if (news != null) Palette.gold else Palette.muted }).growX()
            grid.add(t).grow().uniform().minHeight(196f).pad(7f)
            if (++column % 2 == 0) grid.row()
        }
        val claim = p.claimable()
        tile(IconSprite.TASK, tr("tasks.title"), if (claim > 0) tr("more.claim", claim) else tr("more.tasks"), claim.takeIf { it > 0 }?.toString()) { TasksDialog(game) }
        val items = game.seenItems.new(p)
        tile(IconSprite.CRATE, tr("inventory.title"), if (items > 0) tr("more.newItems", items) else tr("more.items", p.items.count { it.count > 0 }), items.takeIf { it > 0 }?.toString()) { InventoryDialog(game) }
        val waits = p.researchWaits(rules)
        val research = p.queue(QueueKind.RESEARCH, rules)
        val researchText = when {
            waits -> tr("more.labFree")
            research.total == 0 -> tr("more.labLocked", rules.building(BuildingType.LAB).unlockHq)
            research.used > 0 -> tr("more.labBusy")
            p.labTooSmall(rules) -> tr("more.labTooSmall")
            else -> tr("more.labWaits")
        }
        tile(IconSprite.RESEARCH, tr("research.title"), researchText, if (waits) "!" else null) { ResearchDialog(game) }
        val heroes = p.heroes.filter { it.unlocked }
        tile(IconSprite.HERO_RHEA, tr("nav.heroes"), tr("more.heroes", heroes.count { it.marchId == null }, heroes.size)) { HeroesDialog(game) }
        tile(IconSprite.TROPHY, tr("rankings.title"), rank?.let { tr("more.rank", it) } ?: tr("more.ranking")) { RankingsDialog(game) }
        tile(IconSprite.GIFT, tr("shop.title"), tr("more.badges", Fmt.num(p.badges))) { ShopDialog(game) }
        tile(IconSprite.HELP, tr("guide.title"), tr("more.guide")) { GuideDialog(game) }
        tile(IconSprite.STAR, tr("profile.title"), tr("more.cosmetics", p.cosmetics.unlocked.count { it.isSkin }, p.cosmetics.unlocked.count { it.isSkin.not() })) { ProfileDialog(game, null) }
        tile(IconSprite.REPORT, tr("rules.title"), tr("more.rules")) { RulesDialog(game) }
        tile(IconSprite.GEAR, tr("settings.title"), tr("more.settings")) { SettingsDialog(game) }
        if (p.role == Role.ADMIN) {
            val open = p.openChatReports
            tile(IconSprite.LOCK, tr("admin.title"), if (open > 0) tr("more.chatReports", open) else tr("more.admin"), open.takeIf { it > 0 }?.toString()) { AdminDialog(game, if (open > 0) "players" else "invite") }
        }
        content.add(grid).row()
    }

    companion object {
        /** Number on "More" in the bottom bar. A free lab does not count, the base shows it already (E-81). */
        fun news(game: RuinbornGame, p: PlayerState): Int = p.claimable() + game.seenItems.new(p) + p.openChatReports

        fun openGuide(game: RuinbornGame, stage: Stage, tab: String) {
            GuideDialog(game, tab).show(stage)
        }
    }
}

// ---------------------------------------------------------------- Guide

/** How the game works. Numbers and levels come from the balance values of the server (E-69). */
class GuideDialog(game: RuinbornGame, private var tab: String = "basics") : GameDialog(game, tr("guide.title")) {
    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        content.add(ui.segments(listOf("basics" to tr("guide.basics"), "levels" to tr("guide.levels"), "fight" to tr("guide.fight")), tab) { tab = it; refresh() }).row()
        when (tab) {
            "basics" -> BASICS.forEach { (icon, key) -> content.add(ui.entry(ui.icon(icon), tr("guide.$key"), tr("guide.$key.text"), textStyle = "small")).row() }
            "levels" -> levels(p, rules)
            else -> fight(rules)
        }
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

    private companion object {
        val BASICS = listOf(
            IconSprite.BASE to "build", IconSprite.FOOD to "resources", IconSprite.TROOPS to "troops", IconSprite.SWORD to "zombies", IconSprite.CRATE to "gather",
            IconSprite.HERO_RHEA to "heroes", IconSprite.ALLIANCE to "alliance", IconSprite.SHIELD to "shield", IconSprite.RELOCATE to "relocate", IconSprite.STAR to "outposts", IconSprite.SKULL to "boss", IconSprite.SCOUT to "siege",
        )
    }
}

// ---------------------------------------------------------------- Gifts of the headquarters

/** Shown once after the headquarters reached a new level (E-67). The gifts are already in the inventory. */
class HqGiftDialog(game: RuinbornGame, private val levels: List<Int>, private val preview: Boolean = false) : GameDialog(game, "") {
    override val rebuildOnState = false
    override val popup = true
    private val level = levels.max()
    private val rules get() = state.rules
    private val unlocks get() = rules?.let { r -> levels.sorted().flatMap { r.unlocksAt(it) } }.orEmpty()
    private val stageUp get() = unlocks.filterIsInstance<Unlock.Stage>().lastOrNull()?.stage

    override fun frame() = if (stageUp != null) ui.theme.popupGold else ui.theme.popup

    override fun build() {
        val rules = rules ?: return
        val stageUp = stageUp
        if (stageUp != null) content.add(BasePicture(game.assets, SpriteMap.fortress(state.player?.cosmetics?.skin)?.hq ?: BaseSprite.HQ.at(level))).height(330f).row()
        else content.add(ui.icon(IconSprite.GIFT, 130f)).size(130f).row()
        val title = if (stageUp != null) tr("gift.stage", level, stageName(stageUp)) else tr("gift.title", level)
        content.add(ui.label(title, if (stageUp != null) "gold" else "title", wrap = true, align = Align.center)).row()
        content.add(ui.label(tr("gift.text"), "muted", wrap = true, align = Align.center)).row()
        val chests = Resource.entries.associateWith { r -> levels.flatMap { rules.hqGift(it) }.filter { it.chest == r }.sumOf { (it.chestAmount ?: 0) * it.count } }
        val supplies = ui.row()
        supplies.add(ui.cost(Cost(chests.getValue(Resource.FOOD), chests.getValue(Resource.WOOD), chests.getValue(Resource.STEEL))))
        content.add(supplies).padBottom(8f).row()
        gifts(rules).forEach { (icon, name, amount) -> content.add(ui.entry(ui.icon(icon), name, right = ui.label(amount, "bold"))).padBottom(8f).row() }
        unlocks.filter { it !is Unlock.Stage }.forEach { u ->
            content.add(ui.entry(if (u is Unlock.SiegeTower) ui.icon(u.tower, 64f) else ui.icon(u.icon()), if (u is Unlock.ProtectionEnds || u is Unlock.OpenForAll) u.title() else tr("gift.new", u.title()), u.text(), background = ui.theme.cardBlue, textStyle = "small")).padBottom(8f).row()
        }
        // A new tower is in the list above, everything else the minigame gets is one line.
        val ladder = SiegeLadder(rules.balance.siege)
        levels.sorted().map { ladder.at(it).step }.filter { it is SiegeStep.HigherLevel || it is SiegeStep.MorePlots }.forEach { step ->
            content.add(ui.entry(ui.siegeIcon((step as? SiegeStep.HigherLevel)?.tower?.iconName ?: "nav", 48f), "", tr("gift.siege", step.text()), textStyle = "small")).padBottom(8f).row()
        }
        footer.add(ui.mainButton(if (stageUp != null) tr("gift.look") else tr("gift.ok")) { close(); if (stageUp != null) game.showBase() })
    }

    /** Items and cosmetics of all levels together. */
    private fun gifts(rules: Rules): List<Triple<IconSprite, String, String>> {
        val all: List<Reward> = levels.flatMap { rules.hqGift(it) }
        val items = all.filter { it.item != null }.groupBy { it.item!! }.map { (item, l) -> Triple(SpriteMap.item(item), item.label(), "${l.sumOf { it.count }}×") }
        val cosmetics = all.mapNotNull { it.cosmetic }.map { Triple(IconSprite.STAR, tr(if (it.isSkin) "gift.skin" else "gift.frame", it.label()), "") }
        return items + cosmetics
    }

    override fun close() {
        super.close()
        if (preview.not()) game.client.command({ hqGiftsSeen() })
    }
}

// ---------------------------------------------------------------- Settings

class SettingsDialog(game: RuinbornGame) : GameDialog(game, tr("settings.title")) {
    override val rebuildOnState = false

    override fun build() {
        val p = state.player
        val s = game.settings
        section(tr("settings.display"))
        fun <T> choice(title: String, text: String, options: List<Pair<T, String>>, current: T, set: (T) -> Unit) {
            val t = ui.row()
            t.add(ui.label(title, "bold")).left().row()
            t.add(ui.label(text, "muted", wrap = true)).growX().padBottom(10f).row()
            t.add(ui.segments(options, current) { set(it); refresh() }).growX()
            content.add(t).row()
        }
        choice(tr("settings.light"), tr("settings.light.text"), LightMode.entries.map { it to tr("settings.light.${it.name}") }, s.light) { s.light = it }
        choice(tr("settings.badges"), tr("settings.badges.text"), LevelBadges.entries.map { it to tr("settings.badges.${it.name}") }, s.badges) { s.badges = it }
        choice(tr("settings.saver"), tr("settings.saver.text"), listOf(false to tr("common.off"), true to tr("common.on")), s.saver) { s.saver = it }
        choice(tr("settings.dead"), tr("settings.dead.text"), listOf(false to tr("common.off"), true to tr("common.on")), s.dead) { s.dead = it }

        section(tr("settings.password"))
        val old = ui.field(tr("settings.oldPassword"), password = true)
        val new = ui.field(tr("settings.newPassword"), password = true)
        content.add(old).row()
        content.add(new).row()
        content.add(ui.button(tr("settings.changePassword"), "secondary") {
            game.client.command({ changePassword(PasswordChangeRequest(old.text, new.text)) }) {
                if (it is ApiResult.Ok) { old.text = ""; new.text = ""; game.client.onToast(tr("settings.passwordChanged")) }
            }
        }).row()

        section(tr("settings.account", p?.name ?: "–"))
        hint(tr("settings.version", BuildInfo.VERSION_NAME, BuildInfo.VERSION_CODE))
        hint(tr("settings.server", game.client.api.baseUrl))
        if (p?.devMode == true) content.add(ui.label(tr("settings.devMode"), "accent", wrap = true)).row()
        content.add(ui.button(tr("settings.logout"), "secondary") {
            ConfirmDialog(game, tr("settings.logout"), tr("settings.logoutConfirm")) { close(); game.client.logout() }.show(stage)
        }).padTop(6f).row()
        content.add(ui.button(tr("settings.delete"), "danger") { replaceBy(DeleteAccountDialog(game)) }).padTop(26f).row()
    }
}

/** Deleting the own account takes two steps: the password, then typing the own name (E-70). */
class DeleteAccountDialog(game: RuinbornGame) : GameDialog(game, tr("delete.title")) {
    override val rebuildOnState = false
    private var password = ""
    private var confirming = false

    override fun build() {
        val name = state.player?.name ?: return
        if (confirming.not()) {
            content.add(ui.entry(ui.icon(IconSprite.LOCK), tr("delete.warning"), tr("delete.text"), background = ui.theme.bannerRed, textStyle = "small")).row()
            val field = ui.field(tr("login.password"), password, password = true)
            content.add(field).row()
            content.add(ui.button(tr("delete.next"), "danger") {
                password = field.text
                if (password.isEmpty()) game.client.onToast(tr("delete.needPassword")) else { confirming = true; refresh() }
            }).row()
        } else {
            content.add(ui.label(tr("delete.typeName", name), wrap = true)).row()
            val field = ui.field(name)
            content.add(field).row()
            content.add(ui.button(tr("delete.final"), "danger") {
                if (field.text.trim() != name) game.client.onToast(tr("delete.wrongName"))
                else game.client.deleteAccount(password, name) { r ->
                    // A wrong password is the usual reason. The toast tells it, so start again.
                    if (r is ApiResult.Ok) game.client.onToast(tr("delete.done")) else if (stage != null) { password = ""; confirming = false; refresh() }
                }
            }).row()
        }
        content.add(ui.button(tr("common.cancel"), "secondary") { close() }).row()
    }
}
