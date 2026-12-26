package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.ui.Widget

/** The headquarters as it looks at a level, as a picture inside a dialog. */
class BasePicture(private val assets: Assets, level: Int) : Widget() {
    private val def = BaseSprite.HQ.at(level)
    private val glow = assets.sprites.shape("glow").keyFrames[0]

    override fun getPrefHeight() = 320f

    override fun draw(batch: Batch, parentAlpha: Float) {
        batch.setColor(0.95f, 0.75f, 0.35f, 0.35f * parentAlpha)
        batch.draw(glow, x, y - height * 0.1f, width, height * 1.2f)
        batch.color = Color.WHITE
        val t = assets.pictures.get("${def.region}.png") ?: return
        val k = minOf(width / def.width, height / def.height)
        batch.setColor(1f, 1f, 1f, parentAlpha)
        batch.draw(t, x + (width - def.width * k) / 2, y + (height - def.height * k) / 2, def.width * k, def.height * k, 0, 0, def.width, def.height, false, false)
        batch.color = Color.WHITE
    }
}
