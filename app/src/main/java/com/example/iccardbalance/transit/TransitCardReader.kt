package com.example.iccardbalance.transit

import com.example.iccardbalance.felica.Felica
import com.example.iccardbalance.felica.FelicaStatusException
import com.example.iccardbalance.felica.FelicaTransport
import java.io.IOException

/** Why a card could be talked to but not read as a transit IC card. */
enum class TransitReadFailure {
    /** FeliCa card without the shared transit system (e.g. Edy, nanaco, WAON). */
    NotTransitCard,

    /** The transit system is there, but the history could not be read or is empty. */
    NoBalance,
}

class TransitCardException(val failure: TransitReadFailure) : Exception(failure.name)

/**
 * Reads the balance and recent history from a Japanese transit IC card
 * (Suica, PASMO, ICOCA and the other interoperable cards).
 *
 * Blocking: call from a background thread. Transport errors propagate as [IOException].
 */
class TransitCardReader(private val transport: FelicaTransport) {

    /**
     * @param tagIdm the IDm Android reported when it discovered the card
     * @param tagSystemCode the system code Android reported with it
     */
    @Throws(IOException::class, TransitCardException::class)
    fun read(tagIdm: ByteArray, tagSystemCode: Int): CardReading {
        val idm = findTransitSystem(tagIdm, tagSystemCode)
        val records = readHistoryBlocks(idm).mapNotNull(HistoryRecord::parse)
        if (records.isEmpty()) throw TransitCardException(TransitReadFailure.NoBalance)
        return CardReading.fromHistory(records)
    }

    /**
     * Returns the IDm to address the transit system with. A card with several
     * systems has a different IDm for each, and Android reports only the first.
     */
    private fun findTransitSystem(tagIdm: ByteArray, tagSystemCode: Int): ByteArray {
        if (tagSystemCode == SYSTEM_CODE_TRANSIT) return tagIdm

        val systems = Felica.parseRequestSystemCodeResponse(
            transport.transceive(Felica.requestSystemCodeCommand(tagIdm)),
            tagIdm,
        )
        if (SYSTEM_CODE_TRANSIT !in systems) throw TransitCardException(TransitReadFailure.NotTransitCard)
        return Felica.parsePollingResponse(transport.transceive(Felica.pollingCommand(SYSTEM_CODE_TRANSIT)))
    }

    /**
     * Reads history blocks from block 0 (newest) until the card reports there are no more
     * or [MAX_HISTORY_BLOCKS] have been read. Cards limit how many blocks one command may
     * request, so a failed multi-block read falls back to reading one block at a time.
     */
    private fun readHistoryBlocks(idm: ByteArray): List<ByteArray> {
        val blocks = ArrayList<ByteArray>(MAX_HISTORY_BLOCKS)
        var batchSize = INITIAL_BATCH_SIZE
        while (blocks.size < MAX_HISTORY_BLOCKS) {
            val first = blocks.size
            val numbers = (first until minOf(first + batchSize, MAX_HISTORY_BLOCKS)).toList()
            try {
                blocks += Felica.parseReadWithoutEncryptionResponse(
                    transport.transceive(Felica.readWithoutEncryptionCommand(idm, SERVICE_HISTORY, numbers)),
                    idm,
                    numbers.size,
                )
            } catch (e: FelicaStatusException) {
                when {
                    numbers.size > 1 -> batchSize = 1 // retry this range one block at a time
                    first == 0 -> throw TransitCardException(TransitReadFailure.NoBalance)
                    else -> break // past the last block the card keeps
                }
            }
        }
        return blocks
    }

    companion object {
        /** Shared system of the interoperable transit IC cards (共通領域). */
        const val SYSTEM_CODE_TRANSIT = 0x0003

        /** Usage history (利用履歴), readable without authentication. Newest entry is block 0. */
        const val SERVICE_HISTORY = 0x090F

        /** Cards keep the 20 most recent transactions. */
        const val MAX_HISTORY_BLOCKS = 20

        private const val INITIAL_BATCH_SIZE = 4
    }
}
