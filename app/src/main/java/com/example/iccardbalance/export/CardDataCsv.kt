package com.example.iccardbalance.export

import com.example.iccardbalance.felica.CardDump
import com.example.iccardbalance.felica.FelicaNode
import com.example.iccardbalance.felica.ServiceDump
import com.example.iccardbalance.felica.SystemDump
import com.example.iccardbalance.transit.GateRecord
import com.example.iccardbalance.transit.HistoryRecord
import com.example.iccardbalance.transit.TransitCardReader.Companion.SERVICE_HISTORY
import com.example.iccardbalance.transit.TransitCardReader.Companion.SYSTEM_CODE_TRANSIT
import com.example.iccardbalance.transit.TransitServices
import com.example.iccardbalance.ui.formatCode
import com.example.iccardbalance.ui.formatHex
import java.security.MessageDigest

/**
 * Writes a full card read as CSV: one row per block, plus one row for each service without readable
 * blocks. Values are the same in every language: ISO dates, plain numbers, English identifiers.
 */
object CardDataCsv {
    /** Codes get a `0x` prefix so spreadsheets don't turn `0003` into 3 or `10E3` into 10000. */
    private val COLUMNS = listOf(
        "system", "idm", "pmm", "service", "content", "type", "access", "block", "hex",
        "event", "date", "time", "amount_yen", "balance_yen", "fare_yen", "sequence",
    )
    private const val CHECKSUM_COLUMN = "read_sha256"

    /** What came from the card itself, as opposed to names and decoded values added by the app. */
    private val RAW_COLUMNS =
        listOf("system", "idm", "pmm", "service", "access", "block", "hex").map(COLUMNS::indexOf)

    /**
     * SHA-256 of everything read from the card, as lower-case hex. Reading an unchanged card again
     * gives the same value. It covers the [RAW_COLUMNS] of every row, joined by commas, with a line
     * feed after each row, so it can be recomputed from an exported file (see docs/user-experience.md).
     */
    fun checksum(dump: CardDump): String = checksum(dump.systems.flatMap(::systemRows))

    private fun checksum(rows: List<List<String>>): String {
        val raw = rows.joinToString("") { row -> RAW_COLUMNS.joinToString(",", postfix = "\n") { row[it] } }
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun format(dump: CardDump): String {
        val dataRows = dump.systems.flatMap(::systemRows)
        val checksum = checksum(dataRows)
        // Repeated on every row: a separate line for it would break programs that expect plain CSV.
        val rows = listOf(COLUMNS + CHECKSUM_COLUMN) + dataRows.map { it + checksum }
        // No value can contain a comma, quote or line break, so nothing needs quoting.
        return rows.joinToString("") { row -> row.joinToString(",", postfix = "\r\n") }
    }

    private fun systemRows(system: SystemDump): List<List<String>> {
        val ids = listOf("0x" + formatCode(system.code), formatHex(system.idm), formatHex(system.pmm))
        val open = system.openServices.flatMap { serviceRows(system.code, it) }
        val locked = system.lockedServices.map { describe(system.code, it) + "locked" }
        val rows = (open + locked).ifEmpty { listOf(emptyList()) } // still show that the system exists
        return rows.map { row -> (ids + row).let { it + List(COLUMNS.size - it.size) { "" } } }
    }

    private fun serviceRows(systemCode: Int, dump: ServiceDump): List<List<String>> {
        val service = describe(systemCode, dump.service)
        if (dump.blocks.isEmpty()) return listOf(service + "refused")
        val decoded = decode(systemCode, dump)
        return dump.blocks.mapIndexed { i, block ->
            service + listOf("open", i.toString(), formatHex(block)) + decoded[i]
        }
    }

    private fun describe(systemCode: Int, service: FelicaNode.Service): List<String> {
        val content = when (service.code.takeIf { systemCode == SYSTEM_CODE_TRANSIT }) {
            SERVICE_HISTORY -> "usage history"
            TransitServices.GATE_LOG -> "ticket gate log"
            TransitServices.SF_ENTRY -> "gate entry record"
            TransitServices.ATTRIBUTES -> "card attributes"
            else -> ""
        }
        return listOf("0x" + formatCode(service.code), content, service.type.name)
    }

    /** The columns from `event` on, for each block; empty where the layout is unknown or the block unused. */
    private fun decode(systemCode: Int, dump: ServiceDump): List<List<String>> = when {
        systemCode != SYSTEM_CODE_TRANSIT -> dump.blocks.map { emptyList() }
        dump.service.code == SERVICE_HISTORY -> {
            val records = dump.blocks.map(HistoryRecord::parse)
            records.mapIndexed { i, record ->
                if (record == null) return@mapIndexed emptyList()
                val older = records.drop(i + 1).firstNotNullOfOrNull { it }
                listOf(
                    record.kind.name,
                    record.date?.toString().orEmpty(),
                    "", // the history has no time, except for some purchases
                    older?.let { record.balance - it.balance }?.toString().orEmpty(),
                    record.balance.toString(),
                    "",
                    record.sequenceNumber.toString(),
                )
            }
        }
        dump.service.code == TransitServices.GATE_LOG -> dump.blocks.map { block ->
            val record = GateRecord.parse(block) ?: return@map emptyList()
            listOf(
                if (record.isEntry) "Entry" else "Exit",
                record.date?.toString().orEmpty(),
                record.time?.toString().orEmpty(),
                "",
                "",
                record.fare.toString(),
                "",
            )
        }
        else -> dump.blocks.map { emptyList() }
    }
}
