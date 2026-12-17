package com.example.iccardbalance.transit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HistoryRecordTest {
    @Test
    fun `decodes date, little-endian balance, and sequence`() {
        val record = HistoryRecord.parse(historyBlock(balance = 12_345, date = LocalDate.of(2026, 12, 17), sequence = 0x0102))!!
        assertEquals(LocalDate.of(2026, 12, 17), record.date)
        assertEquals(12_345, record.balance)
        assertEquals(0x0102, record.sequenceNumber)
    }

    @Test
    fun `decodes a known on-card date encoding`() {
        // 0x3591 = year 26, month 12, day 17
        val block = historyBlock(balance = 0).also { it[4] = 0x35; it[5] = 0x91.toByte() }
        assertEquals(LocalDate.of(2026, 12, 17), HistoryRecord.parse(block)!!.date)
    }

    @Test
    fun `balance uses both bytes little-endian`() {
        val block = ByteArray(16).also { it[1] = 0x01; it[10] = 0xD2.toByte(); it[11] = 0x04 }
        assertEquals(1234, HistoryRecord.parse(block)!!.balance)
    }

    @Test
    fun `all-zero block is unused`() {
        assertNull(HistoryRecord.parse(ByteArray(16)))
    }

    @Test
    fun `impossible date becomes null without failing the record`() {
        val block = historyBlock(balance = 500).also { it[4] = 0x35; it[5] = 0xA0.toByte() } // month 13, day 0
        val record = HistoryRecord.parse(block)!!
        assertNull(record.date)
        assertEquals(500, record.balance)
    }

    @Test
    fun `kinds from process and terminal type`() {
        assertEquals(TransactionKind.Train, TransactionKind.of(terminalType = 0x16, processType = 0x01))
        assertEquals(TransactionKind.Bus, TransactionKind.of(terminalType = 0x05, processType = 0x01))
        assertEquals(TransactionKind.Bus, TransactionKind.of(terminalType = 0x05, processType = 0x0D))
        assertEquals(TransactionKind.Charge, TransactionKind.of(terminalType = 0x08, processType = 0x02))
        assertEquals(TransactionKind.Purchase, TransactionKind.of(terminalType = 0xC7, processType = 0x46))
        assertEquals(TransactionKind.Purchase, TransactionKind.of(terminalType = 0xC7, processType = 0xC6)) // with cash
        assertEquals(TransactionKind.CardIssued, TransactionKind.of(terminalType = 0x12, processType = 0x07))
        assertEquals(TransactionKind.Other, TransactionKind.of(terminalType = 0x16, processType = 0x7E))
    }
}
