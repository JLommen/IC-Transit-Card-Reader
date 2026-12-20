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

    @Test
    fun `bytes and codes are upper-case hex`() {
        assertEquals("0F A0 FF", formatHex(byteArrayOf(0x0F, 0xA0.toByte(), 0xFF.toByte())))
        assertEquals("090F", formatCode(0x090F))
    }

    @Test
    fun `runs of zero blocks are grouped and data keeps its index`() {
        val zero = ByteArray(16)
        val data = ByteArray(16) { 1 }
        val groups = groupBlocks(listOf(zero, data, zero, zero, data))
        assertEquals(listOf(BlockGroup.Zeros(0, 0), BlockGroup.Zeros(2, 3)), groups.filterIsInstance<BlockGroup.Zeros>())
        assertEquals(listOf(1, 4), groups.filterIsInstance<BlockGroup.Data>().map { it.index })
    }
}
