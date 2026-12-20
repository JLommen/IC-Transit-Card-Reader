package com.example.iccardbalance.felica

import com.example.iccardbalance.transit.FakeFelicaCard
import com.example.iccardbalance.transit.TransitCardReader
import com.example.iccardbalance.transit.bytes
import com.example.iccardbalance.transit.historyBlock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CardDumperTest {
    private val transitIdm = bytes(0x01, 0x01, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC)
    private val otherIdm = bytes(0x11, 0x01, 0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC)
    private val history = List(20) { historyBlock(balance = 1_000 + it) }
    private val services = mapOf(
        (0x0003 to 0x090F) to history,
        (0x0003 to 0x108F) to List(3) { ByteArray(16) { 0x55 } },
        (0xFE00 to 0x1317) to listOf(ByteArray(16) { 0x22 }),
    )

    private fun card(supportsSearch: Boolean = true) = FakeFelicaCard(
        systems = linkedMapOf(0x0003 to transitIdm, 0xFE00 to otherIdm),
        services = services,
        lockedServices = listOf(0x0003 to 0x0048, 0x0003 to 0x0088),
        supportsSearch = supportsSearch,
    )

    @Test
    fun `reads every open service in every system`() {
        val dump = CardDumper(card()).dump(transitIdm, 0x0003)
        assertEquals(listOf(0x0003, 0xFE00), dump.systems.map { it.code })
        val (transit, common) = dump.systems
        assertArrayEquals(transitIdm, transit.idm)
        assertArrayEquals(otherIdm, common.idm)
        assertEquals(listOf(0x090F to 20, 0x108F to 3), transit.openServices.map { it.service.code to it.blocks.size })
        assertArrayEquals(history[7], transit.openServices[0].blocks[7])
        assertEquals(listOf(0x1317 to 1), common.openServices.map { it.service.code to it.blocks.size })
        assertTrue(dump.systems.all { it.isComplete })
    }

    @Test
    fun `lists locked services without trying to read them`() {
        val transit = CardDumper(card()).dump(transitIdm, 0x0003).systems.first()
        assertEquals(listOf(0x0048, 0x0088), transit.lockedServices.map { it.code })
    }

    @Test
    fun `tries known services when the card cannot list its contents`() {
        val dump = CardDumper(card(supportsSearch = false), mapOf(0x0003 to listOf(0x008B, 0x090F))).dump(transitIdm, 0x0003)
        val (transit, common) = dump.systems
        assertFalse(transit.isComplete)
        assertEquals(listOf(0x008B to 0, 0x090F to 20), transit.openServices.map { it.service.code to it.blocks.size })
        assertTrue(common.openServices.isEmpty())
    }

    @Test(expected = IOException::class)
    fun `card removed while listing is an error, not a short dump`() {
        val card = card()
        var sent = 0
        CardDumper({ if (++sent > 2) throw IOException("Tag was lost") else card.transceive(it) }).dump(transitIdm, 0x0003)
    }

    @Test
    fun `balance read never lists services`() {
        val card = card()
        TransitCardReader(card).read(transitIdm, 0x0003)
        assertEquals(List(5) { 0x06 }, card.commandsReceived) // 20 blocks, 4 at a time
    }
}
