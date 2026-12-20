package com.example.iccardbalance.export

import com.example.iccardbalance.felica.CardDump
import com.example.iccardbalance.felica.FelicaNode.Service
import com.example.iccardbalance.felica.ServiceDump
import com.example.iccardbalance.felica.SystemDump
import com.example.iccardbalance.transit.bytes
import com.example.iccardbalance.transit.historyBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class CardDataCsvTest {
    private val gateExit = bytes(0x20, 0, 0xE3, 0x3B, 0x20, 0, 0x35, 0x91, 0x18, 0x42, 0xB2, 0x00, 0, 0, 0, 0)

    private fun system(code: Int, open: List<ServiceDump> = emptyList(), locked: List<Service> = emptyList()) =
        SystemDump(code, idm = ByteArray(8) { 1 }, pmm = ByteArray(8) { 2 }, open, locked, isComplete = true)

    private fun rows(vararg systems: SystemDump): List<Map<String, String>> {
        val csv = CardDataCsv.format(CardDump(systems.toList(), commandCount = 1))
        assertTrue(csv.endsWith("\r\n"))
        val lines = csv.removeSuffix("\r\n").split("\r\n").map { it.split(",") }
        assertTrue("every row has every column", lines.all { it.size == lines[0].size })
        return lines.drop(1).map { lines[0].zip(it).toMap() }
    }

    @Test
    fun `history rows have raw and decoded values`() {
        val blocks = listOf(
            historyBlock(balance = 2_822, sequence = 4),
            historyBlock(balance = 3_000, sequence = 3),
            ByteArray(16),
        )
        val rows = rows(system(0x0003, listOf(ServiceDump(Service(0x090F), blocks))))
        assertEquals(3, rows.size)
        val newest = rows[0]
        assertEquals("0x0003", newest["system"])
        assertEquals("01 01 01 01 01 01 01 01", newest["idm"])
        assertEquals("0x090F", newest["service"])
        assertEquals("16 01 00 00 35 91 00 00 00 00 06 0B 00 00 04 00", newest["hex"])
        assertEquals("Train", newest["event"])
        assertEquals("2026-12-17", newest["date"])
        assertEquals("-178", newest["amount_yen"])
        assertEquals("2822", newest["balance_yen"])
        assertEquals("4", newest["sequence"])
        assertEquals("", rows[1]["amount_yen"]) // nothing older to compare with
        assertEquals("2", rows[2]["block"]) // unused block: raw only
        assertEquals("", rows[2]["event"])
    }

    @Test
    fun `gate rows have time and fare`() {
        val row = rows(system(0x0003, listOf(ServiceDump(Service(0x108F), listOf(gateExit))))).single()
        assertEquals(listOf("Exit", "2026-12-17", "18:42", "178"), listOf("event", "date", "time", "fare_yen").map(row::get))
    }

    @Test
    fun `locked and refused services and empty systems are listed`() {
        val rows = rows(
            system(0x0003, listOf(ServiceDump(Service(0x008B), emptyList())), listOf(Service(0x0048))),
            system(0xFE00),
        )
        assertEquals(listOf("refused", "locked", ""), rows.map { it["access"] })
        assertEquals("0xFE00", rows[2]["system"])
    }

    @Test
    fun `checksum can be recomputed from the raw columns of the file`() {
        val system = system(
            0x0003,
            listOf(ServiceDump(Service(0x090F), listOf(historyBlock(balance = 5))), ServiceDump(Service(0x008B), emptyList())),
            listOf(Service(0x0048)),
        )
        val rows = rows(system, system(0xFE00))
        val raw = rows.joinToString("") { row ->
            listOf("system", "idm", "pmm", "service", "access", "block", "hex").joinToString(",") { row.getValue(it) } + "\n"
        }
        val expected = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(setOf(expected), rows.map { it["read_sha256"] }.toSet())
        assertEquals(expected, CardDataCsv.checksum(CardDump(listOf(system, system(0xFE00)), commandCount = 99)))
    }

    @Test
    fun `checksum changes when any byte on the card changes`() {
        fun checksum(block: ByteArray) = CardDataCsv.checksum(
            CardDump(listOf(system(0x0003, listOf(ServiceDump(Service(0x008B), listOf(block))))), commandCount = 1),
        )
        assertEquals(checksum(ByteArray(16)), checksum(ByteArray(16)))
        assertNotEquals(checksum(ByteArray(16)), checksum(ByteArray(16).also { it[15] = 1 }))
    }

    @Test
    fun `other systems are not decoded as transit data`() {
        val row = rows(system(0xFE00, listOf(ServiceDump(Service(0x090F), listOf(historyBlock(balance = 5)))))).single()
        assertEquals("", row["event"])
        assertEquals("", row["content"])
    }
}
