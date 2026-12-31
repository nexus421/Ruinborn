package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.Iso
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.utils.Disposable

/** Color of the light a lamp, a window or a fire gives. */
enum class Glow(r: Int, g: Int, b: Int, val strength: Float) {
    FIRE(250, 150, 66, 0.8f), LAMP(236, 206, 138, 0.8f), WINDOW(224, 180, 104, 0.55f), RED(236, 70, 48, 0.8f);

    val color = Color(r / 255f, g / 255f, b / 255f, 1f)
}

/**
 * Light of the night: a small picture of the visible area that starts with the dark color of the night, gets bright spots where lamps
 * and fires are, and is multiplied over the scene. During the day one plain color is enough, that costs almost nothing.
 *
 * [dispose] it when the app pauses, the next frame makes a new picture. If Android throws away the graphics context in the meantime, libGDX
 * rebuilds all frame buffers in `GLFrameBuffer.invalidateAllFrameBuffers`. Every rebuilt one joins the list it walks through, so that never ends.
 */
class LightMap(private val glow: AtlasRegion, private val white: TextureRegion) : Disposable {
    private var buffer: FrameBuffer? = null
    private val region = TextureRegion()
    private val ambient = Color()
    private var night = 0f

    /** Call before the scene is drawn, outside of a running batch. [lights] draws the spots with [spot]. */
    fun prepare(batch: Batch, camera: OrthographicCamera, night: Float, day: Color, dark: Color, lights: () -> Unit) {
        this.night = night
        ambient.set(day).lerp(dark, night)
        if (night <= 0f) return
        val w = (Gdx.graphics.backBufferWidth / SHRINK).coerceAtLeast(1)
        val h = (Gdx.graphics.backBufferHeight / SHRINK).coerceAtLeast(1)
        val fbo = buffer?.takeIf { it.width == w && it.height == h } ?: FrameBuffer(Pixmap.Format.RGBA8888, w, h, false).also {
            buffer?.dispose()
            buffer = it
            it.colorBufferTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
            region.setRegion(it.colorBufferTexture)
            region.flip(false, true)
        }
        fbo.begin()
        Gdx.gl.glClearColor(ambient.r, ambient.g, ambient.b, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        batch.projectionMatrix = camera.combined
        batch.begin()
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        lights()
        batch.color = Color.WHITE
        batch.end()
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        fbo.end()
    }

    /** One bright spot around the screen point ([x], [y]). [power] 0 to 1, e.g. for a flickering fire. */
    fun spot(batch: Batch, kind: Glow, x: Float, y: Float, radius: Float, power: Float = 1f) {
        val c = kind.color
        batch.setColor(c.r, c.g, c.b, kind.strength * power * night)
        batch.draw(glow, x - radius, y - radius * FLAT, radius * 2, radius * 2 * FLAT)
    }

    /** The [lamps] somebody carries. Inside of [prepare]. */
    fun lamps(batch: Batch, lamps: List<Lamp>) = lamps.forEach { l ->
        when (l) {
            is Lamp.Beam -> beam(batch, l)
            is Lamp.Spot -> spot(batch, l.glow, Iso.screenX(l.x, l.y), Iso.screenY(l.x, l.y) + l.up, l.radius, l.power)
        }
    }

    /**
     * Beams as a shine on the ground of the scene. Draw it right after the ground: whatever is drawn later stands in front of the light and covers it.
     * Dark ground would hardly show a beam that only takes the darkness away.
     */
    fun shine(batch: Batch, beams: List<Lamp.Beam>) {
        if (night <= 0f || beams.isEmpty()) return
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        beams.forEach { beam(batch, it) }
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private val corners = FloatArray(20)

    /** Half of the round [glow], pulled into the shape of a beam. In pieces, otherwise the graphics card would bend it along the diagonal. */
    private fun beam(batch: Batch, b: Lamp.Beam) {
        val color = Color.toFloatBits(b.glow.color.r, b.glow.color.g, b.glow.color.b, b.power * night)
        val u = (glow.u + glow.u2) / 2
        val v = (glow.v + glow.v2) / 2
        fun corner(i: Int, share: Float, side: Int) {
            val ahead = share * b.length
            val aside = side * (b.near + (b.far - b.near) * share)
            val x = b.x + Yaw.x(b.yaw) * ahead + Yaw.x(b.yaw + 90f) * aside
            val y = b.y + Yaw.y(b.yaw) * ahead + Yaw.y(b.yaw + 90f) * aside
            corners[i * 5] = Iso.screenX(x, y)
            corners[i * 5 + 1] = Iso.screenY(x, y)
            corners[i * 5 + 2] = color
            corners[i * 5 + 3] = u + (glow.u2 - u) * share
            corners[i * 5 + 4] = if (side == 0) v else if (side < 0) glow.v else glow.v2
        }
        for (piece in 0 until PIECES) for (side in SIDES) {
            val from = piece / PIECES.toFloat()
            val to = (piece + 1) / PIECES.toFloat()
            corner(0, from, 0)
            corner(1, from, side)
            corner(2, to, side)
            corner(3, to, 0)
            batch.draw(glow.texture, corners, 0, corners.size)
        }
    }

    /** Lays the light over everything drawn so far. */
    fun apply(batch: Batch, camera: OrthographicCamera) {
        val w = camera.viewportWidth * camera.zoom
        val h = camera.viewportHeight * camera.zoom
        batch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_ZERO)
        if (night > 0f) batch.color = Color.WHITE else batch.color = ambient
        batch.draw(if (night > 0f) region else white, camera.position.x - w / 2, camera.position.y - h / 2, w, h)
        batch.color = Color.WHITE
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** Small shine directly at a lamp or fire, drawn over the finished scene. */
    fun halos(batch: Batch, draw: () -> Unit) {
        if (night <= 0f) return
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        batch.setColor(1f, 0.84f, 0.55f, 0.75f * night)
        draw()
        batch.color = Color.WHITE
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    fun halo(batch: Batch, x: Float, y: Float, radius: Float) = batch.draw(glow, x - radius, y - radius, radius * 2, radius * 2)

    override fun dispose() {
        buffer?.dispose()
        buffer = null
    }

    companion object {
        /** The darkness of the night, the same for map and base (E-171). */
        val NIGHT = Color(0.43f, 0.475f, 0.63f, 1f)

        private const val PIECES = 6
        private val SIDES = intArrayOf(-1, 1)
        /** A quarter of the display resolution in each direction, light has no sharp edges. */
        private const val SHRINK = 4
        private const val FLAT = 0.62f
    }
}
