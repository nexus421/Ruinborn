package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.DefaultBalance
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BalanceFileTest {
    private val dir = createTempDirectory("balance").toFile()
    private val file = File(dir, "data/balance.json")
    private val reference = File(dir, "data/balance.default.json")

    @AfterTest
    fun tearDown() { dir.deleteRecursively() }

    @Test
    fun firstStartCreatesAnEmptyFileAndTheReference() {
        assertEquals(BalanceCodec.default, BalanceFile.load(file).first)
        assertEquals("{}", file.readText().trim())
        assertEquals(DefaultBalance.JSON, reference.readText())
    }

    @Test
    fun ownValuesStayAndTheReferenceIsRenewed() {
        val own = """{ "hqMaxGap": 8 }"""
        file.parentFile.mkdirs()
        file.writeText(own)
        reference.writeText("old")
        assertEquals(BalanceCodec.default.copy(hqMaxGap = 8), BalanceFile.load(file).first)
        assertEquals(own, file.readText())
        assertEquals(DefaultBalance.JSON, reference.readText())
    }

    @Test
    fun theReferenceIsNotNeededToStart() {
        reference.mkdirs() // cannot be written
        assertEquals(BalanceCodec.default, BalanceFile.load(file).first)
    }

    @Test
    fun brokenFileIsKeptForTheAdmin() {
        file.parentFile.mkdirs()
        file.writeText("{ kaputt")
        assertNull(BalanceFile.load(file).first)
        assertEquals("{ kaputt", file.readText())
    }
}
