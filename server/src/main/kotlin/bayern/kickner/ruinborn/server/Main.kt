package bayern.kickner.ruinborn.server

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.server.db.NewerDatabaseException
import bayern.kickner.ruinborn.server.log.Logging
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.system.exitProcess

/** Exit code for a missing or invalid config or balance. systemd does not restart on it (E-35). */
const val EXIT_CONFIG = 78

/** Start: `java -jar ruinborn-server.jar --config /etc/ruinborn/config.json [--new-world]`. */
fun main(args: Array<String>) {
    val configPath = args.indexOf("--config").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) } ?: "dev/config.json"
    val cfgFile = File(configPath)
    if (cfgFile.isFile.not()) { System.err.println("Konfiguration fehlt: $configPath"); exitProcess(EXIT_CONFIG) }
    val config = runCatching { ServerConfig.load(cfgFile) }.getOrElse { System.err.println("config.json ungültig: ${it.message}"); exitProcess(EXIT_CONFIG) }
    config.problems().takeIf { it.isNotEmpty() }?.let { System.err.println("config.json: " + it.joinToString("; ")); exitProcess(EXIT_CONFIG) }
    Logging.setup(config.logLevel)
    if ("--new-world" in args) {
        val done = NewWorld.run(config, ::readlnOrNull, ::println)
        exitProcess(if (done) 0 else 2)
    }

    val (balance, problems) = BalanceFile.load(File(config.balancePath))
    if (balance == null) { KLogger.crash("Main") { "balance.json fehlerhaft:\n" + problems.joinToString("\n") }; exitProcess(EXIT_CONFIG) }

    val app = App(config, balance)
    runCatching { app.start() }.onFailure {
        if (it !is NewerDatabaseException) throw it
        KLogger.crash("Main") { "${it.message} Installiere die neuere Version oder spiele eine passende Sicherung ein." }
        exitProcess(EXIT_CONFIG)
    }
    val server = embeddedServer(CIO, port = config.port, host = config.bindHost) { app.module(this) }
    Runtime.getRuntime().addShutdownHook(Thread {
        server.stop(1_000, 5_000)
        runBlocking { app.stop() }
    })
    KLogger.info("Main") { "Ruinborn-Server lauscht auf ${config.bindHost}:${config.port}" }
    server.start(wait = true)
}
