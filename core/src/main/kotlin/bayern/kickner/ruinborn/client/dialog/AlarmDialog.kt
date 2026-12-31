package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.NETWORK_ERROR_TEXT
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.siege.icon
import bayern.kickner.ruinborn.client.siege.siegeIcon
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.Ui
import bayern.kickner.ruinborn.client.ui.isRunning
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AlarmDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeSpecial
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Table

/** The gift for a held alarm at an HQ level: chests in one line, then the items. */
fun Ui.alarmGift(rules: Rules, level: Int): List<Actor> {
    val gift = rules.alarmGift(level)
    val chests = Resource.entries.associateWith { r -> gift.filter { it.chest == r }.sumOf { (it.chestAmount ?: 0) * it.count } }
    val supplies = row(14f).apply { add(cost(Cost(chests.getValue(Resource.FOOD), chests.getValue(Resource.WOOD), chests.getValue(Resource.STEEL)))) }
    return listOf<Actor>(supplies) + gift.mapNotNull { r -> r.item?.let { entry(icon(SpriteMap.item(it)), it.label(), right = label("${r.count}×", "bold")) } }
}

/** How many would be wounded if the horde got through now, calculated like on the server (E-162). */
fun PlayerState.alarmWounded(rules: Rules): Long {
    val atHome = troops.sumOf { it.home.toLong() }
    val away = marches.sumOf { m -> m.troops.orEmpty().sumOf { it.count.toLong() } } + timers.filter { it.fromTier != null }.sumOf { (it.count ?: 0).toLong() }
    return rules.alarmWounded(atHome + away, atHome, limits.marchSize, limits.hospitalCapacity - troops.sumOf { it.wounded.toLong() })
}

/** The horde before the gate: who it is, what can be won and what can be lost (concept section 12, E-160 to E-162). */
class AlarmDialog(game: RuinbornGame) : GameDialog(game, "") {
    private var loading = false
    private var problem: String? = null

    /** The saved attempt cannot be continued. */
    private var broken = false

    override fun build() {
        help(HelpArticle.ALARM)
        val p = state.player ?: return
        val rules = state.rules ?: return
        val a = p.siege?.alarm?.takeIf { it.waiting.not() } ?: return empty()
        titleLabel.setText(tr("alarm.name"))
        val end = a.outcome ?: decided
        if (end == null) running(p, rules, a) else result(p, rules, end == SiegeEnd.WON)
    }

    private fun left(a: AlarmDto) = a.endsAt - game.client.api.serverTime.now()

    private fun running(p: PlayerState, rules: Rules, a: AlarmDto) {
        val alarm = rules.balance.siege.alarm
        livePill { Fmt.countdown(left(a)) }
        val who = Table()
        foes(a.theme).forEach { z -> who.add(ui.icon(z, 72f)).size(72f).padRight(6f) }
        who.add().growX()
        content.add(who).padBottom(4f).row()
        a.theme?.let { content.add(ui.label(it.label(), "accent", wrap = true)).padBottom(4f).row() }
        content.add(ui.label(tr("alarm.text", alarm.waves, themeText(a.theme, rules)), "small", wrap = true)).row()

        // Every level the wall is behind the HQ costs life points.
        val most = rules.balance.siege.lives
        val hq = p.hq()
        val behind = (most - a.lives + alarm.livesPerWallLevel - 1) / alarm.livesPerWallLevel
        content.add(ui.entry(ui.siegeIcon("find_gate", 56f).apply { color = Palette.gold }, tr("alarm.lives", a.lives), if (a.lives >= most) tr("alarm.lives.full") else tr("alarm.lives.less", behind, hq, most), textStyle = "small")).row()

        section(tr("alarm.win"))
        ui.alarmGift(rules, hq).forEach { content.add(it).padBottom(8f).row() }
        section(tr("alarm.lose"))
        val wounded = p.alarmWounded(rules)
        content.add(ui.label(if (wounded > 0) tr("alarm.lose.text", Fmt.percent(alarm.loss), Fmt.num(wounded)) else tr("alarm.lose.none"), "small", wrap = true)).row()

        problem?.let { content.add(ui.label(it, "bad", wrap = true)).row() }
        val saved = game.siegeDesk?.store?.run(SiegeMode.ALARM)?.takeIf { it.rules == p.siege?.rules && it.config.seed == a.seed && broken.not() }
        val time = left(a) > 0
        hadTime = time
        if (time) hint(tr("alarm.left", Fmt.rough(left(a))))
        val again = a.attempts > 0
        if (saved != null) footer.add(ui.mainButton(tr(if (loading) "siege.loading" else "siege.continue"), enabled = loading.not()) {
            load()
            game.resumeSiege(saved, rules.balance.siege) { s ->
                loading = false
                if (stage == null) return@resumeSiege
                if (s != null) return@resumeSiege game.showSiege(s)
                broken = true
                refresh()
            }
        }).row()
        if (time) {
            val text = tr(if (loading && saved == null) "siege.loading" else if (again || saved != null) "alarm.again" else "alarm.go")
            footer.add(ui.button(text, if (saved != null) "secondary" else "default", enabled = loading.not()) {
                if (saved == null) begin() else ConfirmDialog(game, tr("alarm.again"), tr("alarm.quit.ask"), onYes = ::begin).show(stage)
            }.apply { pad(14f, 22f, 14f, 22f) })
        }
    }

    private fun begin() {
        load()
        game.beginAttempt(isWanted = { stage != null }, onFail = { reason ->
            loading = false
            problem = reason ?: if (game.siegeDesk?.store?.pending?.isNotEmpty() == true) tr("siege.settle.failed") else NETWORK_ERROR_TEXT
            if (stage != null) refresh()
        }, onDecided = { end ->
            loading = false
            decided = end
            if (stage != null) refresh()
        })
    }

    private fun load() {
        loading = true
        problem = null
        refresh()
    }

    /** An attempt that was reported just now has decided it, the new state is still on its way. */
    private var decided: SiegeEnd? = null

    /** Whether there was time for another attempt when the window was built. */
    private var hadTime = false

    override fun act(delta: Float) {
        super.act(delta)
        val a = state.player?.siege?.alarm ?: return
        if (stage != null && hadTime && a.isRunning && left(a) <= 0) refresh()
    }

    private fun result(p: PlayerState, rules: Rules, won: Boolean) {
        content.add(ui.label(tr(if (won) "alarm.won" else "alarm.lost"), if (won) "accent" else "bad", wrap = true)).row()
        if (won) {
            content.add(ui.label(tr("alarm.won.text"), "small", wrap = true)).row()
            ui.alarmGift(rules, p.hq()).forEach { content.add(it).padBottom(8f).row() }
        } else content.add(ui.label(tr("alarm.lost.report"), "small", wrap = true)).row()
        footer.add(ui.mainButton(tr("gift.ok")) { close() })
    }

    private companion object {
        /** Whoever makes this horde special. */
        fun foes(t: SiegeTheme?): List<SiegeZombie> = when (t) {
            SiegeTheme.PACK -> List(5) { SiegeZombie.BITER }
            SiegeTheme.TANK -> List(5) { SiegeZombie.ARMORED }
            SiegeTheme.TWINS -> List(2) { SiegeZombie.BOSS }
            SiegeTheme.FOG, null -> List(5) { SiegeZombie.WALKER }
        }

        fun themeText(t: SiegeTheme?, rules: Rules): String = when (t) {
            null -> ""
            SiegeTheme.FOG -> tr("alarm.theme.$t.text", Fmt.percent(1 - rules.balance.siege.waves.specials.getValue(SiegeSpecial.FOG).sight))
            else -> tr("alarm.theme.$t.text")
        }
    }
}
