package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.BuildInfo
import bayern.kickner.ruinborn.client.dialog.AllianceDialog
import bayern.kickner.ruinborn.client.dialog.messagesDialog
import bayern.kickner.ruinborn.client.dialog.MoreDialog
import bayern.kickner.ruinborn.client.dialog.QueueDialog
import bayern.kickner.ruinborn.client.dialog.ShieldDialog
import bayern.kickner.ruinborn.client.dialog.SiegeDialog
import bayern.kickner.ruinborn.client.dialog.TasksDialog
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.siege.siegeIcon
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.shared.dto.AlarmDto
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.IncomingDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.TimeUtils
import ktx.actors.onClick

/** Text of a timer for the bar and dialogs. */
fun timerTitle(t: TimerDto): String = when (t.kind) {
    TimerKind.BUILD -> tr("timer.build", t.buildingType?.label() ?: "", t.level ?: 0)
    TimerKind.RESEARCH -> tr("timer.research", t.tech?.label() ?: "", t.level ?: 0)
    TimerKind.TRAIN -> {
        val count = Fmt.num(t.count ?: 0)
        val unit = t.unitType?.label() ?: ""
        t.fromTier?.let { tr("timer.upgrade", count, unit, it, t.tier ?: 0) } ?: tr("timer.train", count, unit, t.tier ?: 0)
    }
    TimerKind.HEAL -> tr("timer.heal", Fmt.num(t.units.sumOf { it.count }))
}

fun marchTitle(m: MarchDto, map: MapData): String = when (m.state) {
    MarchState.GATHERING -> m.gathers(map)?.let { tr("march.gathers", it.label()) } ?: tr("march.state.GATHERING")
    MarchState.STATIONED -> if (m.kind == MarchKind.GARRISON) withTarget(m) else tr("march.state.STATIONED")
    MarchState.WAITING -> tr("march.state.WAITING")
    MarchState.RETURNING -> tr("march.state.RETURNING")
    MarchState.OUTBOUND -> withTarget(m, m.gathers(map)?.let { tr("march.gather", it.label()) } ?: m.kind.label())
}

private fun withTarget(m: MarchDto, title: String = m.kind.label()) = "$title (${m.toX}, ${m.toY})"

/** What a march gathers or is going to gather (E-86), `null` for other marches and if the map does not show the field. */
private fun MarchDto.gathers(map: MapData): Resource? =
    if (kind == MarchKind.GATHER && state != MarchState.RETURNING) map.byTile[toX to toY]?.resType else null

fun marchIcon(m: MarchDto, map: MapData): IconSprite = when (m.kind) {
    MarchKind.GATHER -> m.gathers(map)?.let { resourceSprite(it) } ?: IconSprite.CRATE
    MarchKind.SCOUT -> IconSprite.SCOUT
    MarchKind.REINFORCE, MarchKind.GARRISON -> IconSprite.SHIELD
    MarchKind.ATTACK, MarchKind.RALLY -> IconSprite.SWORD
}

/** Why nobody can attack the base right now. The longest protection counts. */
enum class Protection { NEWBIE, SHIELD, OFFLINE }

/** Kind and end of the protection at [now], `null` without one. */
fun PlayerState.protection(now: Long): Pair<Protection, Long>? =
    listOf(Protection.NEWBIE to protectionUntil, Protection.OFFLINE to offlineUntil, Protection.SHIELD to shieldUntil).filter { it.second > now }.maxByOrNull { it.second }

/**
 * Overlay above base and map (concept section 12): resources, power and banners at the top, queues and navigation at the bottom. Only the base also
 * shows the next goal and the protection. A gift appears as long as a reward waits (E-169).
 */
class Hud(private val game: RuinbornGame, private val stage: Stage, private val onMap: Boolean) {
    private val ui = game.ui
    private val root = Table().apply { setFillParent(true); top() }
    private val topBar = Table()
    private val chips = Table()
    private val banners = Table()
    private val gift = Table().apply { setFillParent(true); bottom().right() }
    private val queues = Table()
    private val bottomBar = Table()

    /** A running countdown: label, target time and text format for the remaining time. */
    private class Countdown(val label: Label, val endsAt: Long, val format: (Long) -> String)

    private val countdowns = mutableListOf<Countdown>()
    private val refreshedFor = mutableSetOf<Long>()
    private var last: GameState? = null

    /** When the connection was lost. Short interruptions are not worth a message. */
    private var offlineSince = 0L
    private var offlineShown = false
    private var recallShown = false

    init {
        banners.defaults().growX().padTop(8f)
        root.add(topBar).growX().pad(8f, 10f, 0f, 10f).row()
        root.add(chips).growX().pad(8f, 10f, 0f, 10f).row()
        root.add(banners).growX().pad(0f, 10f, 0f, 10f).row()
        root.add().expand().row()
        root.add(queues).growX().pad(0f, 10f, 10f, 10f).row()
        root.add(bottomBar).growX().bottom()
        stage.addActor(root)
        stage.addActor(gift)
        setSafeArea(SafeArea())
        game.client.store.listen { if (stage.root.stage != null) update(it) }
    }

    fun update(s: GameState) {
        if (s == last) return
        last = s
        if (s.connected || s.loggedIn.not()) offlineSince = 0 else if (offlineSince == 0L) offlineSince = TimeUtils.millis()
        val p = s.player ?: return buildEmpty()
        countdowns.clear()
        buildTop(p)
        buildChips(p)
        buildGift(p)
        buildBanners(s, p)
        buildQueues(p, s.rules)
        buildBottom(p)
    }

    /** Nothing is loaded yet. Without a connection the app says so, otherwise the player would look at an empty base (E-76). */
    private fun buildEmpty() {
        banners.clearChildren()
        gift.clearChildren()
        offlineShown = offline()
        if (offlineShown.not()) return
        banners.add(banner(tr("hud.noConnection"), ui.theme.bannerYellow)).row()
        banners.add(ui.button(tr("hud.toLogin"), "secondary") { game.client.logout() })
    }

    private fun offline() = offlineSince != 0L && TimeUtils.timeSinceMillis(offlineSince) > OFFLINE_SHOWN_AFTER_MS

    private fun buildTop(p: PlayerState) {
        topBar.clearChildren()
        topBar.background = ui.theme.bar
        topBar.pad(10f, 12f, 10f, 8f)
        fun cell(icon: Actor, value: String, below: String, style: String = "bold"): Table {
            val cell = Table()
            cell.add(icon).size(TOP_ICON).padRight(6f)
            val col = Table()
            col.add(ui.label(value, style)).left().row()
            col.add(ui.label(below, "muted")).left().padTop(-3f)
            cell.add(col).left().expandX()
            topBar.add(cell).growX().uniformX()
            return cell
        }
        p.resources.forEach { r ->
            val full = r.amount >= r.capacity
            cell(ui.resourceIcon(r.resource, TOP_ICON), Fmt.num(r.amount), if (full) tr("hud.full") else "+" + Fmt.num(r.perHour), if (full) "accent" else "bold")
        }
        cell(ui.icon(IconSprite.SWORD, TOP_ICON), Fmt.num(p.power), tr("hud.power")).apply {
            touchable = Touchable.enabled
            onClick { MoreDialog.openGuide(game, stage, "fight") }
        }
    }

    /** One line with a small picture. */
    private fun chip(icon: IconSprite, text: String, background: Drawable, onTap: () -> Unit): Label {
        val t = Table()
        t.background = background
        t.pad(6f, 14f, 8f, 14f)
        t.touchable = Touchable.enabled
        t.add(ui.icon(icon, TOP_ICON)).size(TOP_ICON).padRight(10f)
        val label = ui.line(text, "small")
        t.add(label).minWidth(0f).growX().left()
        t.onClick { onTap() }
        chips.add(t).growX().uniformX().height(CHIP).space(8f)
        return label
    }

    /** The next goal and the protection, only in the base. */
    private fun buildChips(p: PlayerState) {
        chips.clearChildren()
        if (onMap) return
        val goal = p.nextGoal()
        chip(IconSprite.STAR, goal?.let { tr("achievement.${it.id.name}") } ?: tr("hud.allGoals"), ui.theme.bar) {
            TasksDialog(game, if (p.claimable() == 0 && goal != null) "achievements" else null).show(stage)
        }
        val shield = p.protection(game.client.api.serverTime.now())
        val label = chip(IconSprite.SHIELD, tr("hud.noShield"), if (shield == null) ui.theme.bar else ui.theme.bannerBlue) { ShieldDialog(game).show(stage) }
        if (shield != null) countdown(label, shield.second) { left -> tr("hud.shieldLeft", Fmt.rough(left)) }
    }

    /** Only there while a reward waits. */
    private fun buildGift(p: PlayerState) {
        gift.clearChildren()
        val waiting = p.claimable()
        if (waiting == 0) return
        val button = Table().apply { background = ui.theme.bar }
        button.add(ui.icon(IconSprite.GIFT, 56f)).size(56f)
        val number = Table().apply { top().right(); add(ui.badge(if (waiting > 99) "99+" else "$waiting")).padTop(-16f).padRight(-12f) }
        val both = Stack(button, number)
        both.name = "gift"
        both.touchable = Touchable.enabled
        both.onClick { TasksDialog(game).show(stage) }
        gift.add(both).size(TAP)
    }

    /** Shows the remaining time at once and then with every frame. */
    private fun countdown(label: Label, endsAt: Long, format: (Long) -> String) {
        label.setText(format(endsAt - game.client.api.serverTime.now()))
        countdowns += Countdown(label, endsAt, format)
    }

    private fun banner(text: String, drawable: Drawable, onTap: (() -> Unit)? = null): Table {
        val t = Table()
        t.background = drawable
        t.pad(12f, 20f, 14f, 20f)
        t.add(ui.label(text, "small", wrap = true)).growX()
        if (onTap != null) {
            t.touchable = Touchable.enabled
            t.onClick { onTap() }
        }
        return t
    }

    private fun buildBanners(s: GameState, p: PlayerState) {
        banners.clearChildren()
        p.siege?.alarm?.takeIf { it.isRunning }?.let { banners.add(alarmBanner(it)).row() }
        p.boss?.let { banners.add(bossBanner(it)).row() }
        offlineShown = offline()
        if (offlineShown) banners.add(banner(tr("hud.reconnecting"), ui.theme.bannerYellow)).row()
        recallShown = recallHelps(s)
        val recallAt = if (recallShown) p.attackOnMe() else null
        p.incoming.forEach { inc ->
            val row = banner("", ui.theme.bannerRed)
            val l = row.cells.first().actor as Label
            // A waiting rally has not started yet, the countdown runs to its start.
            countdown(l, inc.arriveAt) { left -> tr(if (inc.launchAt != null) "hud.incomingWaiting" else "hud.incoming", inc.place() ?: inc.kind.label(), inc.attacker, Fmt.countdown(left)) }
            // Only the text can be tapped, a tap on the button below would count twice (E-84).
            if (inc.onBase) {
                l.touchable = Touchable.enabled
                l.onClick { ShieldDialog(game).show(stage) }
            }
            if (inc === recallAt) {
                row.row()
                row.add(ui.mainButton(tr("recall.all"), IconSprite.SIREN) { askEmergencyRecall(game, stage) }).growX().padTop(10f)
            }
            banners.add(row).row()
        }
        s.notices.lastOrNull()?.let { n ->
            banners.add(banner(tr("hud.notice", n), ui.theme.bannerBlue) {
                game.client.store.update { it.copy(notices = emptyList()) }
            }).row()
        }
        val latest = s.version?.latestClientVersion ?: 0
        if (latest > BuildInfo.VERSION_CODE) {
            banners.add(banner(tr("hud.updateAvailable"), ui.theme.bannerBlue) { game.updateUrl?.let { Gdx.net.openURI(it) } }).row()
        }
    }

    /** The horde before the gate and the time that is left. A tap leads there (E-160). */
    private fun alarmBanner(a: AlarmDto): Table {
        val row = banner("", ui.theme.bannerRed) { game.showGate() }
        val label = row.cells.first().actor as Label
        label.setText(a.text(a.endsAt - game.client.api.serverTime.now()))
        countdowns += Countdown(label, a.endsAt, a::text)
        return row
    }

    /** Time and place of the boss, later what is left of it. A tap leads there (E-124). */
    private fun bossBanner(b: BossDto): Table {
        val row = banner("", if (b.isHere) ui.theme.bannerYellow else ui.theme.bannerBlue) {
            game.showMap()
            game.mapScreen().focus(b.x, b.y)
        }
        val label = row.cells.first().actor as Label
        fun text(left: Long) = if (b.isHere) tr("hud.boss", b.x, b.y, bossPercent(b.leftShare), Fmt.countdown(left)) else tr("hud.bossPlanned", Fmt.time(b.startsAt), b.x, b.y)
        val until = if (b.isHere) b.endsAt else b.startsAt
        label.setText(text(until - game.client.api.serverTime.now()))
        countdowns += Countdown(label, until, ::text)
        return row
    }

    /** The emergency recall would help against an attack right now (E-98). */
    private fun recallHelps(s: GameState): Boolean {
        val p = s.player ?: return false
        return p.attackOnMe() != null && s.rules?.let { p.canRecallAll(it, game.client.api.serverTime.now()) } == true
    }

    // ---------------------------------------------------------------- Queues

    private fun buildQueues(p: PlayerState, rules: Rules?) {
        queues.clearChildren()
        if (rules == null) return
        queues.defaults().growX().uniformX().height(98f).space(8f)
        val kinds = if (onMap) listOf(QueueKind.MARCHES, QueueKind.SCOUTS) else listOf(QueueKind.BUILD, QueueKind.TROOPS, QueueKind.RESEARCH)
        kinds.forEach { kind -> queues.add(queueBox(p.queue(kind, rules), kind)) }
    }

    private fun queueBox(q: QueueInfo, kind: QueueKind): Table {
        val title = tr("queue.${kind.name}") + if (q.total > 1) " ${q.used}/${q.total}" else ""
        val until = q.until
        val (box, label) = when {
            until != null -> box(title, "", Palette.text) { now -> (now - q.from).toFloat() / (until - q.from).coerceAtLeast(1) }
            q.total == 0 -> box(title, tr("queue.locked"), Palette.muted, null)
            q.free -> box(title, tr("queue.free"), Palette.good, null)
            else -> box(title, tr("queue.busy"), Palette.text, null)
        }
        if (until != null) countdowns += Countdown(label, until) { left -> if (left > 0) Fmt.countdown(left) else tr("hud.done") }
        box.onClick { QueueDialog(game, kind).show(stage) }
        return box
    }

    /** Title, value and a thin progress line at the lower edge. */
    private fun box(title: String, value: String, color: com.badlogic.gdx.graphics.Color, progress: ((Long) -> Float)?): Pair<Table, Label> {
        val stack = Stack()
        val t = Table()
        t.background = ui.theme.bar
        t.pad(6f, 16f, 16f, 10f)
        val label = ui.label(value, "bold").apply { this.color = color }
        t.add(ui.line(title, "muted")).minWidth(0f).growX().left().row()
        t.add(label).growX().left().padTop(-3f)
        stack.add(t)
        if (progress != null) stack.add(Table().apply {
            bottom()
            add(ui.bar({ progress(game.client.api.serverTime.now()) }, Palette.barInfo, 7f)).growX().pad(0f, 14f, 7f, 14f)
        })
        val outer = Table()
        outer.touchable = Touchable.enabled
        outer.add(stack).grow()
        return outer to label
    }

    private fun buildBottom(p: PlayerState) {
        bottomBar.clearChildren()
        bottomBar.background = ui.theme.bar
        bottomBar.pad(8f, 6f, 12f, 6f)
        bottomBar.defaults().growX().uniformX()
        fun add(b: Button) = bottomBar.add(b)
        if (onMap) add(ui.iconButton(IconSprite.BASE, tr("nav.base")) { game.showBase() })
        else add(ui.iconButton(IconSprite.MAP, tr("nav.map")) { game.showMap() })
        add(ui.iconButton(IconSprite.ALLIANCE, tr("nav.alliance"), p.allianceNews()) { AllianceDialog(game).show(stage) })
        if (p.siege != null) add(ui.iconButton(ui.siegeIcon("nav", 58f), tr("nav.siege")) { SiegeDialog(game).show(stage) })
        add(ui.iconButton(IconSprite.CHAT, tr("nav.messages"), p.unreadReports) { messagesDialog(game).show(stage) })
        add(ui.iconButton(IconSprite.GEAR, tr("nav.more"), MoreDialog.news(game, p)) { MoreDialog(game).show(stage) })
    }

    /** After the inventory was opened the counter of "More" changes without a new game state. */
    fun refreshNews() {
        last?.player?.let { buildBottom(it) }
    }

    /** Space the bars take away at the bottom, for buttons above them. */
    val bottomHeight: Float get() = queues.y + queues.height

    private var stockAsked = 0L

    /** Updates countdowns every frame. Expired timers trigger one reload. */
    fun act() {
        val now = game.client.api.serverTime.now()
        countdowns.forEach { c ->
            val left = c.endsAt - now
            c.label.setText(c.format(left))
            if (left <= 0 && refreshedFor.add(c.endsAt)) game.client.refreshState()
        }
        // The server does not report plain production. Without this the stock would stand still until something else happens (E-112).
        val shown = last?.player?.serverTime
        if (shown != null && now - shown > STOCK_OLD_AFTER_MS && now - stockAsked > STOCK_OLD_AFTER_MS) {
            stockAsked = now
            game.client.refreshState()
        }
        // The recall gets ready, or the last march gets home, without a new game state.
        if (offline() != offlineShown || last?.let { recallHelps(it) != recallShown } == true) last?.let { s -> last = null; update(s) }
    }

    /** The bars start inside the safe area, base and map still fill the whole display behind them. */
    fun setSafeArea(safe: SafeArea) {
        root.pad(safe.top, safe.side, safe.bottom, safe.side).invalidate()
        // On the map the button for the own base is below it.
        gift.pad(0f, 0f, BUTTONS_UP + safe.bottom + if (onMap) TAP + 10f else 0f, 12f + safe.side).invalidate()
    }

    fun setVisible(v: Boolean) {
        root.isVisible = v
        gift.isVisible = v
    }
}

/** Pictures in the bar at the top and in the line below it. */
private const val TOP_ICON = 36f
private const val CHIP = 60f

/** Round buttons at the right edge begin this far above the lower edge. */
const val BUTTONS_UP = 270f

private const val OFFLINE_SHOWN_AFTER_MS = 1_500L

/** From this age on the app asks for the current stock. */
private const val STOCK_OLD_AFTER_MS = 60_000L

/** What is under attack, if it is not the own base. */
private fun IncomingDto.place(): String? = target?.let { tr("hud.incomingOutpost", it) } ?: field?.let { tr("hud.incomingField", it.x, it.y) }

/** The horde is there. It stays until the outcome is known, also a little longer than its time. */
val AlarmDto.isRunning: Boolean get() = waiting.not() && outcome == null

/** "Zombieangriff: Nebel, noch 5:01:20", [left] = milliseconds until the end. */
fun AlarmDto.text(left: Long): String = theme?.label().orEmpty().let { name -> if (left > 0) tr("alarm.banner", name, Fmt.countdown(left)) else tr("alarm.banner.last", name) }

/** Whether this attack is meant for the own base (E-112). */
val IncomingDto.onBase: Boolean get() = target == null && field == null && kind != MarchKind.SCOUT
