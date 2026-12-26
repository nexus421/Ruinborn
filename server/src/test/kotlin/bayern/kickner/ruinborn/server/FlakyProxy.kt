package bayern.kickner.ruinborn.server

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Bad network between the client and the server: refuses, cuts, freezes and loses answers on demand. */
class FlakyProxy(private val target: Int) : AutoCloseable {
    private val listener = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = listener.localPort

    /** `false`: nobody answers any more, like without a network. */
    @Volatile
    var up = true
        set(value) {
            field = value
            if (value.not()) cut()
        }

    /** Connections stay open, but nothing gets through. */
    @Volatile
    var frozen = false

    /** Requests with this text in the first line find no server. */
    @Volatile
    var refuse: String? = null
    val refused = AtomicInteger(0)

    /** The answer to a request with this text in its first line gets lost [loseTimes] times, although the server did the work. */
    @Volatile
    var lose: String? = null
    val loseTimes = AtomicInteger(0)

    /** Not the whole answer gets lost, the first half still arrives. */
    @Volatile
    var half = false

    /** Holds back the answer to a request with this text in its first line until [hold] is `null`. [held] tells that one is waiting. */
    @Volatile
    var hold: String? = null

    @Volatile
    var held = false

    private val open = CopyOnWriteArraySet<Socket>()

    init {
        thread(isDaemon = true, name = "flaky-accept") {
            while (listener.isClosed.not()) {
                val client = runCatching { listener.accept() }.getOrNull() ?: break
                if (up.not()) { client.kill(); continue }
                val server = runCatching { Socket("127.0.0.1", target) }.getOrNull()
                if (server == null) { client.kill(); continue }
                open += client
                open += server
                Line(client, server).start()
            }
        }
    }

    /** Cuts everything that is connected right now. */
    fun cut() = open.forEach { it.kill() }

    private fun Socket.kill() {
        runCatching { setSoLinger(true, 0); close() }
        open -= this
    }

    private inner class Line(val client: Socket, val server: Socket) {
        /** First line of the last request, the client uses a connection for several requests. */
        @Volatile
        var request = ""

        fun start() {
            thread(isDaemon = true, name = "flaky-up") { pump(client, server) { buf, n -> onRequest(String(buf, 0, n, Charsets.ISO_8859_1)) } }
            thread(isDaemon = true, name = "flaky-down") { pump(server, client, ::onAnswer) }
        }

        private fun onRequest(text: String): Int {
            if (METHODS.any { text.startsWith(it) }) request = text.substringBefore("\r\n")
            if (refuse?.let { it in request } != true) return ALL
            refused.incrementAndGet()
            return CUT
        }

        private fun onAnswer(buf: ByteArray, n: Int): Int {
            if (hold?.let { it in request } == true) {
                held = true
                while (hold != null) Thread.sleep(5)
                held = false
            }
            if (lose?.let { it in request } != true || loseTimes.getAndUpdate { (it - 1).coerceAtLeast(0) } == 0) return ALL
            return if (half) n / 2 else CUT
        }

        /** [decide] says how many bytes go on: [ALL], or that many and then the connection breaks. */
        private fun pump(from: Socket, to: Socket, decide: (ByteArray, Int) -> Int) {
            val buf = ByteArray(64 * 1024)
            runCatching {
                while (true) {
                    val n = from.getInputStream().read(buf)
                    while (frozen) Thread.sleep(5)
                    if (n < 0) break
                    val pass = decide(buf, n)
                    to.getOutputStream().write(buf, 0, if (pass == ALL) n else pass)
                    if (pass != ALL) break
                }
            }
            Thread.sleep(if (half) 50 else 0) // Lets the first half arrive before the reset.
            client.kill()
            server.kill()
        }
    }

    override fun close() {
        frozen = false
        hold = null
        listener.close()
        cut()
    }

    private companion object {
        const val ALL = -1
        const val CUT = 0
        val METHODS = listOf("GET ", "POST ", "DELETE ", "PUT ")
    }
}
