package bayern.kickner.ruinborn.client.screen

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.HqGiftDialog
import bayern.kickner.ruinborn.client.ui.Hud
import bayern.kickner.ruinborn.client.ui.SafeArea
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.input.GestureDetector
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.ExtendViewport
import ktx.app.clearScreen
import java.time.LocalTime

/** Shared base of base view and map: world camera, gestures, HUD. */
abstract class WorldScreen(game: RuinbornGame, onMap: Boolean) : UiScreen(game) {
    protected val batch = SpriteBatch()
    val camera = OrthographicCamera()
    protected val viewport = ExtendViewport(VIRTUAL_W, VIRTUAL_H, camera)
    val hud = Hud(game, stage, onMap)
    protected var time = 0f
    abstract val minZoom: Float
    abstract val maxZoom: Float
    private val tmp = Vector3()
    private var shownGifts: List<Int> = emptyList()

    init {
        addInput(GestureDetector(object : GestureDetector.GestureAdapter() {
            override fun pan(x: Float, y: Float, deltaX: Float, deltaY: Float): Boolean {
                val f = viewport.worldWidth / Gdx.graphics.width * camera.zoom
                camera.translate(-deltaX * f, deltaY * f)
                clampCamera()
                return true
            }

            override fun tap(x: Float, y: Float, count: Int, button: Int): Boolean {
                tmp.set(x, y, 0f)
                viewport.unproject(tmp)
                onTap(tmp.x, tmp.y)
                return true
            }

            private var startZoom = 1f

            override fun touchDown(x: Float, y: Float, pointer: Int, button: Int): Boolean {
                startZoom = camera.zoom
                return false
            }

            override fun zoom(initialDistance: Float, distance: Float): Boolean {
                camera.zoom = (startZoom * initialDistance / distance).coerceIn(minZoom, maxZoom)
                clampCamera()
                return true
            }
        }))
        addInput(object : InputAdapter() {
            override fun scrolled(amountX: Float, amountY: Float): Boolean {
                camera.zoom = (camera.zoom * (1f + amountY * 0.12f)).coerceIn(minZoom, maxZoom)
                clampCamera()
                return true
            }
        })
    }

    /** Tap on the world (world/screen coordinates of the camera). */
    abstract fun onTap(sx: Float, sy: Float)

    /** Draws into other buffers (light) before the scene starts. The batch is not running yet. */
    abstract fun prepareWorld()

    abstract fun renderWorld()

    /** 0 = day, 1 = night, by the clock of this device or as set. */
    protected fun night(): Float {
        val t = LocalTime.now()
        return game.settings.night(t.hour + t.minute / 60f + t.second / 3600f)
    }

    open fun clampCamera() {}

    override fun onSafeArea(safe: SafeArea) = hud.setSafeArea(safe)

    override fun show() {
        super.show()
        hud.update(game.client.state)
    }

    override fun render(delta: Float) {
        time += delta
        camera.update()
        prepareWorld()
        clearScreen(0.082f, 0.09f, 0.106f)
        viewport.apply()
        batch.projectionMatrix = camera.combined
        batch.begin()
        renderWorld()
        batch.end()
        hud.act()
        showGifts()
        // What is left of a run that ended without a connection.
        game.siegeDesk?.reporter?.act(delta)
        drawStage(delta)
    }

    /** The gifts of a new HQ level announce themselves as soon as no other dialog is in the way (E-67). */
    private fun showGifts() {
        val levels = game.client.state.player?.newHqGifts.orEmpty()
        if (levels.isEmpty() || levels == shownGifts || game.client.state.rules == null || game.openDialogs.isNotEmpty()) return
        shownGifts = levels
        HqGiftDialog(game, levels).show(stage)
    }

    override fun resize(width: Int, height: Int) {
        super.resize(width, height)
        viewport.update(width, height)
    }

    override fun dispose() {
        super.dispose()
        batch.dispose()
    }
}
