package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.ApiClient
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.ui.DialogSpace
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.TAP
import bayern.kickner.ruinborn.client.ui.Ui
import bayern.kickner.ruinborn.client.ui.live
import bayern.kickner.ruinborn.client.ui.tr
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.utils.Align
import ktx.actors.onClick

/**
 * Base of all dialogs: a sheet that slides in from the bottom, with title, close button and scrollable content (concept
 * section 12). Tapping beside it, the button and Back close it. [build] fills the content. On state changes the screen calls [onState].
 */
abstract class GameDialog(val game: RuinbornGame, title: String) : Window(title, game.ui.skin) {
    val ui: Ui get() = game.ui
    protected val content = Table().top().pad(0f, 2f, 0f, 4f)
    private val scroll = ScrollPane(content, ui.skin).apply {
        setScrollingDisabled(true, false)
        setOverscroll(false, true)
    }

    /** Stays visible above the scrolling part, for choices that everything below depends on. */
    protected val head = Table()

    /** Stays visible below the scrolling part, for the most important button. */
    protected val footer = Table()
    private val pill = Container<Actor>()
    private val question = Container<Actor>()
    private var lastState: GameState? = null

    /** Rebuild the dialog when the state changes (default: yes). */
    open val rebuildOnState: Boolean = true

    /** A small window in the middle instead of a sheet: questions and messages. */
    open val popup: Boolean = false

    /** Can the player close it without choosing anything? */
    open val closable: Boolean = true

    /** 1 = still below the screen, 0 = in place. */
    private var slide = 1f
    private var restY = 0f
    private var refreshLater = false

    init {
        isModal = true
        isMovable = false
        titleLabel.setAlignment(Align.left)
        titleLabel.setEllipsis(true)
        titleTable.clearChildren()
        titleTable.add(titleLabel).minWidth(0f).left()
        titleTable.add(pill).left().padLeft(16f)
        titleTable.add(question).left().padLeft(8f)
        titleTable.add().expandX()
        add(head).growX().minWidth(0f).row()
        add(scroll).grow().row()
        // A row that wants more than there is must not widen the dialog, otherwise both of its sides leave the display (E-79).
        add(footer).growX().minWidth(0f)
        addListener(object : InputListener() {
            private var startedOutside = false
            private var typing = false

            override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
                startedOutside = pointer == 0 && outside(x, y)
                typing = stage?.keyboardFocus is TextField && game.keyboardHeight > 0
                return true
            }

            override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
                if (startedOutside.not() || outside(x, y).not()) return
                startedOutside = false
                // While typing, the first tap only puts the keyboard away. Nobody loses a half written text that way.
                if (typing) hideKeyboard() else if (closable) close()
            }

            private fun outside(x: Float, y: Float) = x < 0 || y < 0 || x > width || y > height
        })
    }

    val state: GameState get() = game.client.state

    /** Builds the content from the current state. */
    abstract fun build()

    private var builtWithoutPlayer = false

    /** Small label beside the title, e.g. the level. */
    protected fun pill(text: String?) {
        pill.actor = text?.let { ui.pill(it) }
        pill.invalidateHierarchy()
    }

    /** A „?“ beside the title that opens this [article] of the help (E-170), `null` for none. */
    protected fun help(article: HelpArticle?) {
        question.actor = article?.let { a -> ui.button("?", "round") { GuideDialog(game, article = a).show(stage) }.apply { pad(0f, 0f, 6f, 0f) } }
        question.size(if (article == null) 0f else TAP)
        question.invalidateHierarchy()
    }

    /** The same for a text that changes on its own, e.g. a countdown. */
    protected fun livePill(text: () -> String?) {
        pill(text())
        pill.actor?.let { shown -> shown.live { text()?.let { t -> ((shown as Container<*>).actor as Label).setText(t) } } }
    }

    /** A text field and the text it had before the player typed. */
    private class Kept(val field: TextField, var original: String)

    private val fields = HashMap<String, Kept>()

    /**
     * A text field for dialogs that rebuild with the game state. [key] always gets the same field, so nothing typed is lost over a rebuild.
     * As long as the player has not changed it, it follows [text].
     */
    protected fun field(key: String, hint: String, text: String = "", max: Int = 0): TextField {
        val kept = fields.getOrPut(key) { Kept(ui.field(hint, text, max), text) }
        val untouched = kept.field.text == kept.original
        if (untouched && kept.field.text != text) kept.field.text = text
        if (kept.field.text == text) kept.original = text
        return kept.field
    }

    fun refresh() {
        builtWithoutPlayer = state.player == null
        refreshLater = false
        val y = scroll.scrollY
        val typingIn = (stage?.keyboardFocus as? TextField)?.takeIf { it.isDescendantOf(content) }
        head.clearChildren()
        head.defaults().growX().minWidth(0f).padBottom(12f)
        content.clearChildren()
        content.defaults().growX().minWidth(0f).padBottom(14f)
        footer.clearChildren()
        footer.defaults().growX().minWidth(0f).padTop(12f)
        build()
        // Removing a field takes the focus from it. If it is back, the player goes on typing.
        if (typingIn != null && typingIn.isDescendantOf(content)) stage?.keyboardFocus = typingIn
        head.invalidateHierarchy()
        footer.invalidateHierarchy()
        content.invalidateHierarchy()
        stage?.let { layoutIn(it) }
        scroll.layout()
        scroll.scrollY = y
        scroll.updateVisualScroll()
    }

    open fun onState(s: GameState) {
        // If the dialog was built before the first game state arrived, do it once now.
        val firstData = builtWithoutPlayer && s.player != null
        if ((rebuildOnState || firstData) && s != lastState) {
            lastState = s
            // Never replace a slider or button while a finger is on it.
            if (Gdx.input.isTouched) refreshLater = true else refresh()
        }
    }

    override fun act(delta: Float) {
        super.act(delta)
        if (refreshLater && Gdx.input.isTouched.not()) refresh()
        if (slide > 0f) {
            slide = (slide - delta / SLIDE_SEC).coerceAtLeast(0f)
            place()
        }
    }

    private fun place() {
        y = if (popup) restY else restY - slide * slide * height
        color.a = if (popup) 1f - slide else 1f
    }

    /**
     * Shows the dialog. [stage] may be `null` (e.g. the stage of a dialog that has been closed in the meantime when
     * a response arrives late). In that case nothing happens instead of crashing the app.
     */
    fun show(stage: Stage?): GameDialog {
        if (stage == null) return this
        lastState = state
        if (closable && popup.not()) {
            titleTable.add(ui.button("×", "round") { close() }.apply { pad(0f, 0f, 6f, 0f) }).size(TAP)
        }
        refresh()
        stage.addActor(this)
        layoutIn(stage)
        // Otherwise the on-screen keyboard of a text field behind the dialog would stay open and cover it.
        Gdx.input.setOnscreenKeyboardVisible(false)
        stage.keyboardFocus = this
        game.openDialogs += this
        return this
    }

    /**
     * Fixed width, height based on content. The content height is only known once wrapping texts know their width, so lay out
     * with maximum height first, then measure.
     */
    fun layoutIn(stage: Stage) {
        val space = DialogSpace.of(stage.height, game.keyboardTop(stage), game.safeArea(stage))
        val hasTitle = titleLabel.text.isNotEmpty()
        val top = if (popup) (if (hasTitle) 92f else 30f) else 116f
        if (popup) pad(top, 34f, 30f, 34f) else pad(top, 30f, space.padBottom, 30f)
        setSize(if (popup) minOf(stage.width - 48f, POPUP_WIDTH) else minOf(stage.width, SHEET_WIDTH), space.maxHeight)
        validate()
        content.width = scroll.width
        content.invalidate()
        content.validate()
        height = (head.prefHeight + content.prefHeight + footer.prefHeight + padTop + padBottom).coerceIn(DialogSpace.MIN_HEIGHT.coerceAtMost(space.maxHeight), space.maxHeight)
        restY = if (popup) space.bottom + (space.maxHeight - height) / 2 else space.bottom
        x = (stage.width - width) / 2
        place()
        invalidateHierarchy()
        validate()
    }

    override fun drawBackground(batch: Batch, parentAlpha: Float, x: Float, y: Float) {
        val a = color.a * parentAlpha
        batch.setColor(1f, 1f, 1f, a)
        if (popup) frame().draw(batch, x, y, width, height)
        else {
            // The part below reaches the edge of the display when the sheet is still moving.
            ui.theme.sheetBackground.draw(batch, x, y - 60f, width, height + 60f)
            batch.setColor(Palette.line.r, Palette.line.g, Palette.line.b, a)
            ui.theme.track.draw(batch, x + width / 2 - 40f, y + height - 20f, 80f, 8f)
        }
        batch.setColor(1f, 1f, 1f, 1f)
        super.drawBackground(batch, parentAlpha, x, y)
    }

    /** Background of a pop-up. */
    protected open fun frame() = ui.theme.popup

    /** The back key while this dialog is in front. */
    open fun back() {
        if (closable) close()
    }

    /** Moves the dialog above the on-screen keyboard and keeps the field being typed in visible. */
    fun onKeyboardHeight() {
        val st = stage ?: return
        layoutIn(st)
        val field = st.keyboardFocus?.takeIf { it.isDescendantOf(content) } ?: return
        val pos = field.localToActorCoordinates(content, Vector2())
        scroll.scrollTo(pos.x, pos.y, field.width, field.height)
        scroll.updateVisualScroll()
    }

    /** Called after closing (e.g. to clear a selection on the map). */
    var onClosed: () -> Unit = {}

    private fun hideKeyboard() {
        stage?.keyboardFocus = this
        Gdx.input.setOnscreenKeyboardVisible(false)
    }

    open fun close() {
        game.openDialogs -= this
        // If the input focus was in this dialog (e.g. chat), close the on-screen keyboard as well.
        val focus = stage?.keyboardFocus
        if (focus != null && focus.isDescendantOf(this)) {
            stage.keyboardFocus = null
            Gdx.input.setOnscreenKeyboardVisible(false)
        }
        remove()
        onClosed()
    }

    /** Closes this dialog and opens [next] in its place. With [atOnce] it does not slide in, for the other half of the same window. */
    protected fun replaceBy(next: GameDialog, atOnce: Boolean = false) {
        val s = stage
        close()
        if (atOnce) next.showAtOnce(s) else next.show(s)
    }

    /** Like [show], but it is in its place right away. */
    fun showAtOnce(stage: Stage?): GameDialog {
        slide = 0f
        return show(stage)
    }

    /** Shorthand for headings inside the dialog. */
    protected fun section(text: String) {
        content.add(ui.label(text, "accent", wrap = true)).padTop(14f).row()
    }

    /** What [fetch] is loading or could not load, so that a rebuild does not ask again. */
    private val asked = HashSet<Any>()
    private var problem: String? = null

    /**
     * Loads something this dialog shows. A lost connection only delays it: as long as the dialog is open, it keeps trying (E-76).
     * With a [key] the same thing is only requested once at a time, and an error of the server replaces the text of [waiting].
     */
    protected fun <T> fetch(call: suspend ApiClient.() -> ApiResult<T>, key: Any? = null, onDone: (T) -> Unit) {
        if (key != null && asked.add(key).not()) return
        game.client.loadUntilAnswered({ stage != null }, call) { r ->
            when (r) {
                is ApiResult.Ok -> {
                    key?.let(asked::remove)
                    problem = null
                    onDone(r.value)
                }
                is ApiResult.Fail -> if (key != null) {
                    problem = r.message
                    refresh()
                }
            }
        }
    }

    /** Stands in for contents that [fetch] is still loading. */
    protected fun waiting() = hint(problem ?: tr("common.loading"))

    protected fun hint(text: String) {
        content.add(ui.label(text, "muted", wrap = true)).row()
    }

    protected fun empty(text: String = tr("common.empty")) = hint(text)

    /** Shows the lower end of the content, e.g. the newest message. */
    protected fun scrollToEnd() {
        scroll.layout()
        scroll.scrollPercentY = 1f
    }

    private companion object {
        const val SLIDE_SEC = 0.16f
        const val SHEET_WIDTH = 860f
        const val POPUP_WIDTH = 660f
    }
}
