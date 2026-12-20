package com.example.iccardbalance.transit

import com.example.iccardbalance.felica.Felica
import com.example.iccardbalance.felica.u8
import java.time.DateTimeException
import java.time.LocalDate

/**
 * One 16-byte entry from the transit history service (`090F`).
 *
 * Layout, as documented by the Japanese FeliCa reverse-engineering community:
 * ```
 * 0      terminal type        (機器種別)
 * 1      process type         (利用種別)
 * 2      payment type         (支払種別)
 * 3      entry/exit type      (入出場種別)
 * 4-5    date, big-endian:    7 bits year since 2000, 4 bits month, 5 bits day
 * 6-9    meaning depends on process type (stations, bus stop, time of purchase, ...)
 * 10-11  balance after this transaction, in yen, LITTLE-endian
 * 12     unknown
 * 13-14  sequence number, big-endian
 * 15     region
 * ```
 * Only the fields the app uses are decoded.
 */
data class HistoryRecord(
    val terminalType: Int,
    val processType: Int,
    /** Null if the card holds an impossible date. */
    val date: LocalDate?,
    val balance: Int,
    val sequenceNumber: Int,
) {
    val kind: TransactionKind get() = TransactionKind.of(terminalType, processType)

    companion object {
        /** Returns null for an unused (all-zero) block. */
        fun parse(block: ByteArray): HistoryRecord? {
            require(block.size == Felica.BLOCK_SIZE) { "History block must be ${Felica.BLOCK_SIZE} bytes" }
            if (block.all { it == 0.toByte() }) return null
            return HistoryRecord(
                terminalType = block.u8(0),
                processType = block.u8(1),
                date = decodeTransitDate(block, 4),
                balance = block.u8(10) or (block.u8(11) shl 8),
                sequenceNumber = (block.u8(13) shl 8) or block.u8(14),
            )
        }
    }
}

/** Decodes the two-byte date at [offset] (7 bits year since 2000, 4 bits month, 5 bits day), or null if impossible. */
internal fun decodeTransitDate(block: ByteArray, offset: Int): LocalDate? {
    val packed = (block.u8(offset) shl 8) or block.u8(offset + 1)
    return try {
        LocalDate.of(2000 + (packed shr 9), (packed shr 5) and 0x0F, packed and 0x1F)
    } catch (_: DateTimeException) {
        null
    }
}

/**
 * Coarse transaction category, for display only. The labels come from
 * community-documented codes and are best effort; amounts never depend on them.
 */
enum class TransactionKind {
    Train, Bus, Charge, Purchase, CardIssued, Other;

    companion object {
        private const val TERMINAL_BUS = 0x05 // on-board bus terminal (車載端末)

        fun of(terminalType: Int, processType: Int): TransactionKind {
            // The top bit marks variants such as "paid partly in cash"; the category is in the low 7 bits.
            return when (processType and 0x7F) {
                0x02, 0x14, 0x15, 0x1F, 0x48, 0x49 -> Charge // includes auto-charge at the gate
                0x0D, 0x0F -> Bus
                0x01, 0x03, 0x04, 0x05, 0x06, 0x13 -> if (terminalType == TERMINAL_BUS) Bus else Train
                0x46, 0x4A, 0x4B -> Purchase
                0x07, 0x11 -> CardIssued
                else -> if (terminalType == TERMINAL_BUS) Bus else Other
            }
        }
    }
}
