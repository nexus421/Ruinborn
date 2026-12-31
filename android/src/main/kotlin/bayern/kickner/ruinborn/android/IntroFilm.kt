package bayern.kickner.ruinborn.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Build
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView
import bayern.kickner.ruinborn.client.IntroOnce
import bayern.kickner.ruinborn.client.KeyValueStore
import java.util.Properties

/**
 * The intro film before the very first login (E-147). It lies on top of the game, which loads behind it in the meantime. It ends by itself or with a tap
 * on the button "Überspringen" in the upper right corner, then [onEnd] takes it away. Whatever goes wrong with it leads straight to the game.
 */
@SuppressLint("ViewConstructor")
class IntroFilm(context: Context, private val onEnd: (IntroFilm) -> Unit) : FrameLayout(context), TextureView.SurfaceTextureListener {
    private val picture = TextureView(context).also { it.surfaceTextureListener = this }
    private var player: MediaPlayer? = null
    private var ready = false
    private var over = false

    private val dp = resources.displayMetrics.density
    private val skip = TextView(context)

    init {
        skip.apply {
            text = context.assets.open(TEXTS).reader().use { Properties().apply { load(it) } }.getProperty("intro.skip")
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            minHeight = (48 * dp).toInt()
            setPadding((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
            background = GradientDrawable().apply {
                cornerRadius = 24 * dp
                setColor(Color.argb(150, 0, 0, 0))
                setStroke((1 * dp).toInt(), Color.argb(150, 255, 255, 255))
            }
            setOnClickListener { end() }
        }
        setBackgroundColor(Color.BLACK)
        keepScreenOn = true
        // Nothing of the game behind it can be tapped.
        isClickable = true
        addView(picture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(skip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        place(0, 0)
    }

    /** Below the camera and the status bar, [top] and [right] are what they take away. */
    private fun place(top: Int, right: Int) {
        val gap = (16 * dp).toInt()
        skip.layoutParams = (skip.layoutParams as LayoutParams).apply { setMargins(0, top + gap, right + gap, 0) }
    }

    @Suppress("DEPRECATION")
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        var top = insets.systemWindowInsetTop
        var right = insets.systemWindowInsetRight
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) insets.displayCutout?.let {
            top = maxOf(top, it.safeInsetTop)
            right = maxOf(right, it.safeInsetRight)
        }
        place(top, right)
        return super.onApplyWindowInsets(insets)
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
        /** In `android/src/main/assets`, rendered by `tools/film/blender`. Without it the game starts as before. */
        private const val FILM = "intro.mp4"
        private const val TEXTS = "i18n/strings.properties"
        private const val FADE_MS = 350L

        /** Whether the film is there and wanted. From then on it counts as seen. */
        fun due(context: Context): Boolean = once(context).let { once -> (once.wanted && context.assets.list("").orEmpty().contains(FILM)).also { if (it) once.seen() } }

        /** It was cut off by a new window, where it begins again. */
        fun again(context: Context) = once(context).again()

        private fun once(context: Context): IntroOnce {
            val prefs = context.getSharedPreferences("ruinborn", Context.MODE_PRIVATE)
            return IntroOnce(object : KeyValueStore {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String?) = prefs.edit().putString(key, value).apply()
            })
        }
    }
}
