package com.example.iccardbalance.transit

import com.example.iccardbalance.felica.Felica
import com.example.iccardbalance.felica.u16le
import com.example.iccardbalance.felica.u8
import java.time.LocalDate
import java.time.LocalTime

/**
 * One 16-byte entry from the ticket gate log (`108F`), which keeps the last few taps at gates.
 *
 * Layout, from the Metrodroid project's notes:
 * ```
 * 0      top bit set when entering, clear when leaving
 * 2-3    line and station code
 * 6-7    date, as in [HistoryRecord]
 * 8-9    hour and minute, binary-coded decimal
 * 10-11  fare in yen, LITTLE-endian
 * ```
 */
data class GateRecord(
    val isEntry: Boolean,
    val date: LocalDate?,
    val time: LocalTime?,
    val fare: Int,
) {
    companion object {
        /** Returns null for an unused (all-zero) block. */
        fun parse(block: ByteArray): GateRecord? {
            require(block.size == Felica.BLOCK_SIZE) { "Gate block must be ${Felica.BLOCK_SIZE} bytes" }
            if (block.all { it == 0.toByte() }) return null
            return GateRecord(
                isEntry = block.u8(0) and 0x80 != 0,
                date = decodeTransitDate(block, 6),
                time = decodeTime(block.u8(8), block.u8(9)),
                fare = block.u16le(10),
            )
        }

        private fun decodeTime(hour: Int, minute: Int): LocalTime? {
            val h = "%02x".format(hour).toIntOrNull() ?: return null
            val m = "%02x".format(minute).toIntOrNull() ?: return null
            return if (h < 24 && m < 60) LocalTime.of(h, m) else null
        }
    }
}
