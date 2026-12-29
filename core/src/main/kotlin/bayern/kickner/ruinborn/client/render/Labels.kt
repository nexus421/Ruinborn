package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.TextureRegion
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.drawCentered

/**
 * Labels in the world: level badges, name plates and countdowns. Sizes are in units at zoom 1 and get multiplied by [scale], so
 * labels stay readable when the camera zooms out.
 */
class Labels(private val assets: Assets) {
    private val sprites = assets.sprites
    private val font = assets.theme.bold
    private val glyph = GlyphLayout()
    private val hex = sprites.shape("hex").keyFrames[0]
    private val hexLine = sprites.shape("hex-line").keyFrames[0]
    private val disc = sprites.shape("disc").keyFrames[0]
    private val discLine = sprites.shape("disc-line").keyFrames[0]
    private val up = sprites.shape("up").keyFrames[0]
    private val white = sprites.white
    private val glow = sprites.shape("glow").keyFrames[0]
    private val left = TextureRegion(disc, DISC_EDGE, DISC_EDGE, DISC_R, DISC_R * 2)
    private val right = TextureRegion(disc, DISC_EDGE + DISC_R, DISC_EDGE, DISC_R, DISC_R * 2)

    private val slab = sprites.shape("plate").keyFrames[0]
    private val plateLeft = TextureRegion(slab, PLATE_X, PLATE_Y, PLATE_CORNER, PLATE_H)
    private val plateRight = TextureRegion(slab, slab.regionWidth - PLATE_X - PLATE_CORNER, PLATE_Y, PLATE_CORNER, PLATE_H)

    private val shade = Color()

    var scale = 1f

    /** The tile whose labels are being drawn, `null` for labels that belong to none, e.g. the time of a march. */
    var tile: Pair<Int, Int>? = null

    /** The labels of tiles in this frame, so that a tap on a name finds its tile. The last one is on top. */
    val plates = ArrayList<Plate>()

    private fun remember(x: Float, y: Float, w: Float, h: Float) {
        tile?.let { plates += Plate(it, x, y, w / 2, h / 2) }
    }

    fun width(text: String, size: Float): Float {
        font.data.setScale(size * scale / EM * Assets.FONT_SCALE)
        glyph.setText(font, text)
        font.data.setScale(Assets.FONT_SCALE)
        return glyph.width
    }

    /** Text with its middle at (x, y). */
    fun text(batch: Batch, x: Float, y: Float, text: String, size: Float, color: Color = Color.WHITE) {
        font.data.setScale(size * scale / EM * Assets.FONT_SCALE)
        font.color = color
        glyph.setText(font, text)
        font.draw(batch, glyph, x - glyph.width / 2, y + glyph.height / 2)
        font.color = Color.WHITE
        font.data.setScale(Assets.FONT_SCALE)
    }

    /**
     * Level plate that seems to lie on the ground in front of a figure: flat, wide and with small corners (E-136). [icon] stands before the
     * text. All plates come before all [flatText], that saves many texture changes.
     */
    fun flat(batch: Batch, x: Float, y: Float, w: Float, line: Color) {
        val h = FLAT_HEIGHT * scale
        remember(x, y, w * scale, h)
        slab(batch, x, y, w * scale + 4f * scale, h + 3.4f * scale, line)
        slab(batch, x, y, w * scale, h, FLAT)
    }

    fun flatText(batch: Batch, x: Float, y: Float, text: String, color: Color = Color.WHITE) {
        font.data.setScale(FLAT_TEXT * scale / EM * 1.12f * Assets.FONT_SCALE, FLAT_TEXT * scale / EM * 0.86f * Assets.FONT_SCALE)
        font.color = color
        glyph.setText(font, text)
        font.draw(batch, glyph, x - glyph.width / 2, y + glyph.height / 2)
        font.color = Color.WHITE
        font.data.setScale(Assets.FONT_SCALE)
    }

    private fun slab(batch: Batch, x: Float, y: Float, w: Float, h: Float, color: Color) {
        val edge = h * plateLeft.regionWidth / plateLeft.regionHeight
        batch.color = color
        batch.draw(plateLeft, x - w / 2, y - h / 2, edge, h)
        batch.draw(white, x - w / 2 + edge, y - h / 2, w - 2 * edge, h)
        batch.draw(plateRight, x + w / 2 - edge, y - h / 2, edge, h)
        batch.color = Color.WHITE
    }

    private fun capsule(batch: Batch, x: Float, y: Float, w: Float, h: Float, color: Color) {
        batch.color = color
        batch.draw(left, x - w / 2, y - h / 2, h / 2, h)
        batch.draw(white, x - w / 2 + h / 2, y - h / 2, w - h, h)
        batch.draw(right, x + w / 2 - h / 2, y - h / 2, h / 2, h)
        batch.color = Color.WHITE
    }

    /** Fills a plate of this place and size from the left. Both ends are round like the plate, so even a small rest is as wide as it is high. */
    private fun filling(batch: Batch, x: Float, y: Float, w: Float, h: Float, fraction: Float, color: Color) {
        if (fraction <= 0f) return
        val f = maxOf(h, w * fraction.coerceAtMost(1f))
        capsule(batch, x - w / 2 + f / 2, y, f, h, color)
    }

    /** Rounded background with its middle at (x, y). [w] and [h] are already scaled. */
    fun plate(batch: Batch, x: Float, y: Float, w: Float, h: Float, line: Color, fill: Color = DARK, lineWidth: Float = 1.8f) {
        remember(x, y, w, h)
        val e = lineWidth * scale
        capsule(batch, x, y, w + e * 2, h + e * 2, line)
        capsule(batch, x, y, w, h, fill)
    }

    fun pill(batch: Batch, x: Float, y: Float, text: String, line: Color, size: Float = 19f, fill: Color = DARK) {
        plate(batch, x, y, width(text, size) + size * scale, size * 1.45f * scale, line, fill)
        text(batch, x, y, text, size)
    }

    /** Countdown with a bar behind the text that fills up from the left. */
    fun progress(batch: Batch, x: Float, y: Float, text: String, fraction: Float, color: Color) {
        val w = 92f * scale
        val h = 25f * scale
        plate(batch, x, y, w, h, color, DARK_BLUE)
        filling(batch, x, y, w, h, fraction, shade.set(color.r, color.g, color.b, 0.5f))
        text(batch, x, y, text, 17f)
    }

    /** The bar over the boss: red is what is left of it. */
    fun boss(batch: Batch, x: Float, y: Float, text: String, fraction: Float) {
        val h = BOSS_BAR * scale
        val w = maxOf(190f * scale, width(text, 18f) + 30f * scale)
        plate(batch, x, y, w, h, GOLD, DARK_RED)
        filling(batch, x, y, w, h, fraction, BOSS_RED)
        text(batch, x, y, text, 18f)
    }

    /** Plate of the hospital: how many wounded lie there, with a bar for the used room. [power] = how bright a warning shines right now. */
    fun wounded(batch: Batch, x: Float, y: Float, load: HospitalLoad, power: Float) {
        val text = load.text()
        val h = 25f * scale
        val w = maxOf(78f * scale, width(text, 17f) + 42f * scale)
        val c = load.state.color
        val warns = load.state != HospitalState.CALM
        if (warns) {
            batch.setColor(c.r, c.g, c.b, 0.6f * power * load.state.shine)
            batch.draw(glow, x - w * 0.85f, y - h * 1.5f, w * 1.7f, h * 3f)
            batch.color = Color.WHITE
        }
        plate(batch, x, y, w, h, c)
        filling(batch, x, y, w, h, load.fraction, shade.set(c.r, c.g, c.b, if (warns) 0.35f + 0.3f * power else 0.3f))
        val cx = x - w / 2 + 13f * scale
        val arm = 5f * scale
        val half = 1.8f * scale
        batch.drawCentered(disc, cx, y, 8f * scale / DISC_R)
        batch.color = CROSS
        batch.draw(white, cx - arm, y - half, arm * 2, half * 2)
        batch.draw(white, cx - half, y - arm, half * 2, arm * 2)
        batch.color = Color.WHITE
        text(batch, x + 12f * scale, y, text, 17f)
    }

    fun hexShape(batch: Batch, x: Float, y: Float, line: Color, fill: Color = DARK) {
        remember(x, y, hex.regionWidth * scale / 2, hex.regionHeight * scale / 2)
        batch.color = fill
        batch.drawCentered(hex, x, y, scale / 2)
        batch.color = line
        batch.drawCentered(hexLine, x, y, scale / 2)
        batch.color = Color.WHITE
    }

    fun level(batch: Batch, x: Float, y: Float, level: Int) = text(batch, x, y, level.toString(), if (level > 99) 14f else 18f)

    fun hex(batch: Batch, x: Float, y: Float, level: Int, line: Color, fill: Color = DARK) {
        hexShape(batch, x, y, line, fill)
        level(batch, x, y, level)
    }

    /** Name with an optional level in front of it. */
    fun name(batch: Batch, x: Float, y: Float, text: String, level: Int?, line: Color) {
        val w = width(text, 17f) + (if (level != null) 52f else 26f) * scale
        plate(batch, x, y, w, 28f * scale, line)
        text(batch, x + (if (level != null) 11f * scale else 0f), y, text, 17f)
        if (level != null) hex(batch, x - w / 2 + 13f * scale, y, level, line)
    }

    fun disc(batch: Batch, x: Float, y: Float, fill: Color, line: Color, icon: IconSprite? = null, size: Float = 1f) {
        val k = scale * size / 2
        batch.color = fill
        batch.drawCentered(disc, x, y, k)
        batch.color = line
        batch.drawCentered(discLine, x, y, k)
        batch.color = Color.WHITE
        if (icon != null) batch.drawCentered(assets.icon(icon), x, y, k * 0.5f)
    }

    fun upArrow(batch: Batch, x: Float, y: Float) = batch.drawCentered(up, x, y, scale / 2)

    fun icon(batch: Batch, icon: IconSprite, x: Float, y: Float, size: Float) = assets.icon(icon).let { batch.drawCentered(it, x, y, size * scale / it.originalHeight) }

    companion object {
        /** Height of `noto-bold-20` in units. */
        private const val EM = 30f

        /** Radius of the shape `disc` in pixels and its distance to the edge of the picture. */
        private const val DISC_R = 48
        private const val DISC_EDGE = 8

        /** Where the shape `plate` lies in its picture, and the width of its rounded ends, in pixels. */
        private const val PLATE_X = 4
        private const val PLATE_Y = 30
        private const val PLATE_H = 36
        private const val PLATE_CORNER = 14
        private const val FLAT_HEIGHT = 17f
        private const val FLAT_TEXT = 18f
        private val FLAT = Color(0.078f, 0.094f, 0.125f, 0.92f)

        val DARK = Color(0.075f, 0.09f, 0.12f, 1f)
        val DARK_RED = Color(0.17f, 0.10f, 0.095f, 1f)
        val DARK_BLUE = Color(0.07f, 0.12f, 0.17f, 1f)
        val GOLD = Color(0.91f, 0.69f, 0.29f, 1f)
        val BLUE = Color(0.35f, 0.65f, 0.91f, 1f)
        private val CROSS = Color(0.83f, 0.18f, 0.16f, 1f)
        private val BOSS_RED = Color(0.72f, 0.20f, 0.15f, 1f)
        val FAINT = Color(0.55f, 0.52f, 0.45f, 1f)
    }
}
