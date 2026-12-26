package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.LaunchOptions
import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.screen.UiScreen
import bayern.kickner.ruinborn.client.state.GameState
import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.backends.headless.HeadlessFiles
import com.badlogic.gdx.backends.headless.HeadlessNativesLoader
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics
import com.badlogic.gdx.backends.headless.mock.input.MockInput
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.utils.Clipboard
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Job
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.IntBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.assertTrue
import kotlin.test.fail

/** Something the app sent to the server, e.g. `POST /api/build {"plot":"HQ"}`. */
data class Sent(val method: String, val path: String, val body: String) {
    override fun toString() = "$method $path $body".trim()
}

/**
 * The real app without a window (E-79): real screens, dialogs, texts and fonts, tapped like on a phone. Only the graphics card, the
 * system around the app and the server are replaced. All tests share one app, [start] gives it a fresh state.
 */
object TestApp {
    /** A phone with 1080 × 2400 pixels. For the app that is 720 × 1600 units, no display is narrower. */
    private const val WIDTH = 1080
    private const val HEIGHT = 2400
    private const val WAIT_MS = 10_000L

    private val runnables = ConcurrentLinkedQueue<Runnable>()
    private val received = ConcurrentLinkedQueue<Sent>()

    /** What the player saw as a short message. */
    val toasts = mutableListOf<String>()

    @Volatile
    private var answer: (Sent) -> String? = { null }

    private val engine = MockEngine { r ->
        val sent = Sent(r.method.value, r.url.encodedPath, r.body.toByteArray().decodeToString())
        if (r.method != HttpMethod.Get) received += sent
        val text = answer(sent)
        if (text == null) respond("""{"code":"NOT_FOUND"}""", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
        else respond(text, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    val game: RuinbornGame

    /** Coroutines of the app that never end. */
    private val permanent: Set<Job>

    init {
        HeadlessNativesLoader.load()
        Gdx.app = fake<Application> { name, args ->
            when (name) {
                "getType" -> Application.ApplicationType.HeadlessDesktop
                "postRunnable" -> runnables.add(args[0] as Runnable).let { null }
                "getPreferences" -> preferences()
                "getClipboard" -> fake<Clipboard> { _, _ -> null }
                "error" -> System.err.println("${args[0]}: ${args[1]}").let { null }
                else -> null
            }
        }
        Gdx.files = HeadlessFiles()
        Gdx.input = MockInput()
        Gdx.graphics = object : MockGraphics() {
            override fun getWidth() = WIDTH
            override fun getHeight() = HEIGHT
            override fun getBackBufferWidth() = WIDTH
            override fun getBackBufferHeight() = HEIGHT
            override fun supportsExtension(extension: String?) = true
        }
        Gdx.gl20 = graphicsCard()
        Gdx.gl = Gdx.gl20
        game = RuinbornGame({ engine }, LaunchOptions(serverUrl = "http://localhost"))
        game.create()
        permanent = running()
    }

    /** Of the screen that is shown. */
    val stage: Stage get() = (game.shownScreen as UiScreen).stage

    /** The dialog in front. */
    val dialog: GameDialog? get() = game.openDialogs.lastOrNull()

    private fun running(): Set<Job> = game.io.coroutineContext[Job]!!.children.filter { it.isActive }.toSet()

    /** Closes everything and shows the base with [state]. [server] answers requests, `null` = not found. */
    fun start(state: GameState, server: (Sent) -> String?) {
        answer = server
        game.openDialogs.toList().forEach { it.close() }
        game.client.store.update { state }
        game.client.onToast = { toasts += it }
        showBase()
        received.clear()
        toasts.clear()
    }

    fun showBase() {
        game.showBase()
        settle()
    }

    fun showMap() {
        game.showMap()
        settle()
    }

    fun open(create: (RuinbornGame) -> GameDialog): GameDialog = create(game).show(stage).also { settle() }

    /** Runs the app until every request has its answer and all animations are over. */
    fun settle() {
        val end = System.currentTimeMillis() + WAIT_MS
        while (true) {
            generateSequence { runnables.poll() }.forEach { it.run() }
            if ((running() - permanent).isEmpty() && runnables.isEmpty()) break
            assertTrue(System.currentTimeMillis() < end, "Die App wird nicht fertig: ${running() - permanent}")
            Thread.sleep(1)
        }
        repeat(3) { stage.act(1f) }
        // Titles of dialogs get their place while drawing.
        stage.draw()
    }

    /** Commands sent since [start]. */
    val sent: List<Sent> get() = received.toList()

    // ---------------------------------------------------------------- Player

    /** Where the player can tap: the front dialog, or the screen without one. */
    private val front: Group get() = dialog ?: stage.root

    private val where: String get() = dialog?.let { it::class.simpleName } ?: "${game.shownScreen::class.simpleName}"

    /**
     * Taps [text] in the front dialog. `#` stands for any number, and a time after a comma ("Ausbauen, 5 min") need not be given. If the
     * text is there several times, [near] is a text beside the right one.
     */
    fun tap(text: String, near: String? = null) {
        val wanted = pattern(text, "(, .*)?")
        tapOneOf(front.texts().filter { wanted.matches(it.shown()) }, "„$text“", near)
    }

    /** Taps the last button with this [text], where a heading or a tab above says the same. */
    fun tapLast(text: String) = tapOneOf(front.texts().filter { it.shown() == text && it.parent is TextButton }.takeLast(1), "„$text“", null)

    /** Taps the button that belongs to [near], for buttons whose text only says how long something takes. */
    fun tapButton(near: String) = tapOneOf(front.texts().filter { it.parent is TextButton }, "Ein Knopf", near)

    private fun tapOneOf(hits: List<Label>, what: String, near: String?) {
        if (hits.isEmpty()) fail("$what fehlt in $where. Vorhanden: ${front.texts().map { it.shown() }}")
        val hit = if (near == null) hits.first() else hits.maxBy { h -> h.sharedWith(near, front) ?: fail("„$near“ fehlt in $where") }
        touch(hit)
        settle()
    }

    /** Types into the field with this [hint]. */
    fun type(hint: String, text: String) {
        val field = front.all().filterIsInstance<TextField>().firstOrNull { it.messageText == hint } ?: fail("Das Feld „$hint“ fehlt in $where")
        field.text = text
    }

    /** A finger on the middle of [actor], through the whole input handling: whatever lies on top gets the tap. */
    private fun touch(actor: Actor) {
        generateSequence(actor.parent) { it.parent }.filterIsInstance<ScrollPane>().firstOrNull()?.let { pane ->
            val p = actor.localToAscendantCoordinates(pane.actor, Vector2())
            pane.scrollTo(p.x, p.y, actor.width, actor.height, false, true)
            pane.updateVisualScroll()
            // The contents only move to their new place while drawing.
            stage.draw()
        }
        val p = stage.stageToScreenCoordinates(actor.localToStageCoordinates(Vector2(actor.width / 2, actor.height / 2)))
        stage.touchDown(p.x.toInt(), p.y.toInt(), 0, 0)
        stage.touchUp(p.x.toInt(), p.y.toInt(), 0, 0)
    }

    /** The smallest group around this actor that also contains [text], as its depth below [top]. `null` if there is none. */
    private fun Actor.sharedWith(text: String, top: Group): Int? {
        val wanted = pattern(text)
        val groups = generateSequence(parent) { if (it === top) null else it.parent }.toList()
        val hit = groups.indexOfFirst { g -> g.texts().any { wanted.containsMatchIn(it.shown()) } }
        return if (hit < 0) null else groups.size - hit
    }

    // ---------------------------------------------------------------- Replaced parts

    private inline fun <reified T> fake(crossinline answer: (name: String, args: Array<out Any?>) -> Any?): T {
        val handler = InvocationHandler { proxy: Any, m: Method, args: Array<out Any?>? ->
            when (m.name) {
                "equals" -> proxy === args!![0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "Fake ${T::class.simpleName}"
                else -> answer(m.name, args ?: emptyArray()) ?: when (m.returnType) {
                    Int::class.java -> 0
                    Boolean::class.java -> false
                    Long::class.java -> 0L
                    Float::class.java -> 0f
                    else -> null
                }
            }
        }
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java), handler) as T
    }

    /** Accepts everything and draws nothing. */
    private fun graphicsCard(): GL20 = fake { name, args ->
        when (name) {
            "glGenTexture", "glGenBuffer", "glGenFramebuffer", "glGenRenderbuffer", "glCreateShader", "glCreateProgram" -> 1
            "glCheckFramebufferStatus" -> GL20.GL_FRAMEBUFFER_COMPLETE
            "glGetShaderiv", "glGetProgramiv" -> {
                if (args[1] == GL20.GL_COMPILE_STATUS || args[1] == GL20.GL_LINK_STATUS) (args[2] as IntBuffer).put(0, 1)
                null
            }
            "glGetString", "glGetShaderInfoLog", "glGetProgramInfoLog" -> ""
            else -> null
        }
    }

    private fun preferences(): Preferences {
        val values = mutableMapOf<String, String>()
        return fake { name, args ->
            when (name) {
                "getString" -> values[args[0]] ?: args.getOrNull(1)
                "putString" -> values.put(args[0] as String, args[1] as String).let { null }
                "remove" -> values.remove(args[0]).let { null }
                else -> null
            }
        }
    }
}

/** [text] as a pattern, `#` is any number. */
fun pattern(text: String, end: String = "") = Regex(text.split("#").joinToString("[\\d.]+") { Regex.escape(it) } + end)

/** This actor and everything visible below it. */
fun Actor.all(): Sequence<Actor> = sequence {
    if (isVisible.not()) return@sequence
    yield(this@all)
    if (this@all is Group) children.toList().forEach { yieldAll(it.all()) }
}

fun Actor.texts(): List<Label> = all().filterIsInstance<Label>().filter { it.text.isNotEmpty() }.toList()

fun Label.shown(): String = text.toString()
