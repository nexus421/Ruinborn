package bayern.kickner.ruinborn.server

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.DefaultBalance
import java.io.File

/**
 * The balance file of the server (E-59). It only holds the admin's own values, everything else comes from the program,
 * so an update also brings new and improved default values.
 */
object BalanceFile {
    /** Creates an empty [file] if it is missing. Returns the complete balance or all errors found. */
    fun load(file: File): Pair<Balance?, List<String>> {
        file.absoluteFile.parentFile?.mkdirs()
        if (file.exists().not()) file.writeText("{}\n")
        // All default values of this version, only to look them up. The server never reads it.
        val reference = File(file.absoluteFile.parentFile, "${file.nameWithoutExtension}.default.json")
        runCatching { reference.writeText(DefaultBalance.JSON) }
            .onFailure { KLogger.warn("Main") { "${reference.path} nicht geschrieben: ${it.message}" } }
        return BalanceCodec.load(file.readText())
    }
}
