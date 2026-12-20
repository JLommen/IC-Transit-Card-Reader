package com.example.iccardbalance.felica

/**
 * Builds FeliCa command frames and parses their responses.
 *
 * Every frame is `[length][command code][payload]`, where the length byte counts
 * itself. System codes are big-endian on the wire; service codes are little-endian.
 * Only the unauthenticated commands needed to read public data are implemented.
 */
object Felica {
    const val IDM_LENGTH = 8
    const val PMM_LENGTH = 8
    const val BLOCK_SIZE = 16

    /** Largest number of blocks this implementation will request in one command. */
    const val MAX_BLOCKS_PER_READ = 15

    private const val CMD_POLLING = 0x00
    private const val RES_POLLING = 0x01
    private const val CMD_READ_WITHOUT_ENCRYPTION = 0x06
    private const val RES_READ_WITHOUT_ENCRYPTION = 0x07
    private const val CMD_SEARCH_SERVICE_CODE = 0x0A
    private const val RES_SEARCH_SERVICE_CODE = 0x0B
    private const val CMD_REQUEST_SYSTEM_CODE = 0x0C
    private const val RES_REQUEST_SYSTEM_CODE = 0x0D

    /** Polls for a card that has [systemCode]; the response carries that system's IDm. */
    fun pollingCommand(systemCode: Int): ByteArray = frame(
        CMD_POLLING,
        byteArrayOf(
            (systemCode shr 8).toByte(),
            systemCode.toByte(),
            0x00, // request code: no additional data
            0x00, // time slots: one
        ),
    )

    fun parsePollingResponse(response: ByteArray): PollingResponse {
        val body = checkFrame(response, RES_POLLING, minLength = 2 + IDM_LENGTH + PMM_LENGTH)
        return PollingResponse(
            idm = body.copyOfRange(2, 2 + IDM_LENGTH),
            pmm = body.copyOfRange(2 + IDM_LENGTH, 2 + IDM_LENGTH + PMM_LENGTH),
        )
    }

    /** Asks the card which systems it contains. */
    fun requestSystemCodeCommand(idm: ByteArray): ByteArray = frame(CMD_REQUEST_SYSTEM_CODE, checkIdm(idm))

    /** Returns the system codes listed in a Request System Code response. */
    fun parseRequestSystemCodeResponse(response: ByteArray, idm: ByteArray): List<Int> {
        val body = checkFrame(response, RES_REQUEST_SYSTEM_CODE, minLength = 2 + IDM_LENGTH + 1)
        checkIdmMatches(body, idm)
        val count = body.u8(2 + IDM_LENGTH)
        val start = 3 + IDM_LENGTH
        if (body.size < start + count * 2) throw FelicaProtocolException("System code list truncated")
        return List(count) { i -> (body.u8(start + i * 2) shl 8) or body.u8(start + i * 2 + 1) }
    }

    /** Asks what is at position [index] (counting from 0) in the system's list of areas and services. */
    fun searchServiceCodeCommand(idm: ByteArray, index: Int): ByteArray {
        require(index in 0..0xFFFF) { "Index must fit in two bytes" }
        return frame(CMD_SEARCH_SERVICE_CODE, checkIdm(idm) + byteArrayOf(index.toByte(), (index shr 8).toByte()))
    }

    /** Returns the area or service at the requested position, or null past the end of the list. */
    fun parseSearchServiceCodeResponse(response: ByteArray, idm: ByteArray): FelicaNode? {
        val body = checkFrame(response, RES_SEARCH_SERVICE_CODE, minLength = 2 + IDM_LENGTH + 2)
        checkIdmMatches(body, idm)
        val start = 2 + IDM_LENGTH
        val code = body.u16le(start)
        return when (body.size - start) {
            2 -> if (code == 0xFFFF) null else FelicaNode.Service(code)
            4 -> FelicaNode.Area(code, lastServiceCode = body.u16le(start + 2))
            else -> throw FelicaProtocolException("Unexpected service search response size ${body.size}")
        }
    }

    /** Reads [blockNumbers] (each 0..255) from one service that allows reading without authentication. */
    fun readWithoutEncryptionCommand(idm: ByteArray, serviceCode: Int, blockNumbers: List<Int>): ByteArray {
        require(blockNumbers.size in 1..MAX_BLOCKS_PER_READ) { "Can read 1..$MAX_BLOCKS_PER_READ blocks at a time" }
        require(blockNumbers.all { it in 0..255 }) { "Block numbers must fit the 2-byte block list format" }
        val payload = ArrayList<Byte>()
        payload += checkIdm(idm).toList()
        payload += 1 // number of services
        payload += serviceCode.toByte() // service code, little-endian
        payload += (serviceCode shr 8).toByte()
        payload += blockNumbers.size.toByte()
        for (block in blockNumbers) {
            payload += 0x80.toByte() // 2-byte element, access mode 0, service list index 0
            payload += block.toByte()
        }
        return frame(CMD_READ_WITHOUT_ENCRYPTION, payload.toByteArray())
    }

    /**
     * Returns the block data from a Read Without Encryption response, one array per block.
     *
     * @throws FelicaStatusException if the card reported an error (for example a block that does not exist).
     */
    fun parseReadWithoutEncryptionResponse(response: ByteArray, idm: ByteArray, expectedBlocks: Int): List<ByteArray> {
        val body = checkFrame(response, RES_READ_WITHOUT_ENCRYPTION, minLength = 2 + IDM_LENGTH + 2)
        checkIdmMatches(body, idm)
        val status1 = body.u8(2 + IDM_LENGTH)
        val status2 = body.u8(3 + IDM_LENGTH)
        if (status1 != 0) throw FelicaStatusException(status1, status2)

        val countIndex = 4 + IDM_LENGTH
        if (body.size <= countIndex) throw FelicaProtocolException("Missing block count")
        val count = body.u8(countIndex)
        if (count != expectedBlocks) throw FelicaProtocolException("Expected $expectedBlocks blocks, got $count")
        val dataStart = countIndex + 1
        if (body.size < dataStart + count * BLOCK_SIZE) throw FelicaProtocolException("Block data truncated")
        return List(count) { i -> body.copyOfRange(dataStart + i * BLOCK_SIZE, dataStart + (i + 1) * BLOCK_SIZE) }
    }

    private fun frame(commandCode: Int, payload: ByteArray): ByteArray {
        val length = 2 + payload.size
        require(length <= 0xFF) { "Frame too long" }
        return byteArrayOf(length.toByte(), commandCode.toByte()) + payload
    }

    /** Validates the length byte and response code, and returns the frame trimmed to its stated length. */
    private fun checkFrame(response: ByteArray, responseCode: Int, minLength: Int): ByteArray {
        if (response.size < 2) throw FelicaProtocolException("Response too short")
        val length = response.u8(0)
        if (length < minLength || length > response.size) {
            throw FelicaProtocolException("Bad response length $length (received ${response.size} bytes)")
        }
        val code = response.u8(1)
        if (code != responseCode) throw FelicaProtocolException("Unexpected response code 0x%02X".format(code))
        return response.copyOf(length)
    }

    private fun checkIdm(idm: ByteArray): ByteArray {
        require(idm.size == IDM_LENGTH) { "IDm must be $IDM_LENGTH bytes" }
        return idm
    }

    private fun checkIdmMatches(body: ByteArray, idm: ByteArray) {
        if (!body.copyOfRange(2, 2 + IDM_LENGTH).contentEquals(idm)) {
            throw FelicaProtocolException("Response came from a different card or system")
        }
    }
}

/** [idm] addresses the system that answered; [pmm] describes the chip and its response times. */
class PollingResponse(val idm: ByteArray, val pmm: ByteArray)

/** An entry in a system's list of contents. */
sealed interface FelicaNode {
    /** A folder that covers the services from [code] up to [lastServiceCode]. */
    data class Area(val code: Int, val lastServiceCode: Int) : FelicaNode

    /** A set of 16-byte blocks. The low 6 bits of [code] say how it may be accessed. */
    data class Service(val code: Int) : FelicaNode {
        /** True if the card allows reading it without a key. */
        val isOpen: Boolean get() = code and 1 == 1

        val type: ServiceType
            get() = when (code and 0x3F shr 1) {
                0b00100 -> ServiceType.RandomReadWrite
                0b00101 -> ServiceType.RandomReadOnly
                0b00110 -> ServiceType.CyclicReadWrite
                0b00111 -> ServiceType.CyclicReadOnly
                0b01000, 0b01001, 0b01010 -> ServiceType.PurseReadWrite
                0b01011 -> ServiceType.PurseReadOnly
                else -> ServiceType.Unknown
            }
    }
}

/** Random: fixed records. Cyclic: a log that overwrites its oldest entry. Purse: a stored amount. */
enum class ServiceType {
    RandomReadWrite, RandomReadOnly, CyclicReadWrite, CyclicReadOnly, PurseReadWrite, PurseReadOnly, Unknown
}

internal fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xFF

internal fun ByteArray.u16le(index: Int): Int = u8(index) or (u8(index + 1) shl 8)
