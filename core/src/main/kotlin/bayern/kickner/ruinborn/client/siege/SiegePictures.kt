package bayern.kickner.ruinborn.client.siege

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.render.Battlefield
import bayern.kickner.ruinborn.client.render.Labels
import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeMap
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.Zombie
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.graphics.glutils.PixmapTextureData
import com.badlogic.gdx.utils.Disposable
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One look of a zombie. [stride] = tiles it walks while its eight pictures go by, [size] of its body against a walker of one tile. */
class ZombieLook(val walk: List<AtlasRegion>, val fallen: AtlasRegion, val stride: Float, val size: Float)

/**
 * Pictures of the minigame: its own page, which is only there while somebody plays (E-153), and the landscape of the run, painted in the background.
 * Its effects and icons are on the page of the user interface.
 */
class SiegePictures(assets: Assets) : Disposable {
    private val atlas = TextureAtlas(Gdx.files.internal("atlas/siege.atlas"))
    private val sprites = assets.sprites
    val labels = Labels(assets)

    val plot = one("ground/plot")
    val wireRoad = several("wire/road", 3)
    val wireBend = several("wire/bend", 2)
    private val bases = SiegeTower.entries.map { one("tower/${it.key}/base") }
    private val heads = SiegeTower.entries.map { atlas.findRegion("tower/${it.key}/head") }

    private fun look(name: String, stride: Float, size: Float) = ZombieLook(several("zombie/$name/walk", 8), checkNotNull(atlas.findRegion("zombie/$name/die", 0) ?: atlas.findRegion("zombie/$name/die")) { "$name/die fehlt" }, stride, size)
    private val walkers = listOf("walker_a", "walker_b", "walker_c").map { look(it, 0.456f, 1.26f) }
    private val others = mapOf(
        SiegeZombie.BITER to look("biter", 0.482f, 1.16f), SiegeZombie.ARMORED to look("armored", 0.531f, 1.34f), SiegeZombie.BASHER to look("basher", 0.468f, 1.7f),
        SiegeZombie.MUTANT to look("mutant", 0.552f, 1.52f), SiegeZombie.NIGHTMARE to look("nightmare", 0.6f, 1.54f),
    )
    private val bosses = SiegeBoss.entries.associateWith { look("boss_${it.name.lowercase()}", 0.788f, 2.3f) }

    val fire = sprites.shape("siege/fire", 6).keyFrames.toList()
    val smoke = sprites.shape("siege/smoke", 5).keyFrames.toList()
    val flash: AtlasRegion = sprites.shape("siege/flash").keyFrames[0]
    val wave: AtlasRegion = sprites.shape("siege/wave").keyFrames[0]
    val fog: AtlasRegion = sprites.shape("siege/fog").keyFrames[0]
    val stains = sprites.shape("stain", Battlefield.STAINS).keyFrames.toList()
    val glow: AtlasRegion = sprites.shape("glow").keyFrames[0]
    val disc: AtlasRegion = sprites.shape("disc").keyFrames[0]
    val white = sprites.white

    private fun one(name: String): AtlasRegion = checkNotNull(atlas.findRegion(name)) { "siege: $name fehlt" }
    private fun several(name: String, n: Int): List<AtlasRegion> = atlas.findRegions(name).toList().also { check(it.size == n) { "siege: $name hat ${it.size} statt $n Bilder" } }

    fun base(t: SiegeTower): AtlasRegion = bases[t.ordinal]

    /** The part that turns, `null` for those without. */
    fun head(t: SiegeTower): AtlasRegion? = heads[t.ordinal]

    fun look(kind: SiegeZombie, boss: SiegeBoss?, id: Int): ZombieLook = when (kind) {
        SiegeZombie.WALKER -> walkers[id % walkers.size]
        SiegeZombie.BOSS -> bosses.getValue(boss ?: SiegeBoss.CALLER)
        else -> others.getValue(kind)
    }

    fun look(z: Zombie): ZombieLook = look(z.kind, z.boss, z.id)

    // ---------------------------------------------------------------- Landscape

    /** The landscape of the run, `null` until it is painted. */
    var ground: Texture? = null
        private set
    private var pixels: Pixmap? = null
    private var painting: Job? = null

    private fun forgetGround() {
        ground?.dispose()
        pixels?.dispose()
        ground = null
        pixels = null
    }

    /** Paints the landscape on all processors but the one that draws. The old one stays until the new one is there. */
    fun paintGround(scope: CoroutineScope, ui: CoroutineDispatcher, map: SiegeMap, seed: Int, hq: Int, view: SiegeView) {
        painting?.cancel()
        painting = scope.launch(Dispatchers.Default) {
            val job = coroutineContext[Job]
            val picture = paint(map, seed, hq, view)
            // Its memory is not in the hands of the garbage collector. So this always runs, also if nobody needs the picture any more.
            withContext(NonCancellable + ui) {
                // The minigame may have been closed in the meantime.
                if (job?.isActive != true || closed) return@withContext picture.dispose()
                forgetGround()
                // The pixels stay in memory: on Android the graphics card forgets its pictures in the background.
                pixels = picture
                ground = Texture(PixmapTextureData(picture, null, false, false, true)).apply { setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }
            }
        }
    }

    /** For tests: every picture that is begun. */
    internal var onPicture: (Pixmap) -> Unit = {}

    private suspend fun paint(map: SiegeMap, seed: Int, hq: Int, view: SiegeView): Pixmap {
        val picture = Pixmap(view.width, view.height, Pixmap.Format.RGB888).also(onPicture)
        // It only comes back when nobody paints any more, so the memory is not taken away from anybody.
        return runCatching { paint(picture, map, seed, hq, view) }.onFailure { picture.dispose() }.map { picture }.getOrThrow()
    }

    private suspend fun paint(picture: Pixmap, map: SiegeMap, seed: Int, hq: Int, view: SiegeView) = coroutineScope {
        val began = System.nanoTime()
        val page = async { pixels("atlas/siege.png") { w, _, colors -> PixelPage(w, colors) } }
        val soils = listOf("grass", "earth", "gravel", "asphalt").map { name -> async { pixels("siege/$name.jpg") { w, h, colors -> SoilPicture(w, h, IntArray(colors.size) { colors[it] ushr 8 }) } } }
            .awaitAll().let { (grass, earth, gravel, asphalt) -> SiegeGround.Soils(grass, earth, gravel, asphalt) }
        val landscape = SiegeLandscape(SiegeGround(soils, map, seed, view), map, seed, hq, view, page.await()) { name, i -> checkNotNull(if (i < 0) atlas.findRegion(name) else atlas.findRegion(name, i)) { "siege: $name $i fehlt" } }
        val loaded = System.nanoTime()
        val out = IntArray(view.width * view.height)
        (0 until view.height step PART).map { from ->
            async {
                val to = minOf(view.height, from + PART)
                landscape.rows(from, to, out)
                // In one go: every single access to memory outside of the virtual machine costs a lot on Android.
                val bytes = ByteArray((to - from) * view.width * 3)
                for (i in 0 until (to - from) * view.width) out[from * view.width + i].let { c -> bytes[i * 3] = (c shr 16).toByte(); bytes[i * 3 + 1] = (c shr 8).toByte(); bytes[i * 3 + 2] = c.toByte() }
                picture.pixels.duplicate().apply { position(from * view.width * 3) }.put(bytes)
            }
        }.awaitAll()
        KLogger.info("Siege") { "Landschaft ${view.width} × ${view.height}: ${(loaded - began) / 1_000_000} ms laden, ${(System.nanoTime() - loaded) / 1_000_000} ms malen" }
    }

    /** The colors of a picture file as `0xRRGGBBAA`. */
    private fun <T> pixels(file: String, use: (width: Int, height: Int, colors: IntArray) -> T): T {
        val read = Pixmap(Gdx.files.internal(file))
        val p = if (read.format == Pixmap.Format.RGBA8888) read else Pixmap(read.width, read.height, Pixmap.Format.RGBA8888).apply { blending = Pixmap.Blending.None; drawPixmap(read, 0, 0); read.dispose() }
        val colors = IntArray(p.width * p.height)
        p.pixels.duplicate().order(ByteOrder.BIG_ENDIAN).asIntBuffer().get(colors)
        return use(p.width, p.height, colors).also { p.dispose() }
    }

    private var closed = false

    override fun dispose() {
        closed = true
        painting?.cancel()
        forgetGround()
        atlas.dispose()
    }

    private companion object {
        /** Rows that are painted in one go. */
        const val PART = 64
    }
}

/** Name of its pictures. */
val SiegeTower.key: String get() = name.lowercase()
