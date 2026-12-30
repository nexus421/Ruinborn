package bayern.kickner.ruinborn.client.screen

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.BuildingDialog
import bayern.kickner.ruinborn.client.dialog.buildProblem
import bayern.kickner.ruinborn.client.dialog.openStartDialog
import bayern.kickner.ruinborn.client.render.BaseContent
import bayern.kickner.ruinborn.client.render.BaseLook
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.throughTheGateOf
import bayern.kickner.ruinborn.client.ui.onBase
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import com.badlogic.gdx.Gdx

/** Base view with 20 building plots: swiping pans, two fingers or the mouse wheel zoom (concept section 12). */
class BaseScreen(game: RuinbornGame) : WorldScreen(game, onMap = false) {
    private val renderer get() = game.baseRenderer
    private var content: BaseContent? = null
    private var selected: Plot? = null
    private var startDialogShown = false
    private var startScreenDone = false
    private var shown: PlayerState? = null
    override val minZoom = 0.5f
    override val maxZoom = 1.6f

    init {
        camera.position.set(Iso.screenX(9.7f, 10.3f), Iso.screenY(9.7f, 10.3f), 0f)
    }

    override fun show() {
        super.show()
        if (startDialogShown.not() && game.options.startDialog != null) {
            startDialogShown = true
            openStartDialog(game, stage, game.options.startDialog)
        }
    }

    private fun look(): BaseLook? {
        val s = game.client.state
        val p = s.player ?: return null
        val rules = s.rules ?: return null
        if (p !== shown) {
            shown = p
            content = BaseContent.of(
                p, game.assets.layout,
                requiredHq = { plot -> if (plot.isResourcePlot) rules.balance.resourcePlots.getValue(plot) else rules.building(plot.fixedType!!).unlockHq },
                upgradable = { plot, type, level -> buildProblem(p, rules, plot, type, level) == null },
            )
        }
        content?.let(renderer::show)
        val now = game.client.api.serverTime.now()
        return BaseLook(
            time, now, night(), p.cosmetics.skin, game.settings.badges, lively = game.settings.saver.not(), dead = game.settings.dead, marches = p.marches.throughTheGateOf(p.base.x, p.base.y), selected = selected,
            battle = s.battles.any { it.event.targetKind == MapObjectKind.BASE && it.event.defenderId == p.playerId && now < it.until },
            alarm = p.incoming.any { it.onBase },
        )
    }

    private var current: BaseLook? = null

    override fun prepareWorld() {
        current = look()?.also { renderer.prepare(batch, camera, it) }
    }

    override fun renderWorld() {
        if (startScreenDone.not() && game.options.startScreen == "map" && game.client.state.map.objects.isNotEmpty()) {
            startScreenDone = true
            Gdx.app.postRunnable { game.showMap() }
        }
        current?.let { renderer.render(batch, camera, it) }
    }

    override fun onTap(sx: Float, sy: Float) {
        if (game.client.state.player == null) return
        val plot = renderer.plotAt(sx, sy) ?: return
        selected = plot
        BuildingDialog(game, plot).apply { onClosed = { selected = null } }.show(stage)
    }

    override fun clampCamera() {
        camera.position.x = camera.position.x.coerceIn(-850f, 850f)
        camera.position.y = camera.position.y.coerceIn(-1250f, -20f)
    }
}
