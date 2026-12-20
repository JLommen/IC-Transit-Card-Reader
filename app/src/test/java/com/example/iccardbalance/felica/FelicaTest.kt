package com.example.iccardbalance.felica

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class FelicaTest {
    private val idm = bytes(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)

    @Test
    fun `polling command puts system code big-endian`() {
        assertArrayEquals(bytes(0x06, 0x00, 0x00, 0x03, 0x00, 0x00), Felica.pollingCommand(0x0003))
    }

    @Test
    fun `polling response yields IDm and PMm`() {
        val pmm = ByteArray(8) { (it + 0x20).toByte() }
        val response = Felica.parsePollingResponse(bytes(0x12, 0x01) + idm + pmm)
        assertArrayEquals(idm, response.idm)
        assertArrayEquals(pmm, response.pmm)
    }

    @Test
    fun `read command puts service code little-endian and uses 2-byte block elements`() {
        val expected = bytes(0x12, 0x06) + idm + bytes(0x01, 0x0F, 0x09, 0x02, 0x80, 0x00, 0x80, 0x01)
        assertArrayEquals(expected, Felica.readWithoutEncryptionCommand(idm, 0x090F, listOf(0, 1)))
    }

    @Test
    fun `read response is split into 16-byte blocks`() {
        val block0 = ByteArray(16) { it.toByte() }
        val block1 = ByteArray(16) { (it + 100).toByte() }
        val response = bytes(0x2D, 0x07) + idm + bytes(0x00, 0x00, 0x02) + block0 + block1
        val blocks = Felica.parseReadWithoutEncryptionResponse(response, idm, expectedBlocks = 2)
        assertEquals(2, blocks.size)
        assertArrayEquals(block0, blocks[0])
        assertArrayEquals(block1, blocks[1])
    }

    @Test
    fun `read response with error status throws status exception`() {
        val response = bytes(0x0C, 0x07) + idm + bytes(0x01, 0xA8)
        val e = assertThrowsExactly<FelicaStatusException> {
            Felica.parseReadWithoutEncryptionResponse(response, idm, expectedBlocks = 1)
        }
        assertEquals(0x01, e.status1)
        assertEquals(0xA8, e.status2)
    }

    @Test
    fun `response from a different IDm is rejected`() {
        val other = idm.copyOf().also { it[7] = 0x7F }
        val response = bytes(0x1D, 0x07) + other + bytes(0x00, 0x00, 0x01) + ByteArray(16)
        assertThrowsExactly<FelicaProtocolException> {
            Felica.parseReadWithoutEncryptionResponse(response, idm, expectedBlocks = 1)
        }
    }

    @Test
    fun `truncated response is rejected`() {
        val response = bytes(0x1D, 0x07) + idm + bytes(0x00, 0x00, 0x01) // claims 29 bytes, has 13
        assertThrowsExactly<FelicaProtocolException> {
            Felica.parseReadWithoutEncryptionResponse(response, idm, expectedBlocks = 1)
        }
    }

    @Test
    fun `request system code response lists codes big-endian`() {
        val response = bytes(0x0F, 0x0D) + idm + bytes(0x02, 0xFE, 0x00, 0x00, 0x03)
        assertEquals(listOf(0xFE00, 0x0003), Felica.parseRequestSystemCodeResponse(response, idm))
    }

    @Test
    fun `search service code command puts index little-endian`() {
        assertArrayEquals(
            bytes(0x0C, 0x0A) + idm + bytes(0x02, 0x01),
            Felica.searchServiceCodeCommand(idm, 0x0102),
        )
    }

    @Test
    fun `search service code response is an area, a service, or the end`() {
        fun parse(vararg payload: Int) =
            Felica.parseSearchServiceCodeResponse(bytes(10 + payload.size, 0x0B) + idm + bytes(*payload), idm)
        assertEquals(FelicaNode.Area(0x0000, 0xFFFE), parse(0x00, 0x00, 0xFE, 0xFF))
        assertEquals(FelicaNode.Service(0x090F), parse(0x0F, 0x09))
        assertEquals(null, parse(0xFF, 0xFF))
    }

    @Test
    fun `service code low bits give type and whether a key is needed`() {
        val history = FelicaNode.Service(0x090F)
        assertEquals(ServiceType.CyclicReadOnly, history.type)
        assertEquals(true, history.isOpen)
        val locked = FelicaNode.Service(0x0048)
        assertEquals(ServiceType.RandomReadWrite, locked.type)
        assertEquals(false, locked.isOpen)
        assertEquals(ServiceType.RandomReadOnly, FelicaNode.Service(0x008B).type)
        assertEquals(ServiceType.PurseReadWrite, FelicaNode.Service(0x0054).type)
        assertEquals(ServiceType.PurseReadOnly, FelicaNode.Service(0x1317).type)
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private inline fun <reified T : Throwable> assertThrowsExactly(block: () -> Unit): T {
        try {
            block()
        } catch (t: Throwable) {
            if (t::class == T::class) return t as T
            throw AssertionError("Expected ${T::class.simpleName}, got ${t::class.simpleName}", t)
        }
        throw AssertionError("Expected ${T::class.simpleName}, nothing was thrown")
    }
}
