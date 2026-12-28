package bayern.kickner.ruinborn.client.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.PixmapTextureData
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Disposable
import ktx.style.button
import ktx.style.label
import ktx.style.scrollPane
import ktx.style.skin
import ktx.style.slider
import ktx.style.textButton
import ktx.style.textField
import ktx.style.window
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** UI colors: dark panels with amber as accent color. */
object Palette {
    val panel = Color.valueOf("1b212bff")
    val bar = Color.valueOf("171c25f2")
    val card = Color.valueOf("2a3240ff")
    val cardDown = Color.valueOf("3a4558ff")
    val well = Color.valueOf("0f141bff")
    val line = Color.valueOf("465063ff")
    val accent = Color.valueOf("f2a83bff")
    val accentDark = Color.valueOf("c07a1cff")
    val onAccent = Color.valueOf("1c1a16ff")
    val gold = Color.valueOf("ffd584ff")
    val text = Color.valueOf("f3f5f8ff")
    val muted = Color.valueOf("b6c0cfff")
    val good = Color.valueOf("7fd993ff")
    val bad = Color.valueOf("ff8d78ff")
    val info = Color.valueOf("7cc4ffff")
    val barGood = Color.valueOf("58c06aff")
    val barBad = Color.valueOf("e2604fff")
    val barInfo = Color.valueOf("5aa6e8ff")
    val disabled = Color.valueOf("3a404aff")
}

/**
 * UI skin built entirely in code (ktx style), without skin JSON (concept section 12). All rounded shapes are painted into one
 * picture with [PX] pixels per unit, so edges are smooth on phones and the UI needs few texture changes.
 */
class Theme(fonts: Map<String, BitmapFont>) : Disposable {
    val small: BitmapFont = fonts.getValue("noto-16")
    val normal: BitmapFont = fonts.getValue("noto-20")
    val large: BitmapFont = fonts.getValue("noto-28")
    val bold: BitmapFont = fonts.getValue("noto-bold-20")
    val title: BitmapFont = fonts.getValue("noto-bold-28")

    private val sheet = Pixmap(SHEET, SHEET, Pixmap.Format.RGBA8888).apply { blending = Pixmap.Blending.None }

    /**
     * Managed texture: the pixmap is kept so libGDX can re-upload the texture after the GL context is lost
     * (Android, app in background). Otherwise panels and buttons would turn black afterwards.
     */
    private val texture = Texture(PixmapTextureData(sheet, null, false, false, true)).apply { setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }
    private var nextX = 0
    private var nextY = 0
    private var rowH = 0

    private fun place(w: Int, h: Int): Pair<Int, Int> {
        if (nextX + w > SHEET) {
            nextX = 0
            nextY += rowH + 1
            rowH = 0
        }
        check(nextY + h <= SHEET) { "UI-Bild ist voll" }
        return (nextX to nextY).also { nextX += w + 1; rowH = max(rowH, h) }
    }

    /**
     * Rounded rectangle as a nine-patch. [bottom] = false leaves the lower corners square, for sheets that touch the lower edge
     * of the screen.
     */
    fun rounded(fill: Color, border: Color? = null, radius: Float = 14f, borderWidth: Float = 2.5f, bottom: Boolean = true): NinePatchDrawable {
        val r = radius * PX
        val size = (r * 2).toInt() + 4
        val (ox, oy) = place(size, size)
        val c = Color()
        for (y in 0 until size) for (x in 0 until size) {
            val px = x + 0.5f
            val py = y + 0.5f
            val dx = max(max(r - px, px - (size - r)), 0f)
            val dy = max(max(r - py, if (bottom) py - (size - r) else 0f), 0f)
            // Distance to the edge, positive inside.
            val corner = r - sqrt(dx * dx + dy * dy)
            val straight = min(min(px, size - px), min(py, if (bottom) size - py else Float.MAX_VALUE))
            val inside = if (dx > 0f && dy > 0f) corner else straight
            c.set(border ?: fill)
            if (border != null) c.lerp(fill, (inside - borderWidth * PX + 0.5f).coerceIn(0f, 1f))
            c.a *= (inside + 0.5f).coerceIn(0f, 1f)
            sheet.drawPixel(ox + x, oy + y, Color.rgba8888(c))
        }
        val edge = r.toInt() + 1
        val patch = NinePatch(TextureRegion(texture, ox, oy, size, size), edge, edge, edge, edge).apply { scale(1f / PX, 1f / PX) }
        return NinePatchDrawable(patch).apply {
            leftWidth = 0f; rightWidth = 0f; topHeight = 0f; bottomHeight = 0f
            minWidth = 0f; minHeight = 0f
        }
    }

    /** White pixel for bars, lines and tints. */
    val white: TextureRegion = place(6, 6).let { (x, y) ->
        for (i in 0 until 6) for (j in 0 until 6) sheet.drawPixel(x + i, y + j, -1)
        TextureRegion(texture, x + 2, y + 2, 2, 2)
    }

    fun tinted(c: Color): Drawable = TextureRegionDrawable(white).tint(c)

    val sheetBackground = rounded(Palette.panel, null, 44f, bottom = false)
    val popup = rounded(Palette.panel, Palette.line, 40f, 2f)
    val popupGold = rounded(Color.valueOf("2b2618ff"), Color.valueOf("e8b04aff"), 40f, 4f)
    val bar = rounded(Palette.bar, null, SafeArea.PANEL_RADIUS)
    val card = rounded(Palette.card, null, 26f)
    val cardDown = rounded(Palette.cardDown, null, 26f)
    val cardSelected = rounded(Palette.card, Palette.accent, 26f, 4f)
    val cardGold = rounded(Color.valueOf("3d3114ff"), null, 26f)
    val cardBlue = rounded(Color.valueOf("17395aff"), null, 26f)
    val cardRed = rounded(Color.valueOf("402224ff"), Palette.barBad, 26f, 2.5f)
    val pill = rounded(Palette.card, null, 16f)
    val well = rounded(Color.valueOf("12171fff"), null, 24f)
    val buttonUp = rounded(Palette.accent, null, 24f)
    val buttonDown = rounded(Palette.accentDark, null, 24f)
    val buttonDisabled = rounded(Palette.disabled, null, 24f)
    val secondaryUp = rounded(Color.valueOf("364052ff"), null, 24f)
    val secondaryDown = rounded(Palette.line, null, 24f)
    val dangerUp = rounded(Color.valueOf("8f3228ff"), null, 24f)
    val dangerDown = rounded(Color.valueOf("6d2a22ff"), null, 24f)
    val segmentUp = BaseDrawable()
    val segmentOn = rounded(Color.valueOf("3d495cff"), null, 20f)
    val field = rounded(Palette.well, Palette.line, 22f, 2f)
    val fieldFocused = rounded(Palette.well, Palette.accent, 22f, 3f)
    val bannerRed = rounded(Color.valueOf("6d2a22f5"), Palette.bad, 24f, 2.5f)
    val bannerYellow = rounded(Color.valueOf("5c4611f5"), Palette.accent, 24f, 2.5f)
    val bannerBlue = rounded(Color.valueOf("1d4f82f5"), Color.valueOf("6fb7f2ff"), 24f, 2.5f)
    val round = rounded(Palette.card, null, 40f)
    val roundDown = rounded(Palette.cardDown, null, 40f)
    val done = rounded(Color.valueOf("245c36ff"), null, 16f)
    val gold = rounded(Color.valueOf("e8b04aff"), null, 16f)
    val badge = rounded(Palette.barBad, null, 20f)

    /** White, tinted when drawn: tracks and fillings of bars. */
    val track = rounded(Color.WHITE, null, 7f)
    val knob = rounded(Color.WHITE, null, 26f)
    val dot = rounded(Color.WHITE, null, 12f)
    val dim = tinted(Color(0.03f, 0.04f, 0.055f, 0.62f))

    val skin: Skin = skin { s ->
        label { font = normal; fontColor = Palette.text }
        label("small") { font = small; fontColor = Palette.text }
        label("muted") { font = small; fontColor = Palette.muted }
        label("bold") { font = bold; fontColor = Palette.text }
        label("title") { font = title; fontColor = Palette.text }
        label("large") { font = large; fontColor = Palette.text }
        label("good") { font = small; fontColor = Palette.good }
        label("bad") { font = small; fontColor = Palette.bad }
        label("accent") { font = bold; fontColor = Palette.accent }
        label("gold") { font = title; fontColor = Palette.gold }
        textButton {
            font = bold; fontColor = Palette.onAccent; disabledFontColor = Palette.muted
            up = buttonUp; down = buttonDown; disabled = buttonDisabled
        }
        textButton("secondary") {
            font = bold; fontColor = Palette.text; disabledFontColor = Palette.muted
            up = secondaryUp; down = secondaryDown; disabled = buttonDisabled
        }
        textButton("danger") {
            font = bold; fontColor = Palette.text; disabledFontColor = Palette.muted
            up = dangerUp; down = dangerDown; disabled = buttonDisabled
        }
        // One choice of several, each a card of its own.
        textButton("choice") {
            font = bold; fontColor = Palette.text; checkedFontColor = Palette.onAccent; disabledFontColor = Palette.muted
            up = secondaryUp; down = secondaryDown; checked = buttonUp; disabled = buttonDisabled
        }
        // Tabs inside a dark trough.
        textButton("segment") {
            font = small; fontColor = Palette.muted; checkedFontColor = Palette.text
            up = segmentUp; down = segmentOn; checked = segmentOn
        }
        textButton("link") { font = small; fontColor = Palette.info; downFontColor = Palette.accent }
        textButton("round") { font = title; fontColor = Palette.text; up = round; down = roundDown }
        button { up = card; down = cardDown }
        button("choice") { up = card; down = cardDown; checked = cardSelected }
        button("flat") { }
        window { titleFont = title; titleFontColor = Palette.text; stageBackground = dim }
        textField {
            font = normal; fontColor = Palette.text; messageFont = normal; messageFontColor = Palette.muted
            background = padded(field, 20f, 10f); focusedBackground = padded(fieldFocused, 20f, 10f)
            cursor = tinted(Palette.accent).also { it.minWidth = 3f }
            selection = tinted(Color(0.95f, 0.66f, 0.23f, 0.4f))
        }
        scrollPane { }
        slider("default-horizontal") {
            background = track.tint(Palette.well).also { it.minHeight = 18f }
            knobBefore = track.tint(Palette.accent).also { it.minHeight = 18f }
            knob = this@Theme.knob.tint(Color.WHITE).also { it.minWidth = 52f; it.minHeight = 52f }
        }
        s.add("white", white)
    }

    init {
        // Everything is painted now: upload the picture.
        texture.load(texture.textureData)
    }

    private fun padded(d: NinePatchDrawable, x: Float, y: Float): Drawable = NinePatchDrawable(d).apply { leftWidth = x; rightWidth = x; topHeight = y; bottomHeight = y }

    override fun dispose() {
        texture.dispose()
        sheet.dispose()
        skin.dispose()
    }

    private companion object {
        /** Pixels per unit. Phones show 1.5 to 2 pixels per unit. */
        const val PX = 2f
        const val SHEET = 1024
    }
}
