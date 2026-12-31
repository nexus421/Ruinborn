package bayern.kickner.ruinborn.client.screen

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.UpdateDialog
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.SafeArea
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.InputProcessor
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.utils.viewport.ExtendViewport
import ktx.app.KtxScreen

/** Virtual resolution in portrait mode (concept section 12). */
const val VIRTUAL_W = 720f
const val VIRTUAL_H = 1280f

/** Screen with a scene2d stage for UI and dialogs. */
abstract class UiScreen(val game: RuinbornGame) : KtxScreen {
    val stage = Stage(ExtendViewport(VIRTUAL_W, VIRTUAL_H))
    protected val input = InputMultiplexer(object : com.badlogic.gdx.InputAdapter() {
        // Back key (Android) or Esc: close the topmost dialog, otherwise [onBack].
        override fun keyDown(keycode: Int): Boolean {
            if (keycode != com.badlogic.gdx.Input.Keys.BACK && keycode != com.badlogic.gdx.Input.Keys.ESCAPE) return false
            back()
            return true
        }
    }, stage)

    /** What the back key does. */
    fun back() {
        game.openDialogs.lastOrNull { it.stage == stage }?.back() ?: onBack()
    }

    init {
        // Every tap says that somebody is there, whatever it hits (E-160). It takes nothing away from what lies below the finger.
        stage.addCaptureListener(object : InputListener() {
            override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
                game.client.playerIsHere()
                return false
            }
        })
    }

    /** Back without an open dialog. Default: do nothing (the app is not closed). */
    open fun onBack() {}

    fun toast(text: String, color: Color = Palette.text) = game.ui.toast(stage, text, color)

    protected fun addInput(p: InputProcessor) = input.addProcessor(p)

    override fun show() {
        Gdx.input.inputProcessor = input
        Gdx.input.setCatchKey(com.badlogic.gdx.Input.Keys.BACK, true)
    }

    override fun hide() {
        game.openDialogs.toList().forEach { it.close() }
        // Otherwise the on-screen keyboard (Android) would stay open over the next screen.
        stage.keyboardFocus = null
        Gdx.input.setOnscreenKeyboardVisible(false)
    }

    override fun resize(width: Int, height: Int) {
        stage.viewport.update(width, height, true)
        game.openDialogs.toList().filter { it.stage == stage }.forEach { it.layoutIn(stage) }
    }

    private var safeArea: SafeArea? = null

    /** Keeps bars and forms away from cutouts and rounded corners. Called before the first frame and on every change. */
    protected open fun onSafeArea(safe: SafeArea) {}

    protected fun updateSafeArea() {
        val safe = game.safeArea(stage)
        if (safe == safeArea) return
        safeArea = safe
        onSafeArea(safe)
        game.openDialogs.toList().filter { it.stage == stage }.forEach { it.layoutIn(stage) }
    }

    protected fun drawStage(delta: Float) {
        updateSafeArea()
        // On every screen: with a stored session the login screen never shows.
        if (UpdateDialog.needed(game.client.state) && stage.actors.none { it is UpdateDialog }) UpdateDialog(game).show(stage)
        stage.act(delta)
        stage.viewport.apply()
        stage.draw()
    }

    override fun dispose() {
        stage.dispose()
    }
}
