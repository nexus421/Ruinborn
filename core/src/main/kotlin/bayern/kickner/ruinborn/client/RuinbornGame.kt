package bayern.kickner.ruinborn.client

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.net.ApiClient
import bayern.kickner.ruinborn.client.render.BaseRenderer
import bayern.kickner.ruinborn.client.screen.BaseScreen
import bayern.kickner.ruinborn.client.screen.LoginScreen
import bayern.kickner.ruinborn.client.screen.MapScreen
import bayern.kickner.ruinborn.client.screen.SiegeScreen
import bayern.kickner.ruinborn.client.screen.UiScreen
import bayern.kickner.ruinborn.client.siege.SavedRun
import bayern.kickner.ruinborn.client.siege.SiegeDesk
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.ui.DisplayEdges
import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.SafeArea
import bayern.kickner.ruinborn.client.ui.SeenItems
import bayern.kickner.ruinborn.client.ui.Ui
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.Log
import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.scenes.scene2d.Stage
import io.ktor.client.engine.HttpClientEngine
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ktx.app.KtxGame
import ktx.app.KtxScreen
import ktx.async.KtxAsync
import ktx.async.MainDispatcher

/**
 * Launch options, mainly for testing on Linux: separate profile (several clients in parallel), automatic login,
 * start screen/dialog and a screenshot for visual checks.
 */
data class LaunchOptions(
    /** Preset of the server field (desktop `--server`, Android dev builds). `null`: last used server. */
    val serverUrl: String? = null,
    val profile: String = "",
    val autoLogin: Pair<String, String>? = null,
    val autoRegisterInvite: String? = null,
    val startScreen: String? = null,
    val startDialog: String? = null,
    val screenshot: String? = null,
    val screenshotDelaySec: Float = 4f,
    val exitAfterScreenshot: Boolean = true,
    /** Simulated cutout and rounded corners (desktop `--edges`), for visual checks. */
    val displayEdges: DisplayEdges = DisplayEdges(),
)

/** Server and token in the libGDX preferences `ruinborn` (concept section 12, E-29). */
class PrefsStore(private val prefs: Preferences) : KeyValueStore {
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) {
        if (value == null) prefs.remove(key) else prefs.putString(key, value)
        prefs.flush()
    }
}

/**
 * Main class of the client. The client decides nothing: it shows the server state, counts timers down locally
 * and sends commands (concept section 12). The HTTP engine comes from the launcher.
 */
class RuinbornGame(
    private val engine: () -> HttpClientEngine,
    val options: LaunchOptions = LaunchOptions(),
    /** Opens the share menu of the system. `null` (desktop): the text goes to the clipboard. */
    private val shareText: ((String) -> Unit)? = null,
) : KtxGame<KtxScreen>() {
    lateinit var assets: Assets
        private set
    lateinit var ui: Ui
        private set
    lateinit var client: GameClient
        private set

    /** Chosen server and the token bound to it. */
    lateinit var selection: ServerSelection
        private set

    private lateinit var prefs: KeyValueStore

    lateinit var settings: DisplaySettings
        private set

    lateinit var seenItems: SeenItems
        private set

    /** Shared by the login screen and the base view. */
    val baseRenderer by lazy { BaseRenderer(assets) }

    /** Prefill of the server field: launch option, else the last used server, else the build default. */
    val serverPrefill: String get() = options.serverUrl ?: selection.server ?: BuildInfo.SERVER_URL

    /** Where to get a new version: the APK from the server on Android, the release page on desktop. */
    val updateUrl: String?
        get() = if (Gdx.app.type == Application.ApplicationType.Android) client.state.version?.apkUrl else BuildInfo.RELEASES_URL

    /** Background work. An unexpected error is logged instead of terminating the app (on Android: the process). */
    val io = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> KLogger.error("Client") { "Fehler im Hintergrund: ${e.stackTraceToString()}" } },
    )
    val openDialogs = mutableListOf<GameDialog>()

    /** Height of the on-screen keyboard in pixels, 0 while it is closed. Dialogs stay above it. */
    var keyboardHeight = 0
        private set

    /** Upper edge of the on-screen keyboard in units of [stage], 0 while it is closed. */
    fun keyboardTop(stage: Stage): Float = stage.height * keyboardHeight / Gdx.graphics.height.coerceAtLeast(1)

    /** Hidden display edges. Set by the Android launcher on its UI thread, screens pick it up with the next frame. */
    @Volatile
    var displayEdges: DisplayEdges = options.displayEdges

    /** Set by the Android launcher. `null` (desktop): there are none, and no switch for them. */
    var homeMessages: HomeMessages? = null

    /** Whether the phone may still have something planned. After a start it may be from the time before. */
    private var homePlanned = true

    /** The server has not answered since the app was started. What was planned before is the best anybody knows. */
    private val homeUnknown: Boolean get() = client.state.loggedIn && client.state.player == null

    /** The app is left: the phone tells when somebody comes home. Whatever is recalled before is not in there any more, so nothing has to be called off. */
    private fun planHomeMessages() {
        val phone = homeMessages ?: return
        if (homeUnknown) return
        homePlanned = true
        if (settings.homeMessages && phone.allowed) phone.set(homeMessages(client.state, client.api.serverTime.now())) else phone.clear()
    }

    /** While the app is open nothing is planned. Only until the server has answered the old plan stays, the app may be left again before that. */
    private fun dropHomeMessages() {
        if (homePlanned.not() || homeUnknown) return
        homePlanned = false
        homeMessages?.clear()
    }

    /** Distance bars and dialogs keep to the display edges, in units of [stage]. */
    fun safeArea(stage: Stage): SafeArea = SafeArea.of(displayEdges, stage.height / Gdx.graphics.height.coerceAtLeast(1))

    private var elapsed = 0f
    private var shotDone = false

    override fun create() {
        KtxAsync.initiate()
        // Klogger: only logToCustom, so everything ends up in Logcat or on the console (concept section 12).
        KLogger.configure {
            minLevel = KLogger.Level.INFO
            logToCustom { level, tag, msg -> if (level >= KLogger.Level.ERROR) Gdx.app.error(tag, msg) else Gdx.app.log(tag, msg) }
        }
        Log.sink = { l, tag, msg ->
            when (l) {
                Log.Level.DEBUG -> KLogger.debug(tag) { msg }
                Log.Level.INFO -> KLogger.info(tag) { msg }
                Log.Level.WARN -> KLogger.warn(tag) { msg }
                Log.Level.ERROR -> KLogger.error(tag) { msg }
            }
        }
        assets = Assets()
        ui = Ui(assets)
        prefs = PrefsStore(Gdx.app.getPreferences("ruinborn" + options.profile.let { if (it.isBlank()) "" else "-$it" }))
        selection = ServerSelection(prefs)
        settings = DisplaySettings(prefs)
        seenItems = SeenItems(prefs)
        val stored = selection.server
        client = GameClient(
            ApiClient(engine(), stored ?: serverPrefill, BuildInfo.VERSION_CODE, clock = System::currentTimeMillis),
            io, MainDispatcher, selection,
        )
        client.onToast = { text -> (shownScreen as? UiScreen)?.toast(text) }
        client.onLoggedOut = { reason ->
            openDialogs.toList().forEach { it.close() }
            setScreen<LoginScreen>()
            reason?.let { (shownScreen as? UiScreen)?.toast(it, Palette.bad) }
        }
        client.store.listen { s ->
            dropHomeMessages()
            openDialogs.toList().forEach { it.onState(s) }
        }
        Gdx.input.setKeyboardHeightObserver(object : Input.KeyboardHeightObserver {
            override fun onKeyboardShow(height: Int) = onKeyboardHeightChanged(height)
            override fun onKeyboardHide() = onKeyboardHeightChanged(0)

            // Android reports this on its UI thread.
            override fun onKeyboardHeightChanged(height: Int) = Gdx.app.postRunnable {
                keyboardHeight = height
                openDialogs.toList().forEach { it.onKeyboardHeight() }
            }
        })
        addScreen(LoginScreen(this))
        addScreen(BaseScreen(this))
        addScreen(MapScreen(this))
        addScreen(SiegeScreen(this))
        setScreen<LoginScreen>()
        // Without a known server there is nothing to check yet: the login screen asks for it first.
        if (stored != null) io.launch { client.checkVersion() }
        val sameServer = options.serverUrl == null || options.serverUrl == stored
        if (options.autoLogin == null && sameServer && client.hasStoredSession()) {
            client.resumeSession()
            setScreen<BaseScreen>()
        }
        // Without a session nobody will answer.
        dropHomeMessages()
    }

    private var desk: SiegeDesk? = null

    /** The minigame of the player who is logged in, `null` as long as the server does not have it (E-151). */
    val siegeDesk: SiegeDesk?
        get() {
            val p = client.state.player?.takeIf { it.siege != null } ?: return null
            val account = "${client.api.baseUrl}|${p.playerId}"
            return desk?.takeIf { it.account == account } ?: SiegeDesk(account, prefs, client).also { desk = it }
        }

    /** Opens the field with this run. */
    fun showSiege(session: SiegeSession) {
        getScreen<SiegeScreen>().next = session
        setScreen<SiegeScreen>()
    }

    /**
     * Asks the server for a new run and opens it. [later] = begin at half of the own record. [isWanted] = the player still waits for it, otherwise it
     * stays under "Weiterspielen" and the field does not open by itself. [onFail] gets `null` if there was no answer.
     */
    fun beginSiege(later: Boolean, isWanted: () -> Boolean, onFail: (String?) -> Unit) {
        siegeDesk?.reporter?.begin(SiegeStartRequest(later = later), client.state.player?.siege?.record ?: 0, onFail) { if (isWanted()) showSiege(it) }
    }

    /** Another attempt of the running alarm. [onDecided] = an older one that was not reported yet has decided it, one way or the other. */
    fun beginAttempt(isWanted: () -> Boolean, onFail: (String?) -> Unit, onDecided: (SiegeEnd) -> Unit) {
        siegeDesk?.reporter?.begin(SiegeStartRequest(SiegeMode.ALARM), 0, onFail, onDecided) { if (isWanted()) showSiege(it) }
    }

    /** The horde of a running alarm. */
    fun showGate() {
        if (shownScreen !is BaseScreen) showBase()
        getScreen<BaseScreen>().showGate()
    }

    /** Plays a saved run again up to where it was left, in the background. [onDone] gets `null` if that does not work any more. */
    fun resumeSiege(saved: SavedRun, numbers: SiegeBalance, onDone: (SiegeSession?) -> Unit) {
        val store = siegeDesk?.store ?: return onDone(null)
        io.launch {
            val session = SiegeSession.resume(numbers, saved, store)
            withContext(MainDispatcher) { onDone(session) }
        }
    }

    fun showBase() = setScreen<BaseScreen>()
    fun showMap() = setScreen<MapScreen>()
    fun mapScreen(): MapScreen = getScreen()

    /** Updates the counter of "More" after the player has looked at something new. Base and map have a bar of their own each. */
    fun refreshNews() = listOf(getScreen<BaseScreen>(), mapScreen()).forEach { it.hud.refreshNews() }

    fun copy(text: String) {
        Gdx.app.clipboard.contents = text
        client.onToast(tr("common.copied"))
    }

    fun share(text: String) = shareText?.invoke(text) ?: copy(text)

    private val pace = FramePace()

    override fun render() {
        pace.begin(System.nanoTime(), settings.saver)
        assets.pictures.update()
        super.render()
        val wait = pace.waitNs(System.nanoTime(), settings.saver)
        if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt())
        elapsed += Gdx.graphics.deltaTime
        val shot = options.screenshot
        if (shot != null && shotDone.not() && elapsed >= options.screenshotDelaySec) {
            shotDone = true
            val w = Gdx.graphics.backBufferWidth
            val h = Gdx.graphics.backBufferHeight
            // createFromFrameBuffer already returns the image the right way up.
            val pixmap = Pixmap.createFromFrameBuffer(0, 0, w, h)
            PixmapIO.writePNG(Gdx.files.absolute(shot), pixmap, 0, true)
            pixmap.dispose()
            Gdx.app.log("Ruinborn", "Bildschirmfoto: $shot")
            if (options.exitAfterScreenshot) Gdx.app.exit()
        }
    }

    /** Back from the background (Android): the connection may have dropped silently, so reload state and map. */
    override fun pause() {
        super.pause()
        baseRenderer.pause()
        mapScreen().releaseLight()
        client.pause()
        planHomeMessages()
    }

    override fun resume() {
        super.resume()
        client.resume()
        dropHomeMessages()
    }

    override fun dispose() {
        super.dispose()
        client.dispose()
        io.cancel()
        baseRenderer.dispose()
        assets.dispose()
    }
}
