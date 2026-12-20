package com.example.iccardbalance.felica

import java.io.IOException

/**
 * Sends FeliCa commands and returns their parsed responses. It can only read: no write command exists here.
 *
 * Blocking. Transport errors propagate as [IOException].
 */
class FelicaClient(private val transport: FelicaTransport) {
    var commandCount = 0
        private set

    fun poll(systemCode: Int): PollingResponse =
        Felica.parsePollingResponse(send(Felica.pollingCommand(systemCode)))

    fun requestSystemCodes(idm: ByteArray): List<Int> =
        Felica.parseRequestSystemCodeResponse(send(Felica.requestSystemCodeCommand(idm)), idm)

    /** Returns the area or service at [index] in the system that [idm] addresses, or null past the end. */
    fun searchServiceCode(idm: ByteArray, index: Int): FelicaNode? =
        Felica.parseSearchServiceCodeResponse(send(Felica.searchServiceCodeCommand(idm, index)), idm)

    /**
     * Reads a service from block 0 until the card reports there are no more blocks or [maxBlocks]
     * have been read. Returns an empty list if the card refuses even the first block.
     *
     * Cards limit how many blocks one command may request, so a failed multi-block read falls back
     * to reading one block at a time.
     */
    fun readBlocks(idm: ByteArray, serviceCode: Int, maxBlocks: Int): List<ByteArray> {
        val blocks = ArrayList<ByteArray>()
        var batchSize = INITIAL_BATCH_SIZE
        while (blocks.size < maxBlocks) {
            val first = blocks.size
            val numbers = (first until minOf(first + batchSize, maxBlocks)).toList()
            try {
                blocks += Felica.parseReadWithoutEncryptionResponse(
                    send(Felica.readWithoutEncryptionCommand(idm, serviceCode, numbers)),
                    idm,
                    numbers.size,
                )
            } catch (_: FelicaStatusException) {
                if (numbers.size == 1) break // past the last block, or not readable at all
                batchSize = 1 // retry this range one block at a time
            }
        }
        return blocks
    }

    private fun send(command: ByteArray): ByteArray {
        commandCount++
        return transport.transceive(command)
    }

    private companion object {
        const val INITIAL_BATCH_SIZE = 4
    }
}
