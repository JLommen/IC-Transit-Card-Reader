package com.example.iccardbalance.transit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class GateRecordTest {
    private val exit = bytes(0x20, 0, 0xE3, 0x3B, 0x20, 0, 0x35, 0x91, 0x18, 0x42, 0xB2, 0x00, 0, 0, 0, 0)

    @Test
    fun `decodes exit with time and fare`() {
        assertEquals(
            GateRecord(isEntry = false, LocalDate.of(2026, 12, 17), LocalTime.of(18, 42), fare = 178),
            GateRecord.parse(exit),
        )
    }

    @Test
    fun `top bit means entry`() {
        assertEquals(true, GateRecord.parse(exit.copyOf().also { it[0] = 0xA0.toByte() })!!.isEntry)
    }

    @Test
    fun `impossible time becomes null`() {
        assertNull(GateRecord.parse(exit.copyOf().also { it[8] = 0x25 })!!.time)
        assertNull(GateRecord.parse(exit.copyOf().also { it[8] = 0x1A })!!.time)
    }

    @Test
    fun `all-zero block is unused`() {
        assertNull(GateRecord.parse(ByteArray(16)))
    }
}
