package com.example.iccardbalance.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class FormatTest {
    @Test
    fun `yen amounts are grouped`() {
        assertEquals("¥1,234", formatYen(1234, Locale.JAPAN))
        assertEquals("¥0", formatYen(0, Locale.JAPAN))
    }

    @Test
    fun `signed amounts use plus and a true minus sign`() {
        assertEquals("+¥3,000", formatSignedYen(3000, Locale.JAPAN))
        assertEquals("\u2212¥178", formatSignedYen(-178, Locale.JAPAN))
        assertEquals("¥0", formatSignedYen(0, Locale.JAPAN))
    }
}
