package com.example.iccardbalance.transit

import com.example.iccardbalance.transit.TransitCardReader.Companion.MAX_HISTORY_BLOCKS
import com.example.iccardbalance.transit.TransitCardReader.Companion.SERVICE_HISTORY
import com.example.iccardbalance.transit.TransitCardReader.Companion.SYSTEM_CODE_TRANSIT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class TransitCardReaderTest {
    private val transitIdm = bytes(0x01, 0x01, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC)
    private val otherIdm = bytes(0x11, 0x01, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC)

    /** Newest first: a fare, a purchase, a charge, and the oldest entry. */
    private val history = listOf(
        historyBlock(balance = 2_822, processType = 0x01, sequence = 4),
        historyBlock(balance = 3_000, processType = 0x46, terminalType = 0xC7, sequence = 3),
        historyBlock(balance = 3_150, processType = 0x02, terminalType = 0x08, sequence = 2, date = LocalDate.of(2026, 12, 16)),
        historyBlock(balance = 150, processType = 0x01, sequence = 1, date = LocalDate.of(2026, 12, 15)),
    )

    private fun transitCard(blocks: List<ByteArray> = history, maxBlocksPerRead: Int = 4) = FakeFelicaCard(
        systems = mapOf(SYSTEM_CODE_TRANSIT to transitIdm),
        services = mapOf((SYSTEM_CODE_TRANSIT to SERVICE_HISTORY) to blocks),
        maxBlocksPerRead = maxBlocksPerRead,
    )

    @Test
    fun `balance comes from the newest record`() {
        val reading = TransitCardReader(transitCard()).read(transitIdm, SYSTEM_CODE_TRANSIT)
        assertEquals(2_822, reading.balance)
    }

    @Test
    fun `amounts are differences between consecutive balances`() {
        val reading = TransitCardReader(transitCard()).read(transitIdm, SYSTEM_CODE_TRANSIT)
        assertEquals(listOf(-178, -150, 3_000, null), reading.transactions.map { it.amount })
        assertEquals(
            listOf(TransactionKind.Train, TransactionKind.Purchase, TransactionKind.Charge, TransactionKind.Train),
            reading.transactions.map { it.kind },
        )
        assertEquals(LocalDate.of(2026, 12, 16), reading.transactions[2].date)
    }

    @Test
    fun `stops at the end of a short history`() {
        val card = transitCard()
        val reading = TransitCardReader(card).read(transitIdm, SYSTEM_CODE_TRANSIT)
        assertEquals(4, reading.transactions.size)
    }

    @Test
    fun `reads a full history of 20 blocks and no more`() {
        // Spending 100 per ride: each older entry has 100 more on the card.
        val blocks = List(MAX_HISTORY_BLOCKS + 5) { i -> historyBlock(balance = 8_000 + i * 100, sequence = 100 - i) }
        val reading = TransitCardReader(transitCard(blocks)).read(transitIdm, SYSTEM_CODE_TRANSIT)
        assertEquals(MAX_HISTORY_BLOCKS, reading.transactions.size)
        assertEquals(8_000, reading.balance)
        // The card has older blocks, but they aren't read, so the oldest shown entry has no amount.
        assertNull(reading.transactions.last().amount)
        assertEquals(-100, reading.transactions[MAX_HISTORY_BLOCKS - 2].amount)
    }

    @Test
    fun `falls back to single-block reads when the card limits batch size`() {
        val reading = TransitCardReader(transitCard(maxBlocksPerRead = 1)).read(transitIdm, SYSTEM_CODE_TRANSIT)
        assertEquals(2_822, reading.balance)
        assertEquals(4, reading.transactions.size)
    }

    @Test
    fun `skips unused zero blocks`() {
        val reading = TransitCardReader(transitCard(history + listOf(ByteArray(16), ByteArray(16))))
            .read(transitIdm, SYSTEM_CODE_TRANSIT)
        assertEquals(4, reading.transactions.size)
        assertNull(reading.transactions.last().amount)
    }

    @Test
    fun `finds the transit system on a multi-system card`() {
        val card = FakeFelicaCard(
            systems = linkedMapOf(0xFE00 to otherIdm, SYSTEM_CODE_TRANSIT to transitIdm),
            services = mapOf((SYSTEM_CODE_TRANSIT to SERVICE_HISTORY) to history),
        )
        // Android reports the first system's IDm and code.
        val reading = TransitCardReader(card).read(otherIdm, 0xFE00)
        assertEquals(2_822, reading.balance)
        assertEquals(listOf(0x0C, 0x00), card.commandsReceived.take(2)) // request system codes, then poll
    }

    @Test
    fun `card without the transit system is not a transit card`() {
        val card = FakeFelicaCard(systems = mapOf(0xFE00 to otherIdm), services = emptyMap())
        assertFailure(TransitReadFailure.NotTransitCard) { TransitCardReader(card).read(otherIdm, 0xFE00) }
        assertFalse(0x06 in card.commandsReceived)
    }

    @Test
    fun `empty history means no balance`() {
        assertFailure(TransitReadFailure.NoBalance) {
            TransitCardReader(transitCard(blocks = emptyList())).read(transitIdm, SYSTEM_CODE_TRANSIT)
        }
    }

    @Test
    fun `all-zero history means no balance`() {
        assertFailure(TransitReadFailure.NoBalance) {
            TransitCardReader(transitCard(blocks = List(3) { ByteArray(16) })).read(transitIdm, SYSTEM_CODE_TRANSIT)
        }
    }

    @Test(expected = IOException::class)
    fun `transport errors propagate`() {
        TransitCardReader { throw IOException("Tag was lost") }.read(transitIdm, SYSTEM_CODE_TRANSIT)
    }

    private fun assertFailure(expected: TransitReadFailure, block: () -> Unit) {
        try {
            block()
            fail("Expected $expected")
        } catch (e: TransitCardException) {
            assertEquals(expected, e.failure)
        }
    }
}
