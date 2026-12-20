package com.example.iccardbalance.transit

import com.example.iccardbalance.felica.FelicaTransport
import java.io.IOException

/**
 * A FeliCa card simulated at the frame level, implementing the commands the readers use.
 *
 * @param systems system code to IDm, in the order the card lists them
 * @param services (system code, service code) to the blocks in that service
 * @param lockedServices (system code, service code) of services that need a key
 * @param supportsSearch whether the card answers Search Service Code
 * @param maxBlocksPerRead reads asking for more blocks than this are rejected, as real cards do
 */
class FakeFelicaCard(
    private val systems: Map<Int, ByteArray>,
    private val services: Map<Pair<Int, Int>, List<ByteArray>>,
    private val maxBlocksPerRead: Int = 4,
    private val lockedServices: List<Pair<Int, Int>> = emptyList(),
    private val supportsSearch: Boolean = true,
) : FelicaTransport {
    val commandsReceived = mutableListOf<Int>()

    override fun transceive(command: ByteArray): ByteArray {
        require(command[0].toInt() and 0xFF == command.size) { "Length byte must match frame size" }
        val code = command[1].toInt() and 0xFF
        commandsReceived += code
        return when (code) {
            0x00 -> polling(command)
            0x0A -> searchServiceCode(command)
            0x0C -> requestSystemCode(command)
            0x06 -> readWithoutEncryption(command)
            else -> throw IOException("Unsupported command 0x%02X".format(code))
        }
    }

    private fun polling(command: ByteArray): ByteArray {
        val systemCode = (u8(command, 2) shl 8) or u8(command, 3)
        // A real card stays silent when it lacks the system; Android reports that as a timeout.
        val idm = systems[systemCode] ?: throw IOException("Transceive timed out")
        return frame(0x01, idm + ByteArray(8) { 0x11 })
    }

    private fun requestSystemCode(command: ByteArray): ByteArray {
        val idm = command.copyOfRange(2, 10)
        val codes = systems.keys.flatMap { listOf((it shr 8).toByte(), it.toByte()) }
        return frame(0x0D, idm + byteArrayOf(systems.size.toByte()) + codes.toByteArray())
    }

    private fun searchServiceCode(command: ByteArray): ByteArray {
        if (!supportsSearch) throw IOException("Transceive timed out")
        val idm = command.copyOfRange(2, 10)
        val system = systems.entries.first { it.value.contentEquals(idm) }.key
        val codes = (services.keys + lockedServices).filter { it.first == system }.map { it.second }.sorted()
        val index = u8(command, 10) or (u8(command, 11) shl 8)
        if (index == 0) return frame(0x0B, idm + bytes(0x00, 0x00, 0xFE, 0xFF)) // root area
        val code = codes.getOrNull(index - 1) ?: 0xFFFF
        return frame(0x0B, idm + bytes(code and 0xFF, code shr 8))
    }

    private fun readWithoutEncryption(command: ByteArray): ByteArray {
        val idm = command.copyOfRange(2, 10)
        val system = systems.entries.firstOrNull { it.value.contentEquals(idm) }?.key
            ?: throw IOException("No system answers to this IDm")
        check(u8(command, 10) == 1) { "Fake supports one service per read" }
        val serviceCode = u8(command, 11) or (u8(command, 12) shl 8)
        val blockCount = u8(command, 13)
        val blockNumbers = List(blockCount) { i ->
            check(u8(command, 14 + i * 2) == 0x80) { "Fake supports 2-byte block elements only" }
            u8(command, 15 + i * 2)
        }
        val blocks = services[system to serviceCode]
        if (blocks == null || blockCount > maxBlocksPerRead || blockNumbers.any { it >= blocks.size }) {
            return frame(0x07, idm + bytes(0x01, 0xA8)) // status error, no block data
        }
        val data = blockNumbers.map { blocks[it] }.reduce(ByteArray::plus)
        return frame(0x07, idm + bytes(0x00, 0x00, blockCount) + data)
    }

    private fun frame(code: Int, payload: ByteArray) = byteArrayOf((payload.size + 2).toByte(), code.toByte()) + payload

    private fun u8(a: ByteArray, i: Int) = a[i].toInt() and 0xFF
}
