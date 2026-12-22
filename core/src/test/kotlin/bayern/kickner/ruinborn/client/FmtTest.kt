package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.ui.Fmt
import kotlin.test.Test
import kotlin.test.assertEquals

class FmtTest {
    @Test
    fun wholeNumbersHaveNoDecimals() {
        assertEquals("24", Fmt.num(24.0))
        assertEquals("1,5", Fmt.num(1.5))
    }
}
