package com.example.iccardbalance.transit

import java.time.LocalDate

/** Builds a 16-byte history block in the on-card layout documented in [HistoryRecord]. */
fun historyBlock(
    balance: Int,
    date: LocalDate = LocalDate.of(2026, 12, 17),
    processType: Int = 0x01,
    terminalType: Int = 0x16, // ticket gate
    sequence: Int = 1,
): ByteArray {
    val packedDate = ((date.year - 2000) shl 9) or (date.monthValue shl 5) or date.dayOfMonth
    return ByteArray(16).also {
        it[0] = terminalType.toByte()
        it[1] = processType.toByte()
        it[4] = (packedDate shr 8).toByte()
        it[5] = packedDate.toByte()
        it[10] = balance.toByte() // little-endian
        it[11] = (balance shr 8).toByte()
        it[13] = (sequence shr 8).toByte()
        it[14] = sequence.toByte()
    }
}

fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
