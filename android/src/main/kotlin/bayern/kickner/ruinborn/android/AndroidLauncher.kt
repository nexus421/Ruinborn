package bayern.kickner.ruinborn.android

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.RoundedCorner
import android.view.ViewGroup
import android.view.WindowInsets
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import bayern.kickner.ruinborn.BuildConfig
import bayern.kickner.ruinborn.client.FramePace
import bayern.kickner.ruinborn.client.LaunchOptions
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.ui.DisplayEdges
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit

/** Android entry point: portrait, fullscreen, HTTP engine OkHttp (concept section 12). */
class AndroidLauncher : AndroidApplication() {
    /** The intro film, only at the very first start (E-147). */
    private var film: IntroFilm? = null

    /** Messages when troops come home (E-172). */
    private val alarms by lazy { HomeAlarms(this) }

    /** Since Android 13 the back gesture comes this way, before that as a key. */
    private var back: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val config = AndroidApplicationConfiguration().apply {
            useImmersiveMode = true
            // The world fills the whole display. The game keeps its bars away from the hidden edges itself (E-60).
            renderUnderCutout = true
            useAccelerometer = false
            useCompass = false
            useGyroscope = false
        }
        val game = RuinbornGame(::engine, LaunchOptions(serverUrl = BuildConfig.SERVER_URL.ifBlank { null }), ::share)
        game.homeMessages = alarms
        window.decorView.setOnApplyWindowInsetsListener { view, insets ->
            game.displayEdges = displayEdges(insets)
            view.onApplyWindowInsets(insets)
        }
        // The game draws 60 pictures per second at most (FramePace). A display that knows it can slow down as well, that saves the most.
        window.attributes = window.attributes.apply { preferredRefreshRate = FramePace.RATE.toFloat() }
        initialize(game, config)
        if (IntroFilm.due(this)) show(IntroFilm(this, ::remove))
    }

    private fun show(film: IntroFilm) {
        this.film = film
        addContentView(film, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            back = OnBackInvokedCallback { film.end() }.also { onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, it) }
        }
    }

    private fun remove(film: IntroFilm) {
        this.film = null
        (film.parent as? ViewGroup)?.removeView(film)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) (back as? OnBackInvokedCallback)?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
        back = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val shown = film
        if (shown == null || event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) shown.end()
        return true
    }

    override fun onPause() {
        film?.pause()
        alarms.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        film?.resume()
        alarms.onResume()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        alarms.onAnswer(requestCode)
    }

    /** Whoever leaves the app during the film has seen enough. But Android may also build the window anew, after a restart of the phone even right after the first start. */
    override fun onStop() {
        film?.let {
            if (isChangingConfigurations) IntroFilm.again(this)
            it.end()
        }
        super.onStop()
    }

    /** Ktor cannot send pings with OkHttp, so OkHttp does it itself. Without them nobody would notice a dead connection (E-76). */
    private fun engine() = OkHttp.create { config { pingInterval(PING_SECONDS, TimeUnit.SECONDS) } }

    private fun share(text: String) = runOnUiThread {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null))
    }

    /** Android knows cutouts since 9 and corner radii since 12. Before that, a common radius is assumed. */
    private fun displayEdges(insets: WindowInsets): DisplayEdges {
        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) insets.displayCutout else null
        val assumed = (ASSUMED_CORNER_DP * resources.displayMetrics.density).toInt()
        fun corner(left: Int, right: Int): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) maxOf(insets.getRoundedCorner(left)?.radius ?: 0, insets.getRoundedCorner(right)?.radius ?: 0) else assumed
        return DisplayEdges(
            cutoutTop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cutout?.safeInsetTop ?: 0 else 0,
            cutoutBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cutout?.safeInsetBottom ?: 0 else 0,
            cornerTop = corner(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT),
            cornerBottom = corner(RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT),
        )
    }

    private companion object {
        const val ASSUMED_CORNER_DP = 24
        const val PING_SECONDS = 30L
    }
}
