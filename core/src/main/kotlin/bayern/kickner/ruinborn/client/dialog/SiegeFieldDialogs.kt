package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.siege.FieldSelection
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.siege.about
import bayern.kickner.ruinborn.client.siege.hitsSeveral
import bayern.kickner.ruinborn.client.siege.icon
import bayern.kickner.ruinborn.client.siege.names
import bayern.kickner.ruinborn.client.siege.strongAgainst
import bayern.kickner.ruinborn.client.siege.text
import bayern.kickner.ruinborn.client.siege.weakAgainst
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.live
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegePlot
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.Tower
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.utils.Align
import ktx.actors.onClick
import kotlin.math.floor
import kotlin.math.roundToInt

/** With one decimal. */
private fun Double.short(): String = Fmt.num((this * 10).roundToInt() / 10.0)

/** Something about the field while it is played. It dims nothing and lets every tap beside it through to the field. */
abstract class SiegeSheet(game: RuinbornGame, title: String, protected val session: SiegeSession) : GameDialog(game, title) {
    override val rebuildOnState = false
    protected val run get() = session.run

    /** What the field marks for it. */
    open val selection: FieldSelection? = null

    init {
        isModal = false
    }

    override fun drawStageBackground(batch: Batch, parentAlpha: Float, x: Float, y: Float, width: Float, height: Float) = Unit

    /** Whatever this window shows and the run changes by itself. */
    protected abstract fun shows(): Any
    private var shown: Any? = null

    override fun act(delta: Float) {
        super.act(delta)
        // Never replace a button while a finger is on it.
        if (stage != null && shown != shows() && Gdx.input.isTouched.not()) refresh()
    }

    override fun build() {
        shown = shows()
        fill()
    }

    protected abstract fun fill()

    /** Works as soon as there is enough scrap. */
    protected fun TextButton.costs(scrap: Int): TextButton = apply {
        live {
            isDisabled = run.scrap < scrap
            touchable = if (isDisabled) Touchable.disabled else Touchable.enabled
        }
    }
}

/** Choice of a tower for a free plot. */
class BuildDialog(game: RuinbornGame, session: SiegeSession, private val plot: SiegePlot, private val onWork: (Tower) -> Unit = {}) : SiegeSheet(game, "", session) {
    private var kind = session.lastBuilt
    override val selection: FieldSelection get() = FieldSelection(plot, kind)

    /** Prices that are too high are red. */
    override fun shows(): Any = kind to SiegeTower.entries.map { run.scrap >= run.b.towers.getValue(it).cost }

    override fun fill() {
        val start = run.startLevel(kind)
        titleLabel.setText(kind.label())
        // A new tower does not begin at the bottom.
        pill(if (start > 1) tr("common.level", start) else null)
        val cards = Table()
        SiegeTower.entries.forEachIndexed { i, t ->
            // Equal shares of the width, whatever the names want.
            cards.add(card(t)).minWidth(0f).prefWidth(0f).growX().uniform().fill().padBottom(8f).padLeft(if (i % PER_ROW == 0) 0f else 8f)
            if (i % PER_ROW == PER_ROW - 1) cards.row()
        }
        content.add(cards).padBottom(4f).row()
        val b = run.b
        kind.about(b)?.let { content.add(ui.label(it, "small", wrap = true)).row() }
        if (kind != SiegeTower.WIRE && kind != SiegeTower.RADIO) {
            zombies(tr("siege.strong"), "good", kind.strongAgainst(b))
            zombies(tr("siege.weak"), "bad", kind.weakAgainst(b))
        }
        val cost = b.towers.getValue(kind).cost
        footer.add(ui.mainButton(tr("siege.build", Fmt.num(cost))) {
            if (session.act(SiegeMove.Build(plot.index, kind))) {
                session.lastBuilt = kind
                plot.tower?.let(onWork)
                close()
            }
        }.costs(cost))
    }

    private fun card(t: SiegeTower): Actor {
        val open = t in run.maxLevel
        val cost = run.b.towers.getValue(t).cost
        val card = Button(ui.skin, "choice").apply {
            isChecked = t == kind
            isDisabled = open.not()
            touchable = if (open) Touchable.enabled else Touchable.disabled
            pad(12f, 4f, 10f, 4f)
            add(ui.icon(t, 76f)).size(76f).row()
            add(ui.label(t.label(), "small", align = Align.center).apply { setFontScale(Assets.FONT_SCALE * 0.85f) }).padTop(4f).row()
            add(ui.label(if (open) Fmt.num(cost) else tr("siege.fromHq", run.b.towers.getValue(t).unlockHq), if (open.not()) "muted" else if (run.scrap < cost) "bad" else "accent", align = Align.center))
        }
        if (open.not()) card.color.a = 0.5f
        card.onClick {
            if (isDisabled.not()) {
                kind = t
                refresh()
            }
        }
        return card
    }

    private fun zombies(title: String, style: String, list: List<SiegeZombie>) {
        if (list.isEmpty()) return
        val t = Table()
        t.add(ui.label(title, style)).width(180f).left()
        list.forEach { z ->
            t.add(ui.icon(z, 40f)).size(40f).padLeft(4f).padRight(2f)
            t.add(ui.label(z.label(), "small")).padRight(8f)
        }
        t.add().growX()
        content.add(t).padBottom(8f).row()
    }

    private companion object {
        const val PER_ROW = 4
    }
}

/** A tower that stands: what it does now and one level higher. */
class TowerDialog(game: RuinbornGame, session: SiegeSession, private val plot: SiegePlot, private val onWork: (Tower) -> Unit = {}) : SiegeSheet(game, "", session) {
    private val tower = checkNotNull(plot.tower)
    private val max = run.maxLevel.getValue(tower.kind)
    private val upgrade = run.b.towers.getValue(tower.kind).upgrade
    private val ladder by lazy { SiegeLadder(run.b) }
    override val selection = FieldSelection(plot, tower.kind)

    /** Levels the scrap is enough for, at least the next one. */
    private fun affordable(): Int = floor(run.scrap / upgrade).toInt().coerceIn(1, maxOf(1, max - tower.level))

    /** The best tower of the run, if that counts. */
    private fun isStar(): Boolean = SiegeFind.STAR in run.finds && run.isStar(tower)

    /** Other towers, finds and the fog change what it can do. */
    override fun shows(): Any = listOf(tower.level, affordable(), isStar(), tower.power.range, tower.power.dps, tower.power.boost, tower.power.slow, run.towers.size)

    override fun act(delta: Float) {
        super.act(delta)
        if (stage != null && plot.tower !== tower) close()
    }

    override fun fill() {
        titleLabel.setText(tower.kind.label())
        val top = Table()
        top.add(ui.icon(tower.kind, 72f)).size(72f).padRight(16f)
        top.add(ui.label(tr("siege.tower.level", tower.level, max) + if (isStar()) ", " + tr("siege.tower.star") else "", "bold", wrap = true)).growX()
        head.add(top)

        val now = tower.power
        val then = if (tower.level < max) run.preview(tower.kind, plot, tower.level + 1) else null
        val rows = Table()
        fun row(title: String, a: String, b: String?) {
            rows.add(ui.label(title, "small", wrap = true)).growX().padBottom(6f)
            rows.add(ui.label(a, "bold")).right().padLeft(12f)
            rows.add(ui.label(if (b == null || b == a) "" else "» $b", "good")).left().padLeft(12f).row()
        }
        fun whole(v: Double) = Fmt.num(v.roundToInt())
        if (now.dps > 0) row(tr(if (tower.kind.hitsSeveral) "siege.stat.damageEach" else "siege.stat.damage"), whole(now.dps), then?.let { whole(it.dps) })
        if (now.burn > 0) row(tr("siege.stat.burn"), tr("siege.stat.perSecond", whole(now.burn)), then?.let { tr("siege.stat.perSecond", whole(it.burn)) })
        if (now.slow > 0) row(tr("siege.stat.slow"), Fmt.percent((now.slow * 100).roundToInt() / 100.0), then?.let { Fmt.percent((it.slow * 100).roundToInt() / 100.0) })
        if (now.boost > 0) row(tr("siege.stat.boost"), tr("siege.stat.boost.value", Fmt.percent((now.boost * 100).roundToInt() / 100.0)), then?.let { tr("siege.stat.boost.value", Fmt.percent((it.boost * 100).roundToInt() / 100.0)) })
        row(tr("siege.stat.range"), tr("siege.stat.tiles", now.range.short()), then?.let { tr("siege.stat.tiles", it.range.short()) })
        content.add(rows).row()

        val every = run.b.rangeEvery
        val farther = (tower.level / every + 1) * every
        if (farther > tower.level + 1 && farther <= max) hint(tr("siege.moreRange", farther))
        if (then == null) {
            val hq = run.config.hq
            val next = (hq + 1..ladder.top).firstOrNull { ladder.at(it).maxLevel.getValue(tower.kind) > max }
            content.add(ui.entry(null, "", tr("siege.maxLevel", hq) + (next?.let { " " + tr("siege.maxLevel.next", it) } ?: ""), textStyle = "small")).row()
        } else {
            val n = affordable()
            val buttons = Table()
            buttons.defaults().growX().uniformX()
            buttons.add(upgradeButton(tr("siege.upgrade", Fmt.num(upgrade)), 1, "default"))
            if (n > 1) buttons.add(upgradeButton(tr("siege.upgradeMany", n, Fmt.num(n * upgrade)), n, "secondary")).padLeft(12f)
            footer.add(buttons).row()
        }
        footer.add(ui.button(tr("siege.sell", Fmt.num(run.sellValue(tower))), "secondary") {
            session.act(SiegeMove.Sell(plot.index))
            close()
        })
    }

    private fun upgradeButton(text: String, levels: Int, style: String): TextButton = ui.button(text, style) {
        if (session.act(SiegeMove.Upgrade(plot.index, levels))) {
            onWork(tower)
            refresh()
        }
    }.costs(levels * upgrade)
}

/** The gate: what it has left, and what it costs to let somebody through. */
class GateDialog(game: RuinbornGame, session: SiegeSession) : SiegeSheet(game, "", session) {
    override fun shows(): Any = run.lives to run.maxLives

    override fun fill() {
        titleLabel.setText(tr("siege.gate", run.lives, run.maxLives))
        // "Schlurfer und Beißer 1, Gepanzerte und Mutanten 2": whoever costs the same stands together.
        val costs = SiegeZombie.entries.groupBy { run.b.zombies.getValue(it).leak }.toSortedMap().map { (n, list) ->
            tr("siege.gate.cost", list.map { it.label() }.let { names -> if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " " + tr("siege.and") + " " + names.last() }, n)
        }
        content.add(ui.label(tr("siege.gate.text", costs.joinToString(", ")), "small", wrap = true)).row()
        if (run.lives >= run.maxLives) content.add(ui.entry(null, "", tr("siege.gate.full"), textStyle = "small")).row()
        else run.b.repairCost.let { cost -> footer.add(ui.mainButton(tr("siege.gate.repair", Fmt.num(cost))) { if (session.act(SiegeMove.Repair)) refresh() }.costs(cost)) }
    }
}

/** After every fifth wave: one of three, for the whole run. The first tap only selects, a finger may still be on the display from playing. */
class FindDialog(game: RuinbornGame, private val session: SiegeSession, private val onPause: () -> Unit = {}) : GameDialog(game, "") {
    override val rebuildOnState = false
    override val popup = true
    override val closable = false
    private val run get() = session.run
    private var choice: Int? = null
    private var waited = false

    override fun build() {
        val offer = run.offer ?: return
        val b = run.b
        waited = run.waitsForSeed
        val prepares = run.wave == 0
        val total = run.startFinds
        titleLabel.setText(if (prepares) tr("siege.find.start") else tr("siege.find.title", run.held))
        content.add(ui.label((if (prepares && total > 1) tr("siege.find.count", run.finds.size + 1, total) + " " else "") + tr("siege.find.text"), "small", wrap = true)).row()
        offer.forEachIndexed { i, f ->
            val have = run.finds.count { it == f }
            val card = Button(ui.skin, "choice").apply {
                isChecked = i == choice
                add(ui.entry(ui.icon(f, b, 60f), if (have > 0) tr("siege.find.have", f.label(), have) else f.label(), f.text(b), background = EMPTY, textStyle = "small")).growX()
            }
            card.onClick {
                choice = i
                refresh()
            }
            content.add(card).padBottom(10f).row()
        }
        if (run.finds.isNotEmpty()) hint(tr("siege.find.own") + ": " + run.finds.names())
        val chosen = choice?.let(offer::getOrNull)
        val text = if (chosen == null) tr("siege.find.tap") else if (waited) tr("siege.find.waiting") else tr("siege.find.take", chosen.label())
        if (waited) footer.add(ui.label(tr("siege.find.saved"), "muted", wrap = true, align = Align.center)).row()
        footer.add(ui.mainButton(text, enabled = chosen != null && waited.not()) { take() }).row()
        footer.add(ui.button(tr("siege.pause"), "link") { onPause() })
    }

    private fun take() {
        if (session.act(SiegeMove.Pick(choice ?: return)).not()) return
        choice = null
        if (run.offer != null) refresh() else close()
    }

    override fun act(delta: Float) {
        super.act(delta)
        if (stage == null) return
        if (run.offer == null) close() else if (waited != run.waitsForSeed) refresh()
    }

    override fun back() = onPause()

    private companion object {
        val EMPTY = com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable()
    }
}

/** What a pause offers. Back leaves the field from here, the run is saved. */
class SiegePauseDialog(game: RuinbornGame, private val session: SiegeSession, private val onStill: () -> Unit = {}, private val onLeave: () -> Unit = {}) : GameDialog(game, tr("siege.pause")) {
    override val rebuildOnState = false
    override val popup = true
    override val closable = false

    override fun build() {
        val left = (state.player?.siege?.alarm?.endsAt ?: 0) - game.client.api.serverTime.now()
        val text = if (session.mode == SiegeMode.ENDLESS) tr("siege.pause.text") else if (left > 0) tr("alarm.pause.text", Fmt.rough(left)) else tr("alarm.pause.last")
        content.add(ui.label(text, "small", wrap = true)).row()
        if (session.run.finds.isNotEmpty()) content.add(ui.entry(null, tr("siege.find.own"), session.run.finds.names(), textStyle = "small")).row()
        content.add(ui.mainButton(tr("siege.pause.go")) { close() }).row()
        if (session.run.offer == null) content.add(ui.button(tr("siege.pause.build"), "secondary") { close(); onStill() }).row()
        content.add(ui.button(tr("siege.help"), "secondary") { SiegeHelpDialog(game, session.run.b).show(stage) }).row()
        content.add(ui.button(tr("siege.pause.leave"), "secondary") { onLeave() }).row()
        val ask = if (session.mode == SiegeMode.ALARM) tr("alarm.quit.ask") else tr("siege.pause.quit.ask", session.held)
        content.add(ui.button(tr("siege.pause.quit"), "danger") { ConfirmDialog(game, tr("siege.pause.quit"), ask, danger = true) { close(); session.giveUp() }.show(stage) }).row()
    }

    override fun back() = onLeave()
}

/** The end of a run: what it was worth, what is new and who did the work. */
class SiegeEndDialog(game: RuinbornGame, private val session: SiegeSession, private val onAgain: (onFail: () -> Unit) -> Unit = {}, private val onLeave: () -> Unit = {}) : GameDialog(game, "") {
    override val rebuildOnState = false
    override val closable = false
    private val run get() = session.run

    /** The next run is on its way. */
    private var loading = false

    /** Seconds since it opened. A moment without an answer is not worth a message. */
    private var age = 0f
    private fun shows(): Any = listOf(session.held, session.isReported, session.refused, session.discovered, isLate())
    private fun isLate() = session.isReported.not() && age > PATIENCE_SEC
    private var shown: Any? = null

    override fun build() {
        shown = shows()
        val b = run.b
        val isAlarm = session.mode == SiegeMode.ALARM
        val refused = session.refused
        titleLabel.setText(
            when {
                isAlarm.not() -> tr("siege.end", session.held)
                refused != null -> tr("alarm.title", run.config.theme?.label().orEmpty())
                else -> tr(if (isWon()) "alarm.won" else "alarm.lost")
            },
        )
        when {
            isAlarm && refused == null -> alarm()
            refused != null -> content.add(ui.label(refused, "bad", wrap = true)).row()
            session.held > session.recordBefore -> content.add(ui.label(tr("siege.end.record"), "accent", wrap = true)).row()
            else -> content.add(ui.label(tr("siege.end.old", session.recordBefore), wrap = true)).row()
        }
        if (refused == null && isLate()) hint(tr(if (isAlarm) "alarm.waiting" else "siege.end.waiting"))
        if (session.discovered.isNotEmpty()) {
            section(tr("siege.end.found"))
            session.discovered.sorted().forEach { f -> content.add(ui.entry(ui.icon(f, b, 60f), f.label(), f.text(b), textStyle = "small")).padBottom(8f).row() }
        }
        damage()
        if (run.finds.isNotEmpty()) content.add(ui.entry(null, tr("siege.find.own"), run.finds.names(), textStyle = "small")).row()
        if (session.mode == SiegeMode.ENDLESS && run.config.hq < SiegeLadder(b).top) (run.config.hq + 1).let { next -> hint(tr("siege.end.next", next, SiegeLadder(b).at(next).step.text())) }
        val again = isAlarm.not() || isWon().not() && session.outcome == null && state.player?.siege?.alarm?.outcome == null && timeLeft() > 0
        if (again) footer.add(ui.mainButton(tr(if (loading) "siege.loading" else if (isAlarm) "alarm.again" else "siege.end.again"), enabled = loading.not()) {
            loading = true
            refresh()
            onAgain {
                loading = false
                if (stage != null) refresh()
            }
        }).row()
        footer.add(ui.button(tr("siege.end.leave"), if (again) "secondary" else "default") { onLeave() })
    }

    /** What the server says counts, as soon as it says something. */
    private fun isWon() = if (session.isReported) session.outcome == SiegeEnd.WON else session.refused == null && run.end == SiegeEnd.WON

    private fun timeLeft(): Long = (state.player?.siege?.alarm?.endsAt ?: 0) - game.client.api.serverTime.now()

    /** The gift is only promised when it is there. */
    private fun alarm() {
        val waves = run.b.alarm.waves
        when {
            isWon() -> if (session.isReported) {
                content.add(ui.label(tr("alarm.won.text"), "accent", wrap = true)).row()
                state.rules?.let { rules -> ui.alarmGift(rules, state.player?.hq() ?: run.config.hq).forEach { content.add(it).padBottom(8f).row() } }
            }
            session.outcome == SiegeEnd.LOST || timeLeft() <= 0 -> content.add(ui.label(tr("alarm.lost.over", session.held, waves), wrap = true)).row()
            else -> content.add(ui.label(tr("alarm.lost.text", session.held, waves, Fmt.rough(timeLeft())), wrap = true)).row()
        }
    }

    /** Shares of the whole damage, the biggest first. */
    private fun damage() {
        val all = SiegeTower.entries.map { it.label() to run.stats.damage[it.ordinal] } + (tr("siege.end.grenades") to run.stats.grenadeDamage)
        val list = all.filter { it.second > 0 }.sortedByDescending { it.second }
        if (list.isEmpty()) return
        section(tr("siege.end.damage"))
        val sum = list.sumOf { it.second }
        val t = Table()
        t.defaults().padBottom(8f)
        list.take(MOST_ROWS).forEach { (name, d) ->
            t.add(ui.label(name, "small")).left()
            t.add(ui.bar({ (d / list.first().second).toFloat() }, Palette.accent)).growX().padLeft(14f).padRight(14f)
            t.add(ui.label(Fmt.percent((d / sum * 100).roundToInt() / 100.0), "small")).right().row()
        }
        content.add(t).row()
    }

    override fun act(delta: Float) {
        super.act(delta)
        age += delta
        if (stage != null && shown != shows()) refresh()
    }

    override fun back() = onLeave()

    private companion object {
        const val MOST_ROWS = 6
        const val PATIENCE_SEC = 1.5f
    }
}
