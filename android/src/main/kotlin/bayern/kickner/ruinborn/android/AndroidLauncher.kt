package bayern.kickner.ruinborn.android

import android.os.Build
import android.os.Bundle
import android.view.RoundedCorner
import android.view.WindowInsets
import bayern.kickner.ruinborn.BuildConfig
import bayern.kickner.ruinborn.client.LaunchOptions
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.ui.DisplayEdges
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import io.ktor.client.engine.okhttp.OkHttp

/** Android entry point: portrait, fullscreen, HTTP engine OkHttp (concept section 12). */
class AndroidLauncher : AndroidApplication() {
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
        val game = RuinbornGame({ OkHttp.create() }, LaunchOptions(serverUrl = BuildConfig.SERVER_URL.ifBlank { null }))
        window.decorView.setOnApplyWindowInsetsListener { view, insets ->
            game.displayEdges = displayEdges(insets)
            view.onApplyWindowInsets(insets)
        }
        initialize(game, config)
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
    }
}
