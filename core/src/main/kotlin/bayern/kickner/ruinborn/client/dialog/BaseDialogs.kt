package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.client.ui.askEmergencyRecall
import bayern.kickner.ruinborn.client.ui.emergencyMarches
import bayern.kickner.ruinborn.client.ui.icon
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.live
import bayern.kickner.ruinborn.client.ui.marchIcon
import bayern.kickner.ruinborn.client.ui.marchTitle
import bayern.kickner.ruinborn.client.ui.protection
import bayern.kickner.ruinborn.client.ui.queue
import bayern.kickner.ruinborn.client.ui.resourceSprite
import bayern.kickner.ruinborn.client.ui.timerTitle
import bayern.kickner.ruinborn.client.ui.timersOf
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.client.ui.trainers
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.OpenChestsRequest
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.ResearchRequest
import bayern.kickner.ruinborn.shared.dto.SpeedupRequest
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Table

// ---------------------------------------------------------------- Research

class ResearchDialog(game: RuinbornGame) : GameDialog(game, tr("research.title")) {
    override fun build() {
        help(HelpArticle.RESEARCH)
        val p = state.player ?: return
        val rules = state.rules ?: return
        val lab = p.levelOf(BuildingType.LAB)
        pill(if (lab > 0) tr("research.lab", lab) else null)
        if (lab == 0) hint(tr("research.noLab", rules.building(BuildingType.LAB).unlockHq))
        val running = p.timers.firstOrNull { it.kind == TimerKind.RESEARCH }
        if (running != null) content.add(timerCard(running)).row()
        val cfg = rules.balance.research
        Tech.entries.forEach { tech ->
            val level = p.research.firstOrNull { it.tech == tech }?.level ?: 0
            fun total(l: Int) = Bonuses.research(rules.balance, mapOf(tech to l)).toMap()
            val card = ui.row()
            val head = Table()
            head.add(ui.label(tech.label(), "bold", wrap = true)).growX()
            head.add(ui.label(tr("research.level", level, cfg.maxLevel), "accent"))
            card.add(head).growX().row()
            // Late levels count less (E-45), so show what the next level really changes.
            if (level < cfg.maxLevel) {
                val next = level + 1
                val now = total(level)
                val then = total(next)
                then.forEach { (kind, v) -> card.add(ui.label(tr("research.step", kind.label(), Fmt.percent(now[kind] ?: 0.0), Fmt.percent(v)), "small", wrap = true)).growX().row() }
                val need = rules.labRequiredFor(next)
                val cost = rules.researchCost(next)
                val foot = Table()
                val left = Table()
                left.add(ui.cost(cost, p.stock())).left().row()
                if (lab in 1 until need) left.add(ui.label(tr("research.needLab", need), "bad", wrap = true)).growX().left()
                foot.add(left).growX()
                val time = rules.researchTimeMs(next, p.speedBonus(rules, BonusKind.RESEARCH_SPEED))
                foot.add(ui.button(Fmt.duration(time), enabled = lab >= need && running == null && p.canAfford(cost)) {
                    game.confirmLong(stage, time) { game.client.command({ research(ResearchRequest(tech)) }) }
                }).minWidth(190f)
                card.add(foot).growX().padTop(8f)
            } else card.add(ui.label(bonusText(total(level)), "small", wrap = true)).growX()
            content.add(card).row()
        }
    }
}

// ---------------------------------------------------------------- Hospital

class HospitalDialog(game: RuinbornGame) : GameDialog(game, tr("hospital.title")) {
    private val selection = mutableMapOf<Pair<UnitType, Int>, Int>()

    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        val wounded = p.troops.filter { it.wounded > 0 }.sortedWith(compareByDescending<bayern.kickner.ruinborn.shared.dto.TroopDto> { it.tier }.thenBy { it.type.ordinal })
        val used = wounded.sumOf { it.wounded }
        content.add(ui.label(tr("hospital.capacity", Fmt.num(used), Fmt.num(p.limits.hospitalCapacity)), "bold")).row()
        content.add(ui.bar({ used.toFloat() / p.limits.hospitalCapacity.coerceAtLeast(1) }, if (used >= p.limits.hospitalCapacity) Palette.barBad else Palette.barInfo)).row()
        val running = p.timers.firstOrNull { it.kind == TimerKind.HEAL }
        if (running != null) content.add(timerCard(running)).row()
        if (wounded.isEmpty()) {
            empty(tr("hospital.empty")); return
        }
        // What has been healed meanwhile must not stay chosen, there is no slider for it any more.
        selection.keys.retainAll(wounded.map { it.type to it.tier }.toSet())
        fun units() = selection.filterValues { it > 0 }.map { (k, v) -> TroopCount(k.first, k.second, v) }
        fun time(u: List<TroopCount>) = rules.healTimeMs(u, p.levelOf(BuildingType.HOSPITAL), p.speedBonus(rules, BonusKind.HEAL_SPEED))
        val costs = Table()
        val heal = ui.mainButton("") {
            val u = units()
            val time = time(u)
            if (u.isNotEmpty()) game.confirmLong(stage, time) { game.client.command({ heal(HealRequest(u)) }) }
        }
        fun update() {
            val u = units()
            costs.clearChildren()
            costs.add(ui.cost(rules.healCost(u, p.bonuses(rules)[BonusKind.HEAL_COST]), p.stock())).left().expandX()
            heal.isDisabled = running != null || u.isEmpty()
            heal.setText(if (u.isEmpty()) tr("hospital.none") else tr("common.withTime", tr("hospital.heal", Fmt.num(u.sumOf { it.count })), Fmt.duration(time(u))))
        }
        wounded.forEach { t ->
            val key = t.type to t.tier
            selection[key] = (selection[key] ?: t.wounded).coerceAtMost(t.wounded)
            content.add(troopStepper("${t.type.label()} T${t.tier}", t.wounded, selection.getValue(key)) { selection[key] = it; update() }).row()
        }
        update()
        content.add(costs).row()
        content.add(heal).row()
    }
}

/** Card with the name of a troop stack, the chosen number and a slider. */
fun GameDialog.troopStepper(name: String, max: Int, value: Int, onStepper: (bayern.kickner.ruinborn.client.ui.Ui.Stepper) -> Unit = {}, onChange: (Int) -> Unit): Table {
    val card = ui.row(14f)
    val head = Table()
    head.add(ui.label(name, "bold")).left().expandX()
    val amount = ui.label("", "small")
    fun show(n: Int) = amount.setText(tr("march.count", Fmt.num(n), Fmt.num(max)))
    show(value)
    head.add(amount)
    card.add(head).growX().row()
    val stepper = ui.Stepper(0, max, value) { show(it); onChange(it) }
    onStepper(stepper)
    card.add(stepper).growX()
    return card
}

// ---------------------------------------------------------------- Heroes

class HeroesDialog(game: RuinbornGame) : GameDialog(game, tr("heroes.title")) {
    override fun build() {
        help(HelpArticle.HEROES)
        val p = state.player ?: return
        val rules = state.rules ?: return
        val cfg = rules.balance.heroes
        val books = p.items.filter { it.item.isHeroBook && it.count > 0 }.sortedByDescending { it.item.ordinal }
        p.heroes.sortedBy { it.unlockHq }.forEach { h ->
            val card = ui.row()
            val head = Table()
            head.add(ui.icon(SpriteMap.hero(h.hero), 104f).apply { if (h.unlocked.not()) color.a = 0.45f }).size(104f).padRight(18f)
            val info = Table()
            val title = Table()
            title.add(ui.label(h.hero.label(), "bold")).left().expandX()
            title.add(if (h.unlocked) ui.pill(tr("common.level", h.level)) else ui.pill(tr("heroes.locked", h.unlockHq)))
            info.add(title).growX().row()
            info.add(ui.label(tr("hero.${h.hero.name}"), "muted", wrap = true)).growX().row()
            val bonus = if (h.unlocked) bonusText(Bonuses.hero(rules.balance, h.hero, h.level).toMap()) else bonusText(cfg.heroes.getValue(h.hero).bonusPerLevel) + " " + tr("heroes.perLevel")
            info.add(ui.label(bonus, "small", wrap = true)).growX().row()
            if (h.unlocked) {
                info.add(ui.label(tr(if (h.marchId != null) "heroes.onMarch" else "heroes.home"), "small").apply { color = if (h.marchId != null) Palette.accent else Palette.good }).left().row()
                if (h.level < cfg.maxLevel) {
                    info.add(ui.bar({ h.xp.toFloat() / h.xpNext.coerceAtLeast(1) }, Palette.barInfo)).growX().padTop(8f).row()
                    info.add(ui.label(tr("heroes.xp", Fmt.num(h.xp), Fmt.num(h.xpNext)), "muted")).left().row()
                }
            }
            head.add(info).growX()
            card.add(head).growX().row()
            if (h.unlocked && h.level < cfg.maxLevel) books.forEach { card.add(bookRow(rules, h, it)).growX().padTop(10f).row() }
            content.add(card).row()
        }
    }

    /** One handbook or all of a kind (E-85). "All" stops at the last level, the server would take the rest for nothing. */
    private fun bookRow(rules: Rules, h: HeroDto, book: ItemCount): Table {
        fun give(n: Int) = game.client.command({ useItem(ItemUseRequest(book.item, n, heroId = h.hero)) })
        val xp = rules.balance.items.heroBooks.getValue(book.item)
        val useful = minOf(book.count.toLong(), (rules.heroXpToMax(h.level, h.xp) + xp - 1) / xp).toInt()
        val row = Table()
        row.add(ui.label(tr("heroes.book", book.item.label(), Fmt.num(book.count)), "small", wrap = true)).growX()
        row.add(ui.button(tr("heroes.giveOne"), "secondary") { give(1) }).padLeft(12f)
        if (useful > 1) row.add(ui.button(tr("heroes.giveAll"), "secondary") { give(useful) }).padLeft(8f)
        return row
    }
}

// ---------------------------------------------------------------- Inventory and shields

class InventoryDialog(game: RuinbornGame) : GameDialog(game, tr("inventory.title")) {
    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        game.seenItems.markSeen(p)
        if (p.items.isEmpty()) {
            empty(tr("inventory.empty")); return
        }
        val chests = p.items.filter { it.item.isChest && it.count > 0 }.groupBy { rules.balance.items.chests.getValue(it.item).resource }
        if (chests.size > 1) content.add(ui.button(tr("inventory.openEverything"), "secondary") { game.client.command({ openChests(OpenChestsRequest()) }) }).row()
        Resource.entries.forEach { res -> chests[res]?.let { content.add(chestCard(rules, res, it)).row() } }
        p.items.filter { it.item.isChest.not() }.sortedBy { it.item.ordinal }.forEach { itemRow(rules, it) }
    }

    override fun close() {
        super.close()
        game.refreshNews()
    }

    /** The chests of one resource: all of them at once, all of one size, or a single one (E-77, E-97). */
    private fun chestCard(rules: Rules, res: Resource, chests: List<ItemCount>): Table {
        fun amount(item: ItemId) = rules.balance.items.chests.getValue(item).amount
        val card = ui.row(14f)
        val head = Table()
        head.add(ui.icon(resourceSprite(res))).size(64f).padRight(16f)
        head.add(ui.label(tr("inventory.supplies", res.label(), Fmt.num(chests.sumOf { amount(it.item) * it.count })), "bold", wrap = true)).growX()
        head.add(ui.button(tr("inventory.openAll"), "secondary") { game.client.command({ openChests(OpenChestsRequest(res)) }) }).padLeft(12f)
        card.add(head).growX().row()
        fun use(item: ItemId, n: Int) = game.client.command({ useItem(ItemUseRequest(item, n)) })
        chests.sortedByDescending { it.item.ordinal }.forEach { c ->
            val row = Table()
            row.add(ui.label(tr("inventory.chests", Fmt.num(c.count), Fmt.num(amount(c.item))), wrap = true)).growX().padLeft(80f)
            row.add(ui.button(tr("inventory.openOne"), "secondary") { use(c.item, 1) }).padLeft(12f)
            if (c.count > 1) row.add(ui.button(tr("inventory.openSize"), "secondary") { use(c.item, c.count) }).padLeft(8f)
            card.add(row).growX().padTop(8f).row()
        }
        return card
    }

    private fun itemRow(rules: Rules, it: ItemCount) {
        val item = it.item
        val action = when {
            item.isShield -> shieldButton(item)
            item.isHeroBook -> ui.button(tr("nav.heroes"), "secondary") { replaceBy(HeroesDialog(game)) }
            item.isSpeedup -> ui.button(tr("inventory.orders"), "secondary") { replaceBy(QueueDialog(game, QueueKind.BUILD)) }
            item == ItemId.RELOCATE -> ui.button(tr("nav.map"), "secondary") { close(); game.showMap(); game.client.onToast(tr("inventory.relocateHint")) }
            else -> null
        }
        content.add(ui.entry(ui.icon(SpriteMap.item(item)), tr("item.count", item.label(), it.count), itemDescription(rules, item), action)).row()
    }
}

private fun GameDialog.shieldButton(item: ItemId) = ui.button(tr("inventory.use")) {
    // Shields do not add up (E-38). Whoever is protected for longer already would lose the item for nothing.
    val now = game.client.api.serverTime.now()
    val left = (state.player?.protection(now)?.second ?: 0) - now
    val lasts = state.rules?.let { it.hoursMs(it.balance.items.shields.getValue(item)) } ?: 0
    ConfirmDialog(game, item.label(), if (left >= lasts) tr("inventory.shieldUseless", Fmt.rough(left)) else tr("inventory.shieldConfirm")) { game.client.command({ useItem(ItemUseRequest(item, 1)) }) }.show(stage)
}

fun itemDescription(rules: Rules, item: ItemId): String = when {
    item.isSpeedup -> tr("item.desc.speedup", Fmt.duration(rules.speedupMs(item)))
    item.isChest -> rules.balance.items.chests.getValue(item).let { tr("item.desc.chest", Fmt.num(it.amount), it.resource.label()) }
    item.isShield -> tr("item.desc.shield", Fmt.rough(rules.hoursMs(rules.balance.items.shields.getValue(item))))
    item.isHeroBook -> tr("item.desc.book", Fmt.num(rules.balance.items.heroBooks.getValue(item)))
    else -> tr("item.desc.relocate")
}

/** Protection of the own base: which one, how long, and the shields in the inventory. */
class ShieldDialog(game: RuinbornGame) : GameDialog(game, tr("shield.title")) {
    override fun build() {
        help(HelpArticle.SHIELD)
        val p = state.player ?: return
        val rules = state.rules ?: return
        val now = game.client.api.serverTime.now()
        val current = p.protection(now)
        if (current == null) content.add(ui.entry(ui.icon(IconSprite.SHIELD), tr("hud.noShield"), tr("shield.none"))).row()
        else {
            val (kind, until) = current
            content.add(ui.entry(ui.icon(IconSprite.SHIELD), tr("hud.shield.${kind.name}"), tr("shield.until", Fmt.dateTime(until), Fmt.rough(until - now)), background = ui.theme.cardBlue, textStyle = "small")).row()
            hint(tr("shield.text.${kind.name}", rules.balance.protection.newbieEndsAtHq))
        }
        hint(tr("shield.ends"))
        val shields = p.items.filter { it.item.isShield && it.count > 0 }.sortedBy { rules.balance.items.shields.getValue(it.item) }
        section(tr("shield.own"))
        if (shields.isEmpty()) hint(tr("shield.noItems"))
        shields.forEach { s -> content.add(ui.entry(ui.icon(IconSprite.SHIELD), tr("item.count", s.item.label(), s.count), itemDescription(rules, s.item), shieldButton(s.item))).row() }
        content.add(ui.button(tr("shield.shop"), "secondary") { replaceBy(ShopDialog(game)) }).row()
    }
}

// ---------------------------------------------------------------- Queues

/** Everything that runs in one queue, and what could be started now (concept section 12). */
class QueueDialog(game: RuinbornGame, private val kind: QueueKind) : GameDialog(game, tr("queue.${kind.name}")) {
    override fun build() {
        help(HelpArticle.BUILD.takeIf { kind == QueueKind.BUILD } ?: HelpArticle.MARCHES.takeIf { kind == QueueKind.MARCHES })
        val p = state.player ?: return
        val rules = state.rules ?: return
        val q = p.queue(kind, rules)
        pill(if (q.total > 0) "${q.used}/${q.total}" else null)
        p.timersOf(kind).forEach { content.add(timerCard(it)).row() }
        when (kind) {
            QueueKind.BUILD -> builds(p, rules, q.free)
            QueueKind.TROOPS -> troops(p)
            QueueKind.RESEARCH -> content.add(ui.button(tr("queue.openResearch"), if (q.free) "default" else "secondary") { replaceBy(ResearchDialog(game)) }).row()
            QueueKind.MARCHES, QueueKind.SCOUTS -> marches(p, q.free)
        }
    }

    /** Buildings that could be upgraded right now, the headquarters first, then the lowest levels. */
    private fun builds(p: PlayerState, rules: Rules, free: Boolean) {
        val next = rules.balance.timers.extraBuildQueueHq.firstOrNull { it > p.hq() }
        if (next != null) hint(tr("queue.nextBuild", next))
        if (free.not()) return hint(tr("build.queuesFull", p.limits.buildQueues))
        val possible = p.buildings.filter { buildProblem(p, rules, it.plot, it.type, it.level + 1) == null }.sortedWith(compareBy({ it.type != BuildingType.HQ }, { it.level }))
        section(tr("queue.possible"))
        if (possible.isEmpty()) hint(tr("queue.nothing"))
        possible.forEach { b ->
            val time = Fmt.duration(rules.buildingTimeMs(b.type, b.level + 1, p.speedBonus(rules, BonusKind.BUILD_SPEED)))
            content.add(ui.entry(ui.icon(SpriteMap.buildingIcon(b.type)), b.type.label(), tr("queue.upgrade", b.level, b.level + 1, time), ui.button(tr("queue.show"), "secondary") { BuildingDialog(game, b.plot).show(stage) })).row()
        }
    }

    private fun troops(p: PlayerState) {
        val idle = p.trainers().filter { t -> p.timers.none { it.kind == TimerKind.TRAIN && it.target == t.name } }
        val heal = p.timers.none { it.kind == TimerKind.HEAL } && p.troops.any { it.wounded > 0 }
        if (idle.isEmpty() && heal.not()) return
        section(tr("queue.idle"))
        if (heal) content.add(ui.entry(ui.icon(IconSprite.HOSPITAL), BuildingType.HOSPITAL.label(), tr("queue.wounded", Fmt.num(p.troops.sumOf { it.wounded })), ui.button(tr("building.heal")) { replaceBy(HospitalDialog(game)) })).row()
        idle.forEach { t -> content.add(ui.entry(ui.icon(SpriteMap.buildingIcon(t)), t.label(), t.trains!!.label(), ui.button(tr("building.train")) { replaceBy(TrainDialog(game, t)) })).row() }
    }

    private fun marches(p: PlayerState, free: Boolean) {
        val scouts = kind == QueueKind.SCOUTS
        if (scouts.not()) p.emergencyRecallAt?.let { content.add(recallCard(p, it)).row() }
        p.marches.filter { (it.kind == MarchKind.SCOUT) == scouts }.sortedBy { it.arriveAt }.forEach { content.add(marchCard(it)).row() }
        if (free) hint(tr(if (scouts) "queue.freeScout" else "queue.freeMarch"))
        p.heroes.filter { it.unlocked.not() }.minByOrNull { it.unlockHq }?.let { if (scouts.not()) hint(tr("queue.nextMarch", it.hero.label(), it.unlockHq)) }
    }
}

/** Card of an own march with remaining time. Tapping opens the actions. */
/** The emergency recall above the marches (E-98): a button if it would bring somebody home, otherwise when it is ready. */
private fun QueueDialog.recallCard(p: PlayerState, readyAt: Long): Table {
    val rules = state.rules!!
    val server = game.client.api.serverTime
    val coming = p.emergencyMarches(rules, server.now()).size
    val seconds = Fmt.num(rules.balance.marches.emergencyRecall.returnSec)
    fun card(text: String, right: Actor) = ui.entry(ui.icon(IconSprite.SIREN), tr("recall.title"), text, right)
    if (readyAt > server.now()) {
        val left = ui.label("", "accent")
        return card(tr("recall.readyIn"), left).apply {
            left.live { (readyAt - server.now()).let { if (it > 0) left.setText(Fmt.countdown(it)) else refresh() } }
        }
    }
    return when (coming) {
        0 -> card(tr("recall.text", seconds), ui.label(tr("recall.ready"), "bold").apply { color = Palette.good })
        else -> card(if (coming == 1) tr("recall.soonOne", seconds) else tr("recall.soon", coming, seconds), ui.button(tr("recall.go")) { askEmergencyRecall(game, stage) })
    }
}

private fun GameDialog.marchCard(m: MarchDto) = ui.tapRow { MarchActionDialog(game, m.id).show(stage) }.apply {
    val server = game.client.api.serverTime
    add(ui.icon(marchIcon(m, state.map), 56f)).size(56f).padRight(16f)
    val col = Table()
    col.add(ui.label(marchTitle(m, state.map), "bold", wrap = true)).growX().row()
    col.add(ui.label(tr("march.details", Fmt.num(m.troopCount), m.heroId?.label() ?: "–"), "muted", wrap = true)).growX()
    add(col).growX()
    val until = if (m.state == MarchState.GATHERING) m.gatherEndAt else if (m.state == MarchState.OUTBOUND || m.state == MarchState.RETURNING) m.arriveAt else null
    if (until != null) {
        val left = ui.label("", "accent")
        left.live { left.setText(Fmt.countdown(until - server.now())) }
        add(left).padLeft(12f)
    }
}

// ---------------------------------------------------------------- Timer actions

/** Tapping an order: speed up, request help, cancel (concept section 12). */
class TimerActionDialog(game: RuinbornGame, private val timerId: Long) : GameDialog(game, tr("timer.title")) {
    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        val t = p.timers.firstOrNull { it.id == timerId }
        if (t == null) {
            hint(tr("timer.done")); return
        }
        val server = game.client.api.serverTime
        content.add(ui.label(timerTitle(t), "bold", wrap = true)).row()
        val left = ui.label("", "large")
        left.live { left.setText(tr("timer.left", Fmt.countdown(t.endsAt - server.now()))) }
        content.add(left).row()
        content.add(ui.bar({ (server.now() - t.startedAt).toFloat() / (t.endsAt - t.startedAt).coerceAtLeast(1) }, Palette.barInfo, 18f)).row()
        val speedups = p.items.filter { it.item.isSpeedup && it.count > 0 }.sortedBy { rules.speedupMs(it.item) }
        section(tr("timer.speedup"))
        if (speedups.isEmpty()) hint(tr("timer.noSpeedups"))
        speedups.forEach { s ->
            val buttons = Table()
            fun use(n: Int) = game.client.command({ speedup(t.id, SpeedupRequest(s.item, n)) }) {}
            buttons.add(ui.button("1×", "secondary") { use(1) }).padLeft(8f)
            val needed = ((t.endsAt - server.now()) / rules.speedupMs(s.item).coerceAtLeast(1) + 1).toInt().coerceIn(1, s.count)
            if (needed > 1) buttons.add(ui.button("$needed×") { use(needed) }).padLeft(8f)
            content.add(ui.entry(ui.icon(IconSprite.SPEEDUP), s.item.label(), tr("timer.stock", s.count), buttons)).row()
        }
        if (t.kind != TimerKind.TRAIN && p.alliance != null) {
            if (t.helpRequested) hint(tr("timer.helpState", t.helpCount, t.helpMax))
            else content.add(ui.button(tr("timer.requestHelp"), "secondary") { game.client.command({ requestHelp(t.id) }) }).row()
        }
        content.add(ui.button(tr("timer.cancel"), "danger") {
            val back = Fmt.percent(rules.balance.timers.cancelRefundShare)
            ConfirmDialog(game, tr("timer.cancel"), t.fromTier?.let { tr("timer.cancelUpgrade", back, it) } ?: tr("timer.cancelConfirm", back), danger = true) { game.client.command({ cancelTimer(t.id) }) { close() } }.show(stage)
        }).padTop(12f).row()
    }
}
