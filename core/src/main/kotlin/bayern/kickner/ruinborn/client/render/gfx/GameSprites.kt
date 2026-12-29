package bayern.kickner.ruinborn.client.render.gfx

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Animation
import com.badlogic.gdx.graphics.g2d.Animation.PlayMode
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.graphics.g2d.TextureRegion

/**
 * Isometric math matching the sprites (tile diamond 128x64 pixels).
 *
 * World  = tile coordinates as float. Tile (tx, ty) covers [tx, tx+1] x [ty, ty+1].
 *          +x runs to the bottom right on screen, +y to the bottom left.
 * Screen = libGDX world coordinates of the camera (y up). World (0, 0) is at screen (0, 0).
 */
object Iso {
    const val TILE_W = 128f
    const val TILE_H = 64f

    fun screenX(wx: Float, wy: Float): Float = (wx - wy) * (TILE_W / 2f)
    fun screenY(wx: Float, wy: Float): Float = -(wx + wy) * (TILE_H / 2f)

    /** Inverse, e.g. for touch -> tile: floor(worldX(...)) / floor(worldY(...)). */
    fun worldX(sx: Float, sy: Float): Float = sx / TILE_W - sy / TILE_H
    fun worldY(sx: Float, sy: Float): Float = -sx / TILE_W - sy / TILE_H

    /** Draw order: smaller value = further back = drawn first. */
    fun depth(wx: Float, wy: Float): Float = wx + wy
}

/**
 * Access to all sprites from the atlases `world` (whatever stands still on the map), `game` (everything that moves) and `ui` (icons and
 * shapes). The first atlas that has a sprite is taken, so the map gets as much as possible from a single picture.
 * Animations are built and cached on first access. They are stateless and can be shared by
 * any number of units (each unit only keeps its own stateTime).
 */
class GameSprites(private val atlases: List<TextureAtlas>) {
    private val cache = HashMap<String, Animation<AtlasRegion>>()
    private val units = HashMap<UnitSprite, Array<Animation<AtlasRegion>?>>()

    fun anim(def: SpriteDef): Animation<AtlasRegion> = load(def.region, def.frames, def.frameDuration, def.loop)

    fun anim(unit: UnitSprite, action: UnitAction, dir: Dir): Animation<AtlasRegion> {
        val slots = units.getOrPut(unit) { arrayOfNulls(UnitAction.entries.size * Dir.entries.size) }
        val i = action.ordinal * Dir.entries.size + dir.ordinal
        return slots[i] ?: run {
            val spec = requireNotNull(unit.actions[action]) { "${unit.name} hat keine Aktion ${action.name}" }
            load(unit.region(action, dir), spec.frames, spec.frameDuration, spec.loop).also { slots[i] = it }
        }
    }

    /** Single frame, e.g. an icon (Scene2D: `TextureRegionDrawable(sprites.frame(IconSprite.FOOD.def))`). */
    fun frame(def: SpriteDef, index: Int = 0): AtlasRegion = anim(def).keyFrames[Math.floorMod(index, def.frames)]

    /** Shape of the `ui` atlas by name, see `uiShapes` in the tools. */
    fun shape(name: String, frames: Int = 1): Animation<AtlasRegion> = load(name, frames, SHAPE_FRAME, loop = true)

    /** White area for bars, lines and tints, without the soft edge of the picture. */
    val white: TextureRegion by lazy { shape("white").keyFrames[0].let { TextureRegion(it, 2, 2, it.regionWidth - 4, it.regionHeight - 4) } }

    private fun load(region: String, frames: Int, duration: Float, loop: Boolean): Animation<AtlasRegion> =
        cache.getOrPut(region) {
            val regions = atlases.firstNotNullOfOrNull { a -> a.findRegions(region).takeIf { it.size > 0 } } // sorted by index
            check(regions?.size == frames) { "Atlas-Region '$region': erwartet $frames Frame(s), gefunden ${regions?.size ?: 0}" }
            Animation<AtlasRegion>(duration, regions, if (loop) PlayMode.LOOP else PlayMode.NORMAL)
        }

    private companion object {
        const val SHAPE_FRAME = 0.11f
    }
}

/**
 * Draws [region] so that its anchor sits on the screen point (sx, sy). The anchor is measured in the uncut picture, the atlas
 * has cut off empty borders. [scale] = units per pixel.
 */
fun Batch.drawAnchored(region: AtlasRegion, sx: Float, sy: Float, anchorX: Int, anchorY: Int, scale: Float = 1f) {
    draw(region, sx + (region.offsetX - anchorX) * scale, sy + (region.offsetY - anchorY) * scale, region.regionWidth * scale, region.regionHeight * scale)
}

/** Draws [region] with the center of its uncut picture on (sx, sy). */
fun Batch.drawCentered(region: AtlasRegion, sx: Float, sy: Float, scale: Float = 1f) =
    drawAnchored(region, sx, sy, region.originalWidth / 2, region.originalHeight / 2, scale)

/** Draws a sprite with its anchor on the screen point (sx, sy). [size] enlarges it. */
fun Batch.drawAt(sprites: GameSprites, def: SpriteDef, sx: Float, sy: Float, stateTime: Float = 0f, size: Float = 1f) {
    drawAnchored(sprites.anim(def).getKeyFrame(stateTime), sx, sy, def.anchorX, def.anchorY, size / def.scale)
}

/** Draws a sprite at the world point (wx, wy) = ground center of the object. */
fun Batch.drawSprite(sprites: GameSprites, def: SpriteDef, wx: Float, wy: Float, stateTime: Float = 0f, size: Float = 1f) =
    drawAt(sprites, def, Iso.screenX(wx, wy), Iso.screenY(wx, wy), stateTime, size)

/** Draws a picture that has its own texture with the frames next to each other (buildings of the base). */
fun Batch.drawStrip(texture: Texture, def: SpriteDef, sx: Float, sy: Float, stateTime: Float = 0f, size: Float = 1f) {
    val frame = if (def.frames == 1) 0 else (stateTime / def.frameDuration).toInt() % def.frames
    val k = size / def.scale
    draw(texture, sx - def.anchorX * k, sy - def.anchorY * k, def.width * k, def.height * k, frame * def.width, 0, def.width, def.height, false, false)
}

private val quad = FloatArray(20)

/** Fills a rectangle of the ground given in tiles with a plain color. [white] is a region of white pixels. */
fun Batch.fillGround(white: TextureRegion, x0: Float, y0: Float, x1: Float, y1: Float, color: Float) {
    val u = (white.u + white.u2) / 2
    val v = (white.v + white.v2) / 2
    corner(0, x0, y0, color, u, v)
    corner(1, x1, y0, color, u, v)
    corner(2, x1, y1, color, u, v)
    corner(3, x0, y1, color, u, v)
    draw(white.texture, quad, 0, quad.size)
}

private fun corner(i: Int, x: Float, y: Float, color: Float, u: Float, v: Float) {
    quad[i * 5] = Iso.screenX(x, y)
    quad[i * 5 + 1] = Iso.screenY(x, y)
    quad[i * 5 + 2] = color
    quad[i * 5 + 3] = u
    quad[i * 5 + 4] = v
}

/** Unit at the world point (wx, wy), e.g. (tx + 0.5, ty + 0.5) for the tile center. */
fun Batch.drawUnit(sprites: GameSprites, unit: UnitSprite, action: UnitAction, dir: Dir, wx: Float, wy: Float, stateTime: Float, size: Float = 1f, z: Float = 0f) {
    val frame = sprites.anim(unit, action, dir).getKeyFrame(stateTime)
    drawAnchored(frame, Iso.screenX(wx, wy), Iso.screenY(wx, wy) + z, unit.anchorX, unit.anchorY, size / unit.scale)
}
