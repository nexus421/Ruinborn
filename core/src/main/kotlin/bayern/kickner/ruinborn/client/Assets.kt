package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.BaseLayout
import bayern.kickner.ruinborn.client.render.Pictures
import bayern.kickner.ruinborn.client.render.gfx.GameSprites
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.ui.Texts
import bayern.kickner.ruinborn.client.ui.Theme
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Disposable
import kotlinx.serialization.json.Json

private val layoutJson = Json { ignoreUnknownKeys = true }

/** All graphics, fonts, texts and the base layout. */
class Assets : Disposable {
    private val world = TextureAtlas(Gdx.files.internal("atlas/world.atlas"))
    private val ui = TextureAtlas(Gdx.files.internal("atlas/ui.atlas"))

    /** A list of pictures on several pages (see `PackTextures` in the tools). One of them is the landscape, which is already there. */
    private val game = TextureAtlas(
        TextureAtlas.TextureAtlasData(Gdx.files.internal("atlas/game.atlas"), Gdx.files.internal("atlas"), false).apply {
            pages.forEach { page -> if (page.textureFile.name() == "world.png") page.texture = world.textures.first() }
        },
    )
    val sprites = GameSprites(world, game, ui)

    /** Ground and buildings, loaded when they are needed. */
    val pictures = Pictures()

    /** The whole world map in one small picture. */
    val overview = Texture(Gdx.files.internal("world/overview.jpg")).apply { setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }

    /** Fine grain for the ground when the camera is close. */
    private val detail = Texture(Gdx.files.internal("world/detail.png"), true).apply {
        setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
        setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat)
    }

    /** The font pictures have twice the resolution, so text stays sharp on phones. */
    val fonts: Map<String, BitmapFont> = listOf("noto-16", "noto-20", "noto-28", "noto-bold-20", "noto-bold-28").associateWith { name ->
        // The small ones share the atlas with icons and shapes, the two big ones have their own picture.
        val packed = ui.findRegion("font/$name")
        val page = packed ?: TextureRegion(Texture(Gdx.files.internal("fonts/$name.png"), true).apply { setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear) })
        BitmapFont(Gdx.files.internal("fonts/$name.fnt"), page).apply {
            setOwnsTexture(packed == null)
            setUseIntegerPositions(false)
            // Off, otherwise "[SKY]" in a name or message would be a colour and not a text.
            data.markupEnabled = false
            data.setScale(FONT_SCALE)
        }
    }
    val theme = Theme(fonts)
    val layout: BaseLayout = layoutJson.decodeFromString(BaseLayout.serializer(), Gdx.files.internal("base_layout.json").readString("UTF-8"))

    init {
        Texts.load()
    }

    fun icon(i: IconSprite): AtlasRegion = sprites.frame(i.def)

    /** An icon of the minigame, by its name in `assets-raw/siege-ui`. */
    fun siegeIcon(name: String): AtlasRegion = checkNotNull(ui.findRegion("siege/$name")) { "siege/$name fehlt" }
    fun iconDrawable(i: IconSprite) = TextureRegionDrawable(icon(i))

    /** Lays the grain over the visible ground: middle gray changes nothing, darker and brighter spots do. */
    fun drawDetail(batch: Batch, cam: OrthographicCamera) {
        val w = cam.viewportWidth * cam.zoom
        val h = cam.viewportHeight * cam.zoom
        val x = cam.position.x - w / 2
        val y = cam.position.y - h / 2
        batch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_SRC_COLOR)
        batch.draw(detail, x, y, w, h, x / DETAIL, -y / DETAIL, (x + w) / DETAIL, -(y + h) / DETAIL)
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    override fun dispose() {
        listOf(world, game, ui).forEach { it.dispose() }
        pictures.dispose()
        overview.dispose()
        detail.dispose()
        fonts.values.forEach { it.dispose() }
        theme.dispose()
    }

    companion object {
        const val FONT_SCALE = 0.5f

        /** Size of the grain picture in units. */
        private const val DETAIL = 512f
    }
}
