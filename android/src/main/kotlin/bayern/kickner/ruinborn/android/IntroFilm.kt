package bayern.kickner.ruinborn.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.TextView
import bayern.kickner.ruinborn.client.IntroOnce
import bayern.kickner.ruinborn.client.KeyValueStore
import java.util.Properties

/**
 * The intro film before the very first login (E-147). It lies on top of the game, which loads behind it in the meantime. It ends by itself or with a tap
 * on "Überspringen", then [onEnd] takes it away. Whatever goes wrong with it leads straight to the game.
 */
@SuppressLint("ViewConstructor")
class IntroFilm(context: Context, private val onEnd: (IntroFilm) -> Unit) : FrameLayout(context), TextureView.SurfaceTextureListener {
    private val picture = TextureView(context).also { it.surfaceTextureListener = this }
    private var player: MediaPlayer? = null
    private var ready = false
    private var over = false

    init {
        val dp = resources.displayMetrics.density
        val skip = TextView(context).apply {
            text = context.assets.open(TEXTS).reader().use { Properties().apply { load(it) } }.getProperty("intro.skip")
            setTextColor(Color.WHITE)
            textSize = 16f
            setShadowLayer(6f, 0f, 1f, Color.BLACK)
            val pad = (20 * dp).toInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener { end() }
        }
        setBackgroundColor(Color.BLACK)
        keepScreenOn = true
        // Nothing of the game behind it can be tapped.
        isClickable = true
        addView(picture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(skip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { bottomMargin = (24 * dp).toInt() })
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        val film = MediaPlayer()
        player = film
        runCatching {
            context.assets.openFd(FILM).use { film.setDataSource(it) }
            film.setSurface(Surface(surface))
            film.setOnVideoSizeChangedListener { _, w, h -> fill(w, h) }
            film.setOnPreparedListener {
                ready = true
                it.start()
            }
            film.setOnCompletionListener { end() }
            film.setOnErrorListener { _, _, _ -> end(); true }
            film.prepareAsync()
        }.onFailure { end() }
    }

    /** As large as the display, what does not fit is cut off on both sides. */
    private fun fill(w: Int, h: Int) {
        if (w <= 0 || h <= 0 || picture.width == 0 || picture.height == 0) return
        val sx = picture.width.toFloat() / w
        val sy = picture.height.toFloat() / h
        val k = maxOf(sx, sy)
        picture.setTransform(Matrix().apply { setScale(k / sx, k / sy, picture.width / 2f, picture.height / 2f) })
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = player?.let { fill(it.videoWidth, it.videoHeight) } ?: Unit
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    /** While something else is in front of the app. */
    fun pause() {
        if (ready) player?.pause()
    }

    fun resume() {
        if (ready) player?.start()
    }

    /** For good. The last picture fades into the login screen. */
    fun end() {
        if (over) return
        over = true
        ready = false
        player?.release()
        player = null
        animate().alpha(0f).setDuration(FADE_MS).withEndAction { onEnd(this) }
    }

    companion object {
        /** In `android/src/main/assets`, rendered by `tools/film`. Without it the game starts as before. */
        private const val FILM = "intro.mp4"
        private const val TEXTS = "i18n/strings.properties"
        private const val FADE_MS = 350L

        /** Whether the film is there and wanted. From then on it counts as seen. */
        fun due(context: Context): Boolean {
            val prefs = context.getSharedPreferences("ruinborn", Context.MODE_PRIVATE)
            val once = IntroOnce(object : KeyValueStore {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String?) = prefs.edit().putString(key, value).apply()
            })
            return (once.wanted && context.assets.list("").orEmpty().contains(FILM)).also { if (it) once.seen() }
        }
    }
}
