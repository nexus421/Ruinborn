package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.NETWORK_ERROR_TEXT
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.siege.SavedRun
import bayern.kickner.ruinborn.client.siege.icon
import bayern.kickner.ruinborn.client.siege.strongAgainst
import bayern.kickner.ruinborn.client.siege.task
import bayern.kickner.ruinborn.client.siege.text
import bayern.kickner.ruinborn.client.siege.weakAgainst
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.isRunning
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeRung
import bayern.kickner.ruinborn.shared.siege.SiegeTask
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.laterStart
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.utils.Align

/** The start page of the minigame: go on with a run or begin a new one (E-151). */
class SiegeDialog(game: RuinbornGame) : GameDialog(game, tr("siege.title")) {
    /** Begin at half of the own record. */
    private var later = false

    /** On the way into the field, either way. */
    private var loading = false
    private var problem: String? = null

    /** The saved run cannot be played again. */
    private var broken = false

    override fun build() {
        help(HelpArticle.SIEGE)
        val p = state.player ?: return
        val siege = p.siege ?: return
        val b = state.balance?.siege ?: return
        val hq = p.hq()
        val rung = SiegeLadder(b).at(hq)
        content.add(ui.label(if (siege.record > 0) tr("siege.record", siege.record, siege.recordHq) else tr("siege.tile.none"), "accent", wrap = true)).padBottom(4f).row()
        content.add(ui.label(tr("siege.intro"), "small", wrap = true)).row()

        siege.alarm?.takeIf { it.isRunning }?.let { a ->
            val left = a.endsAt - game.client.api.serverTime.now()
            val card = ui.tapRow(4f) { replaceBy(AlarmDialog(game)) }
            card.style = Button.ButtonStyle(ui.theme.cardRed, ui.theme.dangerDown, null)
            card.add(ui.entry(ui.icon(IconSprite.SIREN), tr("alarm.title", a.theme?.label().orEmpty()), if (left > 0) tr("alarm.tile", Fmt.rough(left)) else null, background = BaseDrawable(), textStyle = "small")).growX()
            content.add(card).row()
        }

        val saved = game.siegeDesk?.store?.run(SiegeMode.ENDLESS)
        val goesOn = saved != null && saved.rules == siege.rules && broken.not()
        if (saved != null && goesOn.not()) content.add(ui.entry(null, "", tr("siege.rulesChanged"), textStyle = "small")).row()
        if (saved != null && goesOn) {
            val card = ui.row()
            card.add(ui.label(tr("siege.continue.text", saved.wave, saved.config.hq), "small", wrap = true)).growX().padBottom(10f).row()
            card.add(ui.mainButton(tr(if (loading) "siege.loading" else "siege.continue"), enabled = loading.not()) { goOn(saved, b) }).growX()
            content.add(card).row()
        }

        section(tr("siege.towers", hq))
        content.add(towers(b, rung)).row()
        val half = laterStart(b, siege.record)
        if (half > 0) content.add(ui.segments(listOf(false to tr("siege.fromFirst"), true to tr("siege.fromHalf", half + 1)), later) { later = it }).row()
        problem?.let { content.add(ui.label(it, "bad", wrap = true)).row() }
        val style = if (goesOn) "secondary" else "default"
        content.add(ui.button(tr(if (loading && goesOn.not()) "siege.loading" else "siege.new"), style, enabled = loading.not()) { newRun(b, goesOn) }.apply { pad(14f, 22f, 14f, 22f) }).row()

        val more = Table()
        more.defaults().growX().uniformX()
        val open = SiegeFind.entries.count { it.isOpen(b, siege) }
        more.add(ui.button(tr("siege.finds"), "secondary") { FindsDialog(game).show(stage) }).padRight(12f)
        more.add(ui.button(tr("siege.help"), "secondary") { SiegeHelpDialog(game, b).show(stage) }).row()
        content.add(more).padBottom(8f).row()
        hint(tr("siege.finds.text", open, SiegeFind.entries.size))
    }

    /** All towers in two rows, and the building plots. */
    private fun towers(b: SiegeBalance, rung: SiegeRung): Table = ui.row(12f).apply {
        SiegeTower.entries.forEachIndexed { i, t ->
            val max = rung.maxLevel[t]
            val cell = Table()
            cell.add(ui.icon(t, 64f).apply { if (max == null) color.a = 0.35f }).size(64f).row()
            cell.add(ui.label(max?.let { tr("siege.towerMax", it) } ?: tr("siege.fromHq", b.towers.getValue(t).unlockHq), "muted", align = Align.center))
            add(cell).growX().uniformX().padBottom(8f)
            if (i % 4 == 3) row()
        }
        add(ui.label(tr("siege.plots", rung.plots), "small", align = Align.center)).colspan(4).growX()
    }

    private fun goOn(saved: SavedRun, b: SiegeBalance) {
        load()
        game.resumeSiege(saved, b) { session ->
            loading = false
            if (stage == null) return@resumeSiege
            if (session != null) return@resumeSiege game.showSiege(session)
            broken = true
            refresh()
        }
    }

    private fun newRun(b: SiegeBalance, replaces: Boolean) {
        fun begin() {
            load()
            game.beginSiege(later, isWanted = { stage != null }) { reason ->
                loading = false
                // Without an answer the player should know whether something of an older run still waits for it.
                val open = game.siegeDesk?.store?.let { it.pending.isNotEmpty() } == true
                problem = reason ?: if (open) tr("siege.settle.failed") else NETWORK_ERROR_TEXT
                if (stage != null) refresh()
            }
        }

        fun explain() {
            if (game.settings.siegeHelpSeen) return begin()
            game.settings.siegeHelpSeen = true
            SiegeHelpDialog(game, b).apply { onClosed = ::begin }.show(stage)
        }
        if (replaces) ConfirmDialog(game, tr("siege.new"), tr("siege.replace"), onYes = ::explain).show(stage) else explain()
    }

    private fun load() {
        loading = true
        problem = null
        refresh()
    }
}

/** Whether it can turn up in a run of this player. */
private fun SiegeFind.isOpen(b: SiegeBalance, siege: SiegeDto): Boolean = b.finds.getValue(this).task == null || this in siege.found

/** All finds. Those with a task keep their name to themselves until it is done. */
class FindsDialog(game: RuinbornGame) : GameDialog(game, tr("siege.finds")) {
    override fun build() {
        val siege = state.player?.siege ?: return
        val b = state.balance?.siege ?: return
        val (open, hidden) = SiegeFind.entries.partition { it.isOpen(b, siege) }
        content.add(ui.label(tr("siege.finds.text", open.size, SiegeFind.entries.size) + ".", "small", wrap = true)).row()
        hidden.forEach { f ->
            val soFar = when (b.finds.getValue(f).task) {
                SiegeTask.KILLS -> siege.kills
                SiegeTask.WAVES -> siege.record.toLong()
                else -> null
            }
            val text = tr("siege.find.task", f.task(b).orEmpty()) + (soFar?.let { " " + tr("siege.find.soFar", Fmt.num(it)) } ?: "")
            row(f, b, tr("siege.find.unknown"), text, known = false)
        }
        open.forEach { row(it, b, it.label(), it.text(b), known = true) }
    }

    private fun row(f: SiegeFind, b: SiegeBalance, title: String, text: String, known: Boolean) {
        val icon = ui.icon(f, b, 56f).apply { if (known.not()) color.a = 0.35f }
        content.add(ui.entry(icon, title, text, textStyle = "small").apply { if (known.not()) color.a = 0.75f }).padBottom(8f).row()
    }
}

/** How the minigame works, and which tower helps against whom. */
class SiegeHelpDialog(game: RuinbornGame, private val b: SiegeBalance) : GameDialog(game, tr("siege.help")) {
    override val rebuildOnState = false

    override fun build() {
        val texts = listOf(
            tr("siege.help.1"), tr("siege.help.2"), tr("siege.help.3"), tr("siege.help.4", b.grenade.start, b.grenade.max), tr("siege.help.5"),
            tr("siege.help.6", Fmt.num(b.towers.getValue(SiegeTower.FLAME).burnSec.toInt())),
        )
        texts.forEach { content.add(ui.label(it, "small", wrap = true)).row() }
        val t = Table()
        t.add().colspan(2)
        t.add(ui.label(tr("siege.help.good"), "good")).left().width(COLUMN).padLeft(10f)
        t.add(ui.label(tr("siege.help.bad"), "bad")).left().width(COLUMN).row()
        SiegeZombie.entries.forEach { z ->
            t.add(ui.icon(z, 56f)).size(56f).padRight(12f)
            val name = Table()
            name.add(ui.label(z.label(), "bold", wrap = true)).growX().row()
            name.add(ui.label(tr("siege.help.$z", b.zombies.getValue(z).leak), "muted", wrap = true)).growX()
            t.add(name).growX().padTop(8f).padBottom(8f)
            // Wire is the same for everybody but one, and stands in the text.
            t.add(towers { z in it.strongAgainst(b) }).width(COLUMN).padLeft(10f)
            t.add(towers { z in it.weakAgainst(b) }).width(COLUMN).row()
        }
        content.add(t).row()
        footer.add(ui.mainButton(tr("siege.help.ok")) { close() })
    }

    private fun towers(those: (SiegeTower) -> Boolean): Table = Table().apply {
        SiegeTower.entries.filter { it != SiegeTower.WIRE && those(it) }.forEach { add(ui.icon(it, 42f)).size(42f).padRight(4f) }
        add().growX()
    }

    private companion object {
        /** Room for three towers. */
        const val COLUMN = 142f
    }
}
