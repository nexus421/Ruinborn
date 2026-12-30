package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.ROTOR
import bayern.kickner.ruinborn.client.render.gfx.drawStrip
import bayern.kickner.ruinborn.shared.Log
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.glutils.FileTextureData
import com.badlogic.gdx.utils.Disposable
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/**
 * Large pictures that are only needed now and then: ground tiles and the buildings of the base. They are decoded in the background,
 * so swiping never stutters, and disappear again once nobody has asked for them for a while.
 */
class Pictures : Disposable {
    private class Entry(var texture: Texture? = null, var lastUsed: Long = 0)

    private val entries = HashMap<String, Entry>()
    private val decoded = ConcurrentLinkedQueue<Pair<String, Pixmap>>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pictures").apply { isDaemon = true } }
    private var frame = 0L

    /** The picture, or `null` while it is still loading. Ask again in every frame it is needed in. */
    fun get(path: String): Texture? {
        val e = entries.getOrPut(path) {
            worker.execute {
                runCatching { Pixmap(Gdx.files.internal(path)) }
                    .onSuccess { decoded += path to it }
                    .onFailure { Log.error("Pictures") { "$path fehlt: ${it.message}" } }
            }
            Entry()
        }
        e.lastUsed = frame
        return e.texture
    }

    /** Once per frame: hands finished pictures to the graphics card, a few at a time, and clears up. */
    fun update() {
        frame++
        repeat(UPLOADS_PER_FRAME) {
            val (path, pixmap) = decoded.poll() ?: return@repeat
            // As file data the texture comes back by itself after Android has thrown away the graphics context.
            val texture = Texture(FileTextureData(Gdx.files.internal(path), pixmap, null, false))
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
            entries[path]?.also { it.texture = texture } ?: texture.dispose()
        }
        if (frame % CLEAR_EVERY == 0L) clear()
    }

    private fun clear() {
        val loaded = entries.entries.filter { it.value.texture != null }.sortedBy { it.value.lastUsed }
        var bytes = loaded.sumOf { size(it.value) }
        for ((path, e) in loaded) {
            if (bytes <= KEEP_BYTES || e.lastUsed > frame - CLEAR_EVERY) return
            bytes -= size(e)
            e.texture?.dispose()
            entries -= path
        }
    }

    private fun size(e: Entry): Long = e.texture?.let { it.width * it.height * 4L } ?: 0

    override fun dispose() {
        worker.shutdownNow()
        generateSequence { decoded.poll() }.forEach { it.second.dispose() }
        entries.values.forEach { it.texture?.dispose() }
        entries.clear()
    }

    private companion object {
        const val UPLOADS_PER_FRAME = 2
        const val CLEAR_EVERY = 120L

        /** Enough for the base and the visible part of the map at the same time. */
        const val KEEP_BYTES = 90L * 1024 * 1024
    }
}

/** The mark of the wind farm the blades were rendered for has this size. */
private const val ROTOR_SIZE = 1.6f

/** Turning blades of a wind turbine with the hub at (x, y). [size] as in its mark. */
fun Pictures.rotor(batch: Batch, x: Float, y: Float, size: Float, time: Float) {
    get("${ROTOR.region}.png")?.let { batch.drawStrip(it, ROTOR, x, y, time, size / ROTOR_SIZE) }
}
