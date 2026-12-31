package bayern.kickner.ruinborn.client.screen

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.dialog.openStartDialog
import bayern.kickner.ruinborn.client.render.MapRenderer
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.ui.BUTTONS_UP
import bayern.kickner.ruinborn.client.ui.SafeArea
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import kotlinx.coroutines.launch
import ktx.actors.onClick

/** World map: swiping pans, two fingers or the mouse wheel zoom. A button centers the own base. */
class MapScreen(game: RuinbornGame) : WorldScreen(game, onMap = true) {
    private val renderer = MapRenderer(game.assets)
    private var selected: Pair<Int, Int>? = null
    /** Player whose base the map has been centered on. */
    private var centered: Long? = null
    private var startDialogShown = false
    override val minZoom = 0.5f
    override val maxZoom = 3.0f

    private val overlay = Table().apply { setFillParent(true); bottom().right() }

    init {
        val home = Table().apply { background = game.ui.theme.bar; touchable = Touchable.enabled }
        home.name = "home"
        home.add(game.ui.icon(IconSprite.BASE, 56f)).size(56f).pad(12f)
        home.onClick { centerOnBase() }
        overlay.add(home)
        overlay.padBottom(BUTTONS_UP).padRight(12f)
        stage.addActor(overlay)
    }

    override fun onSafeArea(safe: SafeArea) {
        super.onSafeArea(safe)
        overlay.padBottom(BUTTONS_UP + safe.bottom).padRight(12f + safe.side).invalidate()
    }

    override fun show() {
        super.show()
        game.io.launch { game.client.reloadMap() }
        val me = game.client.state.player?.playerId
        if (me == null || centered != me) {
            centerOnBase()
            centered = me
        }
        if (startDialogShown.not() && game.options.startDialog != null) {
            startDialogShown = true
            openStartDialog(game, stage, game.options.startDialog)
        }
    }

    override fun onBack() = game.showBase()

    fun centerOnBase() {
        val b = game.client.state.player?.base ?: return
        focus(b.x, b.y)
    }

    fun focus(x: Int, y: Int) {
        camera.position.set(Iso.screenX(x + 0.5f, y + 0.5f), Iso.screenY(x + 0.5f, y + 0.5f), 0f)
        clampCamera()
    }

    override fun prepareWorld() {
        val s = game.client.state
        s.rules?.let { renderer.prepare(batch, camera, s, it, game.client.api.serverTime.now(), time, night()) }
    }

    override fun renderWorld() {
        val s = game.client.state
        val rules = s.rules ?: return
        renderer.render(batch, camera, s, rules, game.client.api.serverTime.now(), time, selected, lively = game.settings.saver.not(), dead = game.settings.dead)
    }

    override fun onTap(sx: Float, sy: Float) {
        val s = game.client.state
        val (x, y) = renderer.tapped(sx, sy, s)
        val map = s.map
        if (x !in 0 until map.width || y !in 0 until map.height) return
        selected = x to y
        TileInfoDialog(game, x, y).apply { onClosed = { selected = null } }.show(stage)
    }

    /** Also called for the hidden screen, its light stays on the graphics card otherwise. */
    fun releaseLight() = renderer.pause()

    override fun clampCamera() {
        val m = game.client.state.map
        val minX = Iso.screenX(0f, m.height.toFloat())
        val maxX = Iso.screenX(m.width.toFloat(), 0f)
        val minY = Iso.screenY(m.width.toFloat(), m.height.toFloat())
        val maxY = Iso.screenY(0f, 0f)
        camera.position.x = camera.position.x.coerceIn(minX, maxX)
        camera.position.y = camera.position.y.coerceIn(minY, maxY)
    }

    override fun dispose() {
        super.dispose()
        renderer.dispose()
    }
}
