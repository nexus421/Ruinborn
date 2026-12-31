package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.model.Resource
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Slider
import com.badlogic.gdx.scenes.scene2d.ui.Stack
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Scaling
import ktx.actors.onChange
import ktx.actors.onClick

/** Smallest height of everything that can be tapped, about 46 dp (concept section 12). */
const val TAP = 80f

/** A mark on a bar, e.g. the value of another troop type. */
class Mark(val at: Float, val color: Color)

/** Small building blocks for all screens and dialogs. */
class Ui(val assets: Assets) {
    val theme = assets.theme
    val skin = theme.skin

    fun label(text: String, style: String = "default", wrap: Boolean = false, align: Int = Align.left): Label =
        (if (wrap) WrapLabel(text, skin, style) else Label(text, skin, style)).apply {
            this.wrap = wrap
            setAlignment(align)
        }

    /** One line that ends with "..." when there is no room for it. */
    fun line(text: String, style: String = "default"): Label = object : Label(text, skin, style) {
        override fun getMinWidth() = 0f
    }.apply { setEllipsis(true) }

    fun button(text: String, style: String = "default", enabled: Boolean = true, onClick: () -> Unit): TextButton =
        object : TextButton(text, skin, style) {
            override fun getPrefHeight() = maxOf(super.getPrefHeight(), if (style == "link") 60f else TAP)
        }.apply {
            isDisabled = enabled.not()
            touchable = if (enabled) Touchable.enabled else Touchable.disabled
            pad(8f, 22f, 8f, 22f)
            onClick { if (isDisabled.not()) onClick() }
        }

    /** The most important button of a dialog: full width and higher. */
    fun mainButton(text: String, icon: IconSprite? = null, enabled: Boolean = true, onClick: () -> Unit): TextButton = button(text, enabled = enabled, onClick = onClick).apply {
        if (icon != null) {
            clearChildren()
            add(icon(icon, 48f)).size(48f).padRight(12f)
            add(label)
        }
        pad(14f, 22f, 14f, 22f)
    }

    fun field(hint: String, text: String = "", max: Int = 0, password: Boolean = false): TextField = object : TextField(text, skin) {
        override fun getPrefHeight() = TAP
    }.apply {
        messageText = hint
        if (max > 0) maxLength = max
        if (password) {
            isPasswordMode = true
            setPasswordCharacter('•')
        }
    }

    fun icon(i: IconSprite, size: Float = 48f): Image = Image(assets.icon(i)).apply {
        setScaling(Scaling.fit)
        setSize(size, size)
    }

    fun resourceIcon(r: Resource, size: Float = 44f) = icon(resourceSprite(r), size)

    /** Something from the map, as large as its place allows. */
    fun picture(def: SpriteDef): Image = Image(TextureRegionDrawable(assets.sprites.frame(def))).apply { setScaling(Scaling.fit) }

    fun badge(text: String): Actor = Container(label(text, "small", align = Align.center)).apply {
        background = theme.badge
        pad(0f, 9f, 2f, 9f)
        // Smaller than its two corners the shape would fall apart.
        minSize(42f)
    }

    /** Icon button with a label below and an optional counter (bottom bar). */
    fun iconButton(i: IconSprite, text: String, badge: Int = 0, size: Float = 58f, onClick: () -> Unit): Button = iconButton(icon(i, size), text, badge, onClick)

    fun iconButton(picture: Image, text: String, badge: Int = 0, onClick: () -> Unit): Button {
        val b = Button(skin, "flat")
        val stack = Stack()
        val inner = Table()
        inner.add(picture).size(picture.width, picture.height).row()
        inner.add(label(text, "small", align = Align.center))
        stack.add(inner)
        if (badge > 0) stack.add(Table().apply {
            top().right()
            add(badge(if (badge > 99) "99+" else badge.toString())).padTop(-8f).padRight(-26f)
        })
        b.add(stack).pad(2f).minHeight(TAP)
        b.onClick { onClick() }
        return b
    }

    /** Costs in one line. Unaffordable amounts in red. */
    fun cost(c: Cost, available: Map<Resource, Long>? = null): Table = Table().apply {
        Resource.entries.forEach { r ->
            val amount = c[r]
            if (amount <= 0) return@forEach
            add(resourceIcon(r, 40f)).size(40f).padRight(6f)
            val ok = available == null || (available[r] ?: 0) >= amount
            add(label(Fmt.num(amount), if (ok) "small" else "bad")).padRight(26f)
        }
    }

    /** Bar with round ends. [marks] are thin lines on top, e.g. for comparing with other values. */
    fun bar(fraction: () -> Float, color: Color = Palette.barGood, height: Float = 14f, marks: List<Mark> = emptyList()): Widget = object : Widget() {
        override fun getPrefHeight() = if (marks.isEmpty()) height else height + 12f
        override fun getPrefWidth() = 120f

        override fun draw(batch: Batch, parentAlpha: Float) {
            val y0 = y + (this.height - height) / 2
            part(batch, Palette.well, parentAlpha, y0, 1f)
            val f = fraction().coerceIn(0f, 1f)
            if (f > 0f) part(batch, color, parentAlpha, y0, f)
            marks.forEach { m ->
                batch.setColor(Palette.panel.r, Palette.panel.g, Palette.panel.b, parentAlpha)
                val mx = x + width * m.at.coerceIn(0f, 1f)
                batch.draw(theme.white, mx - 6f, y0 - 6f, 12f, height + 12f)
                batch.setColor(m.color.r, m.color.g, m.color.b, parentAlpha)
                batch.draw(theme.white, mx - 3f, y0 - 6f, 6f, height + 12f)
            }
            batch.color = Color.WHITE
        }

        private fun part(batch: Batch, c: Color, alpha: Float, y0: Float, f: Float) {
            batch.setColor(c.r, c.g, c.b, c.a * alpha)
            theme.track.draw(batch, x, y0, maxOf(width * f, height), height)
        }
    }

    /** Card inside a dialog. */
    fun row(pad: Float = 18f): Table = Table().apply {
        background = theme.card
        pad(pad)
    }

    /** Card that can be tapped, reacts visibly to the finger. */
    fun tapRow(pad: Float = 18f, onTap: () -> Unit): Button = Button(skin).apply {
        pad(pad)
        onClick { onTap() }
    }

    /** A dot in the color of a skin or frame. */
    fun swatch(c: Color): Image = Image(theme.dot.tint(c))

    fun pill(text: String, style: String = "small"): Actor = Container(label(text, style)).apply {
        background = theme.pill
        pad(6f, 16f, 8f, 16f)
    }

    /** Icon with one or two lines beside it, the pattern of most rows. [right] stands at the right edge. */
    fun entry(icon: Actor?, title: String, text: String? = null, right: Actor? = null, background: Drawable = theme.card, titleStyle: String = "bold", textStyle: String = "muted"): Table = Table().apply {
        this.background = background
        pad(14f, 18f, 14f, 18f)
        if (icon != null) add(icon).size(64f).padRight(16f)
        val col = Table()
        if (title.isNotEmpty()) col.add(label(title, titleStyle, wrap = true)).growX().row()
        text?.takeIf { it.isNotEmpty() }?.let { col.add(label(it, textStyle, wrap = true)).growX().row() }
        add(col).growX()
        if (right != null) add(right).padLeft(12f)
    }

    /** Slider between a minus and a plus button. A finger on it never scrolls the dialog. */
    inner class Stepper(private val min: Int, private val max: Int, start: Int, private val onChange: (Int) -> Unit) : Table() {
        private val slider = Slider(min.toFloat(), max.coerceAtLeast(min + 1).toFloat(), 1f, false, this@Ui.skin).apply { value = start.toFloat() }

        var value: Int
            get() = slider.value.toInt().coerceIn(min, max)
            set(v) {
                slider.value = v.coerceIn(min, max).toFloat()
            }

        init {
            slider.isDisabled = max <= min
            slider.addListener(object : InputListener() {
                override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int): Boolean {
                    event.stop()
                    return false
                }
            })
            slider.onChange { this@Stepper.onChange(this@Stepper.value) }
            add(step("–", -1)).size(TAP)
            add(slider).growX().height(TAP).padLeft(20f).padRight(20f)
            add(step("+", 1)).size(TAP)
        }

        /** Large orders move by one percent per tap, small ones by one. */
        private fun step(text: String, direction: Int) = button(text, "secondary") { value += direction * maxOf(1, (max - min) / 100) }.apply {
            pad(0f, 0f, 6f, 0f)
            label.style = Label.LabelStyle(theme.title, Palette.text)
        }
    }

    /**
     * Choice of one option in a dark trough. More than four options wrap into several rows, five labels in one row are not
     * readable on a phone.
     */
    fun <T> segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit): Table {
        val t = Table()
        t.background = theme.well
        t.pad(6f)
        val group = ButtonGroup<TextButton>().apply { setMaxCheckCount(1); setMinCheckCount(1) }
        var current = selected
        val rows = (options.size + MAX_SEGMENTS - 1) / MAX_SEGMENTS
        val perRow = (options.size + rows - 1) / rows
        options.forEachIndexed { i, (key, text) ->
            val b = TextButton(text, skin, "segment")
            group.add(b)
            b.isChecked = key == selected
            b.onChange {
                if (isChecked && key != current) {
                    current = key
                    onSelect(key)
                }
            }
            // Equal shares of the width, whatever the texts want: a counter like "(1)" must not push the row out of the dialog.
            t.add(b).minWidth(0f).prefWidth(0f).growX().uniformX().height(TAP - 6f)
            if ((i + 1) % perRow == 0) t.row()
        }
        return t
    }

    /** Short toast at the bottom of the screen. */
    fun toast(stage: Stage, text: String, color: Color = Palette.text) {
        val t = Container(label(text, "default", wrap = true, align = Align.center).apply { this.color = color }).apply {
            background = theme.popup
            pad(18f, 28f, 20f, 28f)
            width(stage.width - 130f)
        }
        t.pack()
        t.setPosition((stage.width - t.width) / 2, stage.height * 0.24f)
        t.touchable = Touchable.disabled
        stage.addActor(t)
        t.addAction(Actions.sequence(Actions.delay(2.6f), Actions.fadeOut(0.4f), Actions.removeActor()))
    }

    private companion object {
        const val MAX_SEGMENTS = 4
    }
}

/** Runs [update] at once and then with every frame, e.g. for remaining times. */
fun Actor.live(update: () -> Unit) {
    update()
    addAction(Actions.forever(Actions.run { update() }))
}

fun resourceSprite(r: Resource): IconSprite = when (r) {
    Resource.FOOD -> IconSprite.FOOD
    Resource.WOOD -> IconSprite.WOOD
    Resource.STEEL -> IconSprite.STEEL
}

/**
 * Wrapping label without its own minimum width: takes the width the table gives it instead of widening the row
 * to the full text length.
 */
class WrapLabel(text: CharSequence, skin: com.badlogic.gdx.scenes.scene2d.ui.Skin, style: String) : Label(text, skin, style) {
    override fun getMinWidth(): Float = 0f
    override fun getPrefWidth(): Float = 0f
}
