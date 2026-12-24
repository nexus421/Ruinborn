package bayern.kickner.ruinborn.client.screen

import bayern.kickner.ruinborn.client.BuildInfo
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.RulesDialog
import bayern.kickner.ruinborn.client.dialog.UpdateDialog
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.net.ServerAddress
import bayern.kickner.ruinborn.client.net.parseServerAddress
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.TileSprite
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.gfx.drawBuilding
import bayern.kickner.ruinborn.client.render.gfx.drawTile
import bayern.kickner.ruinborn.client.render.gfx.drawUnit
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.SafeArea
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.rules.Validation
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.viewport.ExtendViewport
import kotlinx.coroutines.launch
import ktx.actors.onChange
import ktx.actors.onClick
import ktx.app.clearScreen
import ktx.async.onRenderingThread

/** Log in or register. Version check on startup (concept section 12). */
class LoginScreen(game: RuinbornGame) : UiScreen(game) {
    private val batch = SpriteBatch()
    private val camera = OrthographicCamera()
    private val viewport = ExtendViewport(VIRTUAL_W, VIRTUAL_H, camera)
    private var time = 0f
    private var registerMode = false
    private val status = game.ui.label("", "small", wrap = true, align = Align.center)
    private val server = TextField("", game.ui.skin).apply { messageText = tr("login.server") }
    private val name = TextField("", game.ui.skin).apply { messageText = tr("login.username"); maxLength = Validation.USERNAME_MAX }
    private val password = TextField("", game.ui.skin).apply {
        messageText = tr("login.password"); isPasswordMode = true; setPasswordCharacter('•'); maxLength = Validation.PASSWORD_MAX
    }
    private val invite = TextField("", game.ui.skin).apply { messageText = tr("login.invite") }
    /** Registration needs the server rules accepted (E-43). */
    private val acceptRules = TextButton(tr("login.acceptRules"), game.ui.skin, "tab")
    private val readRules = TextButton(tr("login.readRules"), game.ui.skin, "secondary")
    private val root = Table()
    private val panel = game.ui.panel(26f)
    private val form = Table()
    private val submit = TextButton(tr("login.submit"), game.ui.skin)
    private var busy = false

    init {
        val ui = game.ui
        // Form at the top so the on-screen keyboard (Android) does not cover it. The scene sits below.
        root.apply { setFillParent(true); top().padTop(110f) }
        root.add(ui.label("RUINBORN", "title", align = Align.center).apply { setFontScale(1.8f) }).row()
        root.add(ui.label(tr("login.subtitle"), "muted", align = Align.center)).padBottom(60f).row()
        val tabs = Table()
        val loginTab = TextButton(tr("login.tab.login"), ui.skin, "tab")
        val registerTab = TextButton(tr("login.tab.register"), ui.skin, "tab")
        ButtonGroup(loginTab, registerTab).apply { setMaxCheckCount(1); setMinCheckCount(1) }
        // Launch option `--screen register` opens the register tab (visual checks).
        if (game.options.startScreen == "register") registerTab.isChecked = true else loginTab.isChecked = true
        loginTab.onChange { if (isChecked) setMode(false) }
        registerTab.onChange { if (isChecked) setMode(true) }
        tabs.add(loginTab).growX().height(64f).padRight(8f)
        tabs.add(registerTab).growX().height(64f)
        panel.add(tabs).growX().padBottom(20f).row()
        panel.add(form).growX().row()
        panel.add(submit).growX().height(80f).padTop(16f).row()
        panel.add(status).growX().padTop(12f).row()
        root.add(panel).width(620f).row()
        root.add(ui.label(tr("login.version", BuildInfo.VERSION_NAME), "muted")).padTop(30f).row()
        stage.addActor(root)
        submit.onClick { submit() }
        readRules.onClick {
            val url = parsedServer() ?: return@onClick
            useServer(url)
            status.color = Palette.muted
            status.setText(tr("login.working"))
            game.io.launch {
                val r = game.client.api.rules()
                onRenderingThread {
                    status.setText("")
                    val text = r.valueOrNull?.text
                    if (text == null) fail(tr("rules.unavailable")) else RulesDialog(game, text).show(stage)
                }
            }
        }
        password.setTextFieldListener { _, c -> if (c == '\r' || c == '\n') submit() }
        setMode(registerTab.isChecked)
        game.client.store.listen { s ->
            if (s.outdated && stage.actors.none { it is UpdateDialog }) UpdateDialog(game).show(stage)
        }
    }

    private fun setMode(register: Boolean) {
        registerMode = register
        form.clearChildren()
        form.defaults().growX().height(72f).padBottom(12f)
        form.add(server).row()
        form.add(name).row()
        form.add(password).row()
        if (register) {
            form.add(invite).row()
            val rulesRow = Table()
            rulesRow.add(acceptRules).growX().height(64f).padRight(8f)
            rulesRow.add(readRules).height(64f)
            form.add(rulesRow).row()
        }
        submit.setText(if (register) tr("login.register") else tr("login.submit"))
        status.setText("")
    }

    private fun submit() {
        if (busy) return
        val url = parsedServer() ?: return
        val n = name.text.trim()
        val pw = password.text
        (Validation.username(n) ?: Validation.password(pw))?.let { return fail(it) }
        if (registerMode && acceptRules.isChecked.not()) return fail(tr("login.rulesNeeded"))
        useServer(url)
        busy = true
        status.color = Palette.muted
        status.setText(tr("login.working"))
        game.io.launch {
            game.client.checkVersion()
            val r = if (registerMode) game.client.register(n, pw, invite.text.trim(), rulesAccepted = true) else game.client.login(n, pw)
            onRenderingThread {
                busy = false
                when (r) {
                    is ApiResult.Ok -> {
                        password.text = ""
                        status.setText("")
                        game.showBase()
                    }
                    is ApiResult.Fail -> {
                        status.color = Palette.bad
                        status.setText(r.message)
                    }
                }
            }
        }
    }

    /** The typed server address, normalized, or `null` after showing why it is not valid. */
    private fun parsedServer(): String? = when (val a = parseServerAddress(server.text)) {
        is ServerAddress.Ok -> a.url
        ServerAddress.Error.EMPTY -> null.also { fail(tr("login.server.empty")) }
        ServerAddress.Error.NOT_HTTPS -> null.also { fail(tr("login.server.https")) }
        ServerAddress.Error.INVALID -> null.also { fail(tr("login.server.invalid")) }
    }

    /** The token belongs to one server: switching drops it before any request (E-29). */
    private fun useServer(url: String) {
        server.text = url
        game.selection.select(url)
        game.client.useServer(url)
    }

    private fun fail(text: String) {
        status.setText(text)
        status.color = Palette.bad
    }

    override fun show() {
        super.show()
        if (server.text.isBlank()) server.text = game.serverPrefill
        // An empty server field stays unfocused, otherwise its hint (what to type) would be hidden.
        stage.keyboardFocus = if (server.text.isBlank()) null else name
        val auto = game.options.autoLogin
        if (auto != null && game.client.state.loggedIn.not()) {
            name.text = auto.first
            password.text = auto.second
            game.options.autoRegisterInvite?.let {
                invite.text = it
                registerMode = true
                useServer(parsedServer() ?: return)
                game.io.launch {
                    // Launch option for tests: registering this way means accepting the rules.
                    val r = game.client.register(auto.first, auto.second, it, rulesAccepted = true)
                    if (r is ApiResult.Fail) game.client.login(auto.first, auto.second)
                    onRenderingThread { if (game.client.state.loggedIn) game.showBase() }
                }
            } ?: submit()
        }
    }

    override fun render(delta: Float) {
        time += delta
        clearScreen(0.10f, 0.12f, 0.10f)
        viewport.apply()
        // Scene at the bottom (fixed distance to the bottom edge), below the form.
        camera.position.set(Iso.screenX(6f, 6f), Iso.screenY(6f, 6f) + viewport.worldHeight / 2f - 180f, 0f)
        camera.update()
        batch.projectionMatrix = camera.combined
        batch.begin()
        val sprites = game.assets.sprites
        for (ty in 0 until 12) for (tx in 0 until 12) {
            batch.drawTile(sprites, if ((tx + ty) % 7 == 0) TileSprite.DIRT else TileSprite.GRASS, tx, ty, Iso.variant(tx, ty, 3))
        }
        batch.drawBuilding(sprites, BuildingSprite.CONSTRUCTION_2X2, 2, 3, time)
        batch.drawBuilding(sprites, BuildingSprite.HQ, 5, 5, time)
        batch.drawBuilding(sprites, BuildingSprite.WALL, 8, 3, time)
        val p = (time * 0.15f) % 1f
        batch.drawUnit(sprites, UnitSprite.ZOMBIE, UnitAction.WALK, Dir.NW, 11f - p * 5f, 9.5f, time)
        batch.drawUnit(sprites, UnitSprite.BRUTE, UnitAction.WALK, Dir.NW, 11.6f - p * 5f, 10.4f, time)
        batch.drawUnit(sprites, UnitSprite.SOLDIER, UnitAction.ATTACK, Dir.SE, 4.5f, 9.8f, time)
        batch.drawUnit(sprites, UnitSprite.SHOOTER, UnitAction.ATTACK, Dir.SE, 3.8f, 10.6f, time)
        batch.end()
        // On small screens the on-screen keyboard would cover the lower fields and the button.
        val panelBottom = panel.localToStageCoordinates(Vector2()).y - root.y
        root.y = if (game.keyboardHeight > 0) (game.keyboardTop(stage) + 10f - panelBottom).coerceAtLeast(0f) else 0f
        drawStage(delta)
    }

    override fun onSafeArea(safe: SafeArea) {
        root.padTop(maxOf(110f, safe.top + 40f)).invalidate()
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
