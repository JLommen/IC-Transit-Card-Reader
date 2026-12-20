package com.example.iccardbalance.transit

import com.example.iccardbalance.felica.FelicaClient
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
class TransitCardReader(transport: FelicaTransport) {
    private val client = FelicaClient(transport)

    /**
     * @param tagIdm the IDm Android reported when it discovered the card
     * @param tagSystemCode the system code Android reported with it
     */
    @Throws(IOException::class, TransitCardException::class)
    fun read(tagIdm: ByteArray, tagSystemCode: Int): CardReading {
        val idm = findTransitSystem(tagIdm, tagSystemCode)
        val records = client.readBlocks(idm, SERVICE_HISTORY, MAX_HISTORY_BLOCKS).mapNotNull(HistoryRecord::parse)
        if (records.isEmpty()) throw TransitCardException(TransitReadFailure.NoBalance)
        return CardReading.fromHistory(records)
    }

    /**
     * Returns the IDm to address the transit system with. A card with several
     * systems has a different IDm for each, and Android reports only the first.
     */
    private fun findTransitSystem(tagIdm: ByteArray, tagSystemCode: Int): ByteArray {
        if (tagSystemCode == SYSTEM_CODE_TRANSIT) return tagIdm

        if (SYSTEM_CODE_TRANSIT !in client.requestSystemCodes(tagIdm)) throw TransitCardException(TransitReadFailure.NotTransitCard)
        return client.poll(SYSTEM_CODE_TRANSIT).idm
    }

    companion object {
        /** Shared system of the interoperable transit IC cards (共通領域). */
        const val SYSTEM_CODE_TRANSIT = 0x0003

        /** Usage history (利用履歴), readable without authentication. Newest entry is block 0. */
        const val SERVICE_HISTORY = 0x090F

        /** Cards keep the 20 most recent transactions. */
        const val MAX_HISTORY_BLOCKS = 20
    }
}
