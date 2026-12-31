package bayern.kickner.ruinborn.client.screen

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.BuildDialog
import bayern.kickner.ruinborn.client.dialog.FindDialog
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.GateDialog
import bayern.kickner.ruinborn.client.dialog.SiegeEndDialog
import bayern.kickner.ruinborn.client.dialog.SiegePauseDialog
import bayern.kickner.ruinborn.client.dialog.SiegeSheet
import bayern.kickner.ruinborn.client.dialog.TowerDialog
import bayern.kickner.ruinborn.client.net.NETWORK_ERROR_TEXT
import bayern.kickner.ruinborn.client.siege.FieldView
import bayern.kickner.ruinborn.client.siege.SiegeEffects
import bayern.kickner.ruinborn.client.siege.SiegePainter
import bayern.kickner.ruinborn.client.siege.SiegePictures
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.siege.helpers
import bayern.kickner.ruinborn.client.siege.hint
import bayern.kickner.ruinborn.client.siege.iconName
import bayern.kickner.ruinborn.client.siege.mainFoe
import bayern.kickner.ruinborn.client.siege.title
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.SafeArea
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.isRunning
import bayern.kickner.ruinborn.client.ui.onBase
import bayern.kickner.ruinborn.client.ui.text
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.siege.FIELD_H
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegePlot
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.TICKS
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import ktx.actors.onClick
import ktx.app.clearScreen
import ktx.async.MainDispatcher
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The field of the minigame "Zombie-Säuberung" (E-151). It shows and moves a [SiegeSession], the rules are in there. Its pictures are only in memory while
 * somebody plays (E-153).
 */
class SiegeScreen(game: RuinbornGame) : UiScreen(game) {
    /** Begins with the next [show]. */
    var next: SiegeSession? = null

    /** Everything that is only there while somebody plays. */
    private inner class Play(val session: SiegeSession) {
        val run: SiegeRun = session.run
        val pictures = SiegePictures(game.assets)
        val effects = SiegeEffects(game.settings)
        val painter = SiegePainter(pictures, effects, game.settings)
        var announced = run.wave
        var ended = false

        /** Seconds the landscape is on its way. */
        var waited = 0f
        val isReady: Boolean get() = pictures.ground != null || waited > LONGEST_WAIT_SEC

        init {
            run.listener = effects
        }
    }

    private var play: Play? = null
    val isLoaded: Boolean get() = play != null
    private val batch = SpriteBatch()
    private val camera = OrthographicCamera()

    /** The field stands still without a window in front of it, one can build in peace. */
    private var still = false

    /** The next tap throws a grenade. */
    private var aiming = false

    /** So far the field is moved up, because a window covers what it is about. */
    private var lift = 0f

    // ---------------------------------------------------------------- Bars

    private val ui get() = game.ui
    private val root = Table().apply { setFillParent(true) }
    private val top = Table()
    private val bottom = Table()
    private val notes = Table()

    private val wave = ui.label("", "title")
    private val lives = ui.label("", "title", align = Align.center)
    private val scrap = ui.label("", "title", align = Align.right)

    private val attack = ui.label("", "small", wrap = true)
    private val attackRow = Table().apply {
        background = ui.theme.bannerRed
        pad(12f, 20f, 14f, 20f)
        add(attack).growX()
        touchable = Touchable.enabled
        onClick { leave() }
    }
    private val time = ui.label("", "small", wrap = true)
    private val timeRow = Table().apply {
        background = ui.theme.bannerYellow
        pad(8f, 20f, 10f, 20f)
        add(time).growX()
    }
    private val bossName = ui.label("", "bold")
    private var bossLife = 0f
    private val bossRow = Table().apply {
        background = ui.theme.bar
        pad(8f, 18f, 12f, 18f)
        add(bossName).left().padRight(16f)
        add(ui.bar({ bossLife }, Palette.barBad)).growX()
    }

    private val callIcon = Image().apply { setScaling(Scaling.fit) }
    private val callTitle = ui.line("", "bold")
    private val callText = ui.label("", "muted", wrap = true).apply { setFontScale(Assets.FONT_SCALE * 0.86f) }
    private var callTime = 0f
    private lateinit var callBar: com.badlogic.gdx.scenes.scene2d.Actor
    private val call = bigButton { if (play?.session?.act(SiegeMove.Call) == true) goOn() }
    private val grenadeTitle = ui.label("", "bold", align = Align.center)
    private val grenadeText = ui.label("", "muted", align = Align.center)
    private val grenade = bigButton { aim(aiming.not()) }.apply { twoLines(grenadeTitle, grenadeText) }
    private val speedTitle = ui.label("", "bold", align = Align.center)
    private val speed = bigButton { play?.session?.let { s -> s.speed = if (s.speed >= s.run.b.maxSpeed) 1 else s.speed + 1 } }.apply { twoLines(speedTitle, ui.label(tr("siege.speed.text"), "muted", align = Align.center)) }
    private val pauseTitle = ui.label("", "bold", align = Align.center)
    private val pause = bigButton { if (still) goOn() else openPause() }.apply { twoLines(PauseSign(), pauseTitle) }

    private val normalLook = Button.ButtonStyle(ui.theme.card, ui.theme.cardDown, null)
    private val brightLook = Button.ButtonStyle(ui.theme.buttonUp, ui.theme.buttonDown, null)

    /** Name of a wave, what it is like, and what helps against it. */
    private val news = Table().apply {
        setFillParent(true)
        touchable = Touchable.disabled
    }

    init {
        top.background = ui.theme.tinted(Palette.panel)
        listOf("siege.wave" to wave, "siege.lives" to lives, "siege.scrap" to scrap).forEach { (key, value) ->
            val align = value.labelAlign
            val col = Table()
            col.add(ui.label(tr(key), "muted", align = align)).growX().row()
            col.add(value).growX().padTop(-4f)
            top.add(col).growX().uniformX()
        }
        bottom.background = ui.theme.tinted(Palette.panel)
        val texts = Table()
        val line = Table()
        line.add(callIcon).size(46f).padRight(8f)
        line.add(callTitle).minWidth(0f).growX()
        texts.add(line).growX().row()
        texts.add(callText).growX().height(78f).row()
        texts.add().growY()
        call.add(Stack(texts, Table().apply {
            bottom()
            callBar = add(ui.bar({ callTime }, Palette.accent, 6f)).growX().actor
        })).grow()
        call.pad(6f, 14f, 8f, 10f)
        callText.setAlignment(Align.topLeft)
        bottom.defaults().height(BUTTON_HEIGHT)
        // A button never gets narrower than its texts by itself.
        bottom.add(call).minWidth(0f).growX().padRight(10f)
        bottom.add(grenade).width(146f).padRight(10f)
        bottom.add(speed).width(88f).padRight(10f)
        bottom.add(pause).width(108f)
        notes.defaults().growX().padTop(8f)
        root.add(top).growX().row()
        root.add(notes).growX().pad(0f, 10f, 0f, 10f).row()
        root.add().expand().row()
        root.add(bottom).growX()
        stage.addActor(news)
        stage.addActor(root)
        addInput(object : InputAdapter() {
            override fun touchDown(x: Int, y: Int, pointer: Int, button: Int): Boolean {
                if (pointer != 0) return false
                val p = stage.screenToStageCoordinates(Vector2(x.toFloat(), y.toFloat()))
                onTap(p.x, p.y)
                return true
            }
        })
    }

    private fun bigButton(onTap: () -> Unit) = Button(ui.skin).apply {
        pad(6f, 6f, 8f, 6f)
        onClick { if (isDisabled.not()) onTap() }
    }

    private fun Button.twoLines(first: com.badlogic.gdx.scenes.scene2d.Actor, second: com.badlogic.gdx.scenes.scene2d.Actor) {
        add(first).row()
        add(second).padTop(2f)
    }

    /** Two bars, the fonts have no such sign. */
    private inner class PauseSign : Widget() {
        override fun getPrefWidth() = 26f
        override fun getPrefHeight() = 30f
        override fun draw(batch: Batch, parentAlpha: Float) {
            if (still) {
                batch.setColor(Palette.onAccent.r, Palette.onAccent.g, Palette.onAccent.b, parentAlpha)
                // A triangle out of thin columns.
                for (i in 0 until 13) (30f * (1 - i / 13f)).let { h -> batch.draw(ui.theme.white, x + i * 2f + 1f, y + (30f - h) / 2, 2.2f, h) }
            } else {
                batch.setColor(Palette.text.r, Palette.text.g, Palette.text.b, parentAlpha)
                batch.draw(ui.theme.white, x + 1f, y, 9f, 30f)
                batch.draw(ui.theme.white, x + 16f, y, 9f, 30f)
            }
            batch.setColor(1f, 1f, 1f, 1f)
        }
    }

    // ---------------------------------------------------------------- Coming and going

    override fun show() {
        super.show()
        val session = next ?: return
        next = null
        val p = Play(session)
        play = p
        still = false
        aiming = false
        lift = 0f
        room = null
        news.clearChildren()
        game.siegeDesk?.reporter?.session = session
        // Whoever comes back to a running wave first gets his bearings.
        if (p.run.wave > 0 && p.run.offer == null && session.isOver.not()) openPause()
    }

    override fun hide() {
        super.hide()
        play?.let {
            it.session.leave()
            it.run.listener = null
            it.pictures.dispose()
        }
        play = null
        game.siegeDesk?.reporter?.session = null
    }

    /** The app is no longer visible. */
    override fun pause() {
        super.pause()
        val p = play ?: return
        p.session.leave()
        aim(false)
        if (p.session.isOver.not() && p.run.offer == null && isHalted().not()) openPause()
    }

    private fun leave() {
        play?.session?.leave()
        game.showBase()
    }

    override fun onBack() {
        if (aiming) aim(false) else openPause()
    }

    private fun openPause() {
        val p = play ?: return
        if (p.session.isOver || game.openDialogs.any { it is SiegePauseDialog }) return
        sheet()?.close()
        still = false
        aim(false)
        SiegePauseDialog(game, p.session, onStill = { still = true }, onLeave = ::leave).show(stage)
    }

    private fun goOn() {
        still = false
        sheet()?.close()
    }

    private fun sheet(): SiegeSheet? = game.openDialogs.filterIsInstance<SiegeSheet>().lastOrNull()

    /** Every window in front of the field stops it, except those that belong to it. */
    private fun isHalted() = still || game.openDialogs.any { it.stage == stage && it !is SiegeSheet }

    // ---------------------------------------------------------------- Field

    /** Room between the bars, and the size of the display it is for. */
    private var room: FieldView? = null

    private fun fieldFor(p: Play): FieldView {
        root.validate()
        val from = bottom.height
        val height = stage.height - top.height - from
        room?.let { if (it.bottom == from && it.height == height && it.width == stage.width) return it }
        val view = FieldView(0f, from, stage.width, height)
        room = view
        p.painter.view = view
        p.pictures.paintGround(game.io, MainDispatcher, p.run.map, p.run.config.seed, p.run.config.hq, view.pixels(Gdx.graphics.backBufferWidth / stage.width))
        return view
    }

    /** Where a place of the field is on the stage right now. */
    fun placeOf(tx: Float, ty: Float): Vector2 = room.let { v -> Vector2(checkNotNull(v).x(tx), v.y(ty) + lift) }

    /** What a window is about has to stay visible above it. */
    private fun moveField(view: FieldView, delta: Float) {
        val s = sheet()
        val row = s?.let { it.selection?.plot?.y?.toFloat() ?: (FIELD_H - 0.5f) }
        val goal = if (row == null) 0f else (s.height + view.tile * 0.9f - view.y(row)).coerceAtLeast(0f)
        lift += (goal - lift) * min(1f, delta * 12f)
        if (kotlin.math.abs(goal - lift) < 0.5f) lift = goal
    }

    fun onTap(x: Float, y: Float) {
        val p = play ?: return
        val view = room ?: return
        if (p.session.isOver || p.run.offer != null || y < view.bottom || y > view.bottom + view.height) return
        val fy = y - lift
        if (aiming) {
            val move = SiegeMove.Grenade((view.tileX(x) * 100).roundToInt(), (view.tileY(fy).coerceAtMost(FIELD_H - 0.8f) * 100).roundToInt())
            if (p.session.act(move)) aim(false)
            return
        }
        val plot = p.painter.plotAt(p.run, x, fy)
        when {
            plot != null -> open(sheetFor(p, plot))
            p.painter.isWall(fy) -> open(GateDialog(game, p.session))
            else -> sheet()?.close()
        }
    }

    private fun sheetFor(p: Play, plot: SiegePlot): GameDialog =
        if (plot.tower == null) BuildDialog(game, p.session, plot) { p.effects.onWork(it, false) } else TowerDialog(game, p.session, plot) { p.effects.onWork(it, true) }

    /** A window that is open already is replaced without sliding in again. */
    private fun open(d: GameDialog) {
        val old = sheet()
        old?.close()
        if (old == null) d.show(stage) else d.showAtOnce(stage)
    }

    private fun aim(on: Boolean) {
        if (on && play?.run?.grenadeReady != true) return
        aiming = on
        if (on) sheet()?.close()
    }

    // ---------------------------------------------------------------- Every picture

    override fun render(delta: Float) {
        clearScreen(0.082f, 0.09f, 0.106f)
        // First the bars get their size, the landscape is painted for what they leave free.
        updateSafeArea()
        play?.let { step(it, delta) }
        drawStage(delta)
    }

    private fun step(p: Play, delta: Float) {
        val view = fieldFor(p)
        val s = p.session
        p.waited += delta
        s.paused = isHalted() || p.isReady.not()
        s.update(delta)
        if (still || s.paused.not()) p.effects.update(delta)
        game.siegeDesk?.reporter?.act(delta)
        react(p)
        moveField(view, delta)
        if (p.isReady) {
            stage.viewport.apply()
            camera.setToOrtho(false, stage.width, stage.height)
            camera.position.add(-p.effects.shakeX(), -lift - p.effects.shakeY(), 0f)
            camera.update()
            batch.projectionMatrix = camera.combined
            batch.begin()
            p.painter.draw(batch, p.run, s.between, if (s.paused && still.not()) 0f else delta, sheet()?.selection)
            batch.end()
        }
        bars(p)
    }

    /** New waves, finds and the end open their windows. */
    private fun react(p: Play) {
        if (p.run.wave != p.announced) {
            p.announced = p.run.wave
            announce(p.run)
        }
        if (p.session.mode == SiegeMode.ALARM && p.session.isOver.not()) {
            // The horde is through, or somebody has won on another device.
            val alarm = game.client.state.player?.siege?.alarm
            if (alarm?.outcome != null && alarm.seed == p.run.config.seed) p.session.close(tr("alarm.over"))
        }
        if (p.session.isOver) {
            if (p.ended.not()) {
                p.ended = true
                game.openDialogs.filter { it.stage == stage }.forEach { it.close() }
                aim(false)
                SiegeEndDialog(game, p.session, onAgain = { onFail -> again(p, onFail) }, onLeave = ::leave).show(stage)
            }
            return
        }
        if (p.run.offer != null && game.openDialogs.none { it is FindDialog || it is SiegePauseDialog }) {
            sheet()?.close()
            aim(false)
            FindDialog(game, p.session, onPause = ::openPause).show(stage)
        }
    }

    /** The next run begins like this one did. */
    private fun again(p: Play, onFail: () -> Unit) {
        val isWanted = { play === p }
        val failed = { reason: String? ->
            onFail()
            if (isWanted()) toast(reason ?: if (p.session.isReported) NETWORK_ERROR_TEXT else tr("siege.settle.failed"), Palette.bad) }
        if (p.session.mode == SiegeMode.ALARM) game.beginAttempt(isWanted, failed) { onFail() } else game.beginSiege(p.run.config.start > 0, isWanted, failed)
    }

    private fun announce(run: SiegeRun) {
        val info = run.waveInfo(run.wave)
        news.clearChildren()
        news.clearActions()
        val help = info.helpers(run)
        val lines = listOfNotNull(
            ui.label(tr("siege.announce", run.wave, info.title()), "title", wrap = true, align = Align.center),
            ui.label(info.hint(run.b), "default", wrap = true, align = Align.center),
            if (help.isEmpty()) null else ui.label(tr("siege.announce.helps", help.joinToString(", ") { it.label() }), "default", wrap = true, align = Align.center).apply { color = Palette.gold },
        )
        val box = Table()
        box.background = ui.theme.bar
        box.pad(14f, 24f, 18f, 24f)
        lines.forEach { box.add(it).growX().row() }
        news.add(box).width(min(stage.width - 60f, 620f)).padBottom(stage.height * 0.16f)
        news.color.a = 0f
        news.addAction(Actions.sequence(Actions.fadeIn(0.2f), Actions.delay(2.6f), Actions.fadeOut(0.5f), Actions.run { news.clearChildren() }))
    }

    private fun bars(p: Play) {
        val run = p.run
        val shown = p.session.shownWave
        wave.setText(if (run.config.mode == SiegeMode.ALARM) tr("siege.waveOf", shown, run.b.alarm.waves) else shown.toString())
        lives.setText(run.lives.toString())
        lives.color = if (run.lives * 4 <= run.maxLives) Palette.bad else Palette.text
        scrap.setText(Fmt.num(floor(run.scrap).toLong()))
        scrap.color = Palette.gold
        callBar(run)
        grenadeTitle.setText(tr(if (aiming) "siege.grenade.aim" else "siege.grenade"))
        grenadeText.setText(if (run.grenades > 0) tr("siege.grenade.left", run.grenades) else tr("siege.grenade.none"))
        enable(grenade, aiming || run.grenadeReady)
        look(grenade, aiming, grenadeTitle, grenadeText)
        speedTitle.setText(tr("siege.speed", p.session.speed))
        pauseTitle.setText(tr(if (still) "siege.pause.go" else "siege.pause"))
        look(pause, still, pauseTitle, null)
        noteBars(p)
    }

    private fun callBar(run: SiegeRun) {
        val w = run.nextWave
        val info = if (run.isLastWave.not() && run.knows(w)) run.waveInfo(w) else null
        val left = run.stepsToNext
        val first = run.wave == 0 && left == null
        callTime = 0f
        val (title, text) = when {
            run.isLastWave -> tr("siege.next.last") to tr("siege.next.last.text")
            info == null -> tr("siege.next.unknown") to tr("siege.next.clear.text")
            first -> tr("siege.next.first", w) to tr("siege.next.first.text")
            run.waiting || run.offer != null -> tr("siege.next.clear") to tr("siege.next.clear.text")
            run.spawning -> info.title() to tr("siege.next.after", info.hint(run.b))
            else -> {
                callTime = (left ?: 0) / (run.b.waveGapSec * TICKS).toFloat()
                tr("siege.next.call", run.callBonus) to info.title() + ": " + info.hint(run.b)
            }
        }
        callBar.isVisible = callTime > 0f
        callTitle.setText(title)
        callText.setText(text)
        val icon = info?.let { it.mainFoe(run.b).iconName(it.boss) }
        if (icon != callIcon.userObject) {
            callIcon.userObject = icon
            callIcon.drawable = icon?.let { TextureRegionDrawable(game.assets.siegeIcon(it)) }
        }
        enable(call, run.canCall)
        look(call, first && run.canCall, callTitle, callText)
    }

    private fun enable(b: Button, on: Boolean) {
        b.isDisabled = on.not()
        b.color.a = if (on) 1f else 0.55f
    }

    private fun look(b: Button, bright: Boolean, title: Label, text: Label?) {
        b.style = if (bright) brightLook else normalLook
        title.color = if (bright) Palette.onAccent else Palette.text
        text?.color = if (bright) Palette.onAccent else com.badlogic.gdx.graphics.Color.WHITE
    }

    /** An attack on the own base goes before the game, and what is left of a boss. */
    private fun noteBars(p: Play) {
        val now = game.client.api.serverTime.now()
        val threat = game.client.state.player?.incoming.orEmpty().filter { it.onBase }.minByOrNull { it.arriveAt }
        val bosses = p.run.zombies.filter { it.boss != null }
        // The time of the alarm only matters when it gets short.
        val alarm = game.client.state.player?.siege?.alarm?.takeIf { p.session.mode == SiegeMode.ALARM && it.isRunning && it.endsAt - now < MS_PER_HOUR }
        if (alarm != null) time.setText(alarm.text(alarm.endsAt - now))
        val rows = listOfNotNull(attackRow.takeIf { threat != null }, timeRow.takeIf { alarm != null }, bossRow.takeIf { bosses.isNotEmpty() })
        if (rows != notes.children.toList()) {
            notes.clearChildren()
            rows.forEach { notes.add(it).row() }
        }
        if (threat != null) attack.setText(tr(if (threat.launchAt != null) "hud.incomingWaiting" else "hud.incoming", threat.kind.label(), threat.attacker, Fmt.countdown(threat.arriveAt - now)))
        bosses.firstOrNull()?.let { z ->
            bossName.setText(z.boss!!.label() + if (bosses.size > 1) " (${bosses.size})" else "")
            bossLife = (z.hp / z.maxHp).toFloat()
        }
    }

    override fun onSafeArea(safe: SafeArea) {
        top.pad(safe.top + 10f, safe.side + 20f, 8f, safe.side + 20f)
        bottom.pad(10f, safe.side + 10f, safe.bottom + 12f, safe.side + 10f)
        root.invalidateHierarchy()
    }

    override fun dispose() {
        super.dispose()
        play?.pictures?.dispose()
        batch.dispose()
    }

    private companion object {
        const val BUTTON_HEIGHT = 146f

        /** Without its landscape the field is still playable. */
        const val LONGEST_WAIT_SEC = 5f
    }
}
