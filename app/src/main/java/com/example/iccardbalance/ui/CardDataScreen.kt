package com.example.iccardbalance.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.iccardbalance.CardDataResult
import com.example.iccardbalance.NfcAvailability
import com.example.iccardbalance.R
import com.example.iccardbalance.Screen
import com.example.iccardbalance.UiState
import com.example.iccardbalance.felica.CardDump
import com.example.iccardbalance.felica.FelicaNode
import com.example.iccardbalance.felica.ServiceDump
import com.example.iccardbalance.felica.ServiceType
import com.example.iccardbalance.felica.SystemDump
import com.example.iccardbalance.transit.GateRecord
import com.example.iccardbalance.transit.HistoryRecord
import com.example.iccardbalance.transit.TransitCardReader.Companion.SERVICE_HISTORY
import com.example.iccardbalance.transit.TransitCardReader.Companion.SYSTEM_CODE_TRANSIT
import com.example.iccardbalance.transit.TransitServices
import com.example.iccardbalance.ui.theme.IcCardBalanceTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Everything the card reveals without a key, as raw bytes, with a plain reading where the layout is known. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardDataScreen(
    state: UiState,
    onOpenNfcSettings: () -> Unit,
    onBack: () -> Unit,
    onExport: (readAt: LocalDateTime) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.card_data_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
                actions = {
                    state.cardData?.let { result ->
                        TextButton(onClick = { onExport(result.readAt) }) { Text(stringResource(R.string.export_csv)) }
                    }
                },
            )
        },
    ) { innerPadding ->
        val result = state.cardData
        val direction = LocalLayoutDirection.current
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(direction) + 16.dp,
                end = innerPadding.calculateEndPadding(direction) + 16.dp,
                top = innerPadding.calculateTopPadding() + 16.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                StatusArea(
                    state,
                    hasResult = result != null,
                    firstPrompt = R.string.prompt_tap_card_data,
                    readingMessage = R.string.status_reading_card_data,
                    onOpenNfcSettings,
                )
            }
            if (result != null && state.nfc != NfcAvailability.Unavailable) {
                item {
                    Secondary(
                        stringResource(
                            R.string.card_data_summary,
                            formatReadAt(result.readAt),
                            result.dump.commandCount,
                            result.durationMs / 1000.0,
                        ),
                    )
                }
                item {
                    Column {
                        Secondary(stringResource(R.string.checksum_label))
                        SelectionContainer { Text(result.sha256, style = hexStyle()) } // can be copied
                    }
                }
                result.dump.systems.forEach { system(it) }
            }
        }
    }
}

private fun LazyListScope.system(system: SystemDump) {
    item {
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.system_heading, formatCode(system.code)),
                style = MaterialTheme.typography.headlineSmall,
            )
            system.nameRes()?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge) }
            Text(stringResource(R.string.system_ids, formatHex(system.idm), formatHex(system.pmm)), style = hexStyle())
            if (!system.isComplete) Secondary(stringResource(R.string.system_incomplete))
            if (system.openServices.isEmpty()) Secondary(stringResource(R.string.no_open_services))
        }
    }
    system.openServices.forEach { dump ->
        item { ServiceHeading(system.code, dump) }
        items(groupBlocks(dump.blocks)) { group -> BlockRow(system.code, dump.service.code, group) }
    }
    if (system.lockedServices.isNotEmpty()) {
        item {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.locked_services, system.lockedServices.size),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(system.lockedServices.joinToString(" ") { formatCode(it.code) }, style = hexStyle())
            }
        }
    }
}

@Composable
private fun ServiceHeading(systemCode: Int, dump: ServiceDump) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 4.dp))
        Text(
            stringResource(
                R.string.service_heading,
                formatCode(dump.service.code),
                stringResource(serviceNameRes(systemCode, dump.service.code)),
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Secondary(stringResource(dump.service.type.labelRes()))
        if (dump.blocks.isEmpty()) Secondary(stringResource(R.string.service_unreadable))
    }
}

@Composable
private fun BlockRow(systemCode: Int, serviceCode: Int, group: BlockGroup) {
    when (group) {
        is BlockGroup.Zeros -> Secondary(
            if (group.first == group.last) {
                stringResource(R.string.empty_block, group.first)
            } else {
                stringResource(R.string.empty_blocks, group.first, group.last)
            },
        )
        is BlockGroup.Data -> Row {
            Text(group.index.toString(), style = hexStyle(), modifier = Modifier.width(28.dp))
            Column {
                Text(formatHex(group.bytes), style = hexStyle())
                decode(systemCode, serviceCode, group.bytes)?.let { Secondary(it) }
            }
        }
    }
}

/** Describes a block in words if its layout is known. */
@Composable
private fun decode(systemCode: Int, serviceCode: Int, block: ByteArray): String? {
    if (systemCode != SYSTEM_CODE_TRANSIT) return null
    return when (serviceCode) {
        SERVICE_HISTORY -> HistoryRecord.parse(block)?.let {
            stringResource(
                R.string.decoded_history,
                stringResource(it.kind.labelRes()),
                dateText(it.date),
                formatYen(it.balance),
                it.sequenceNumber,
            )
        }
        TransitServices.GATE_LOG -> GateRecord.parse(block)?.let {
            val time = it.time?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            stringResource(
                R.string.decoded_gate,
                stringResource(if (it.isEntry) R.string.gate_entry else R.string.gate_exit),
                listOfNotNull(dateText(it.date), time).joinToString(" "),
                formatYen(it.fare),
            )
        }
        else -> null
    }
}

@Composable
private fun dateText(date: LocalDate?): String =
    date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: stringResource(R.string.unknown_date)

@Composable
private fun Secondary(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun hexStyle(): TextStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)

@StringRes
private fun SystemDump.nameRes(): Int? = when (code) {
    SYSTEM_CODE_TRANSIT -> R.string.system_transit
    0xFE00 -> R.string.system_common
    else -> null
}

@StringRes
private fun serviceNameRes(systemCode: Int, serviceCode: Int): Int =
    if (systemCode != SYSTEM_CODE_TRANSIT) {
        R.string.service_unknown
    } else {
        when (serviceCode) {
            SERVICE_HISTORY -> R.string.service_history
            TransitServices.GATE_LOG -> R.string.service_gates
            TransitServices.SF_ENTRY -> R.string.service_sf_entry
            TransitServices.ATTRIBUTES -> R.string.service_attributes
            else -> R.string.service_unknown
        }
    }

@StringRes
private fun ServiceType.labelRes(): Int = when (this) {
    ServiceType.RandomReadWrite -> R.string.type_random_rw
    ServiceType.RandomReadOnly -> R.string.type_random_ro
    ServiceType.CyclicReadWrite -> R.string.type_cyclic_rw
    ServiceType.CyclicReadOnly -> R.string.type_cyclic_ro
    ServiceType.PurseReadWrite -> R.string.type_purse_rw
    ServiceType.PurseReadOnly -> R.string.type_purse_ro
    ServiceType.Unknown -> R.string.type_unknown
}

@Preview(showBackground = true, name = "Card data")
@Composable
private fun CardDataPreview() {
    fun block(vararg values: Int) = ByteArray(16) { values.getOrElse(it) { 0 }.toByte() }
    val system = SystemDump(
        code = SYSTEM_CODE_TRANSIT,
        idm = ByteArray(8) { it.toByte() },
        pmm = ByteArray(8) { 0x11 },
        openServices = listOf(
            ServiceDump(
                FelicaNode.Service(SERVICE_HISTORY),
                listOf(
                    block(0x16, 0x01, 0, 0x02, 0x35, 0x91, 0xE3, 0x3B, 0xE3, 0x3C, 0x06, 0x0B, 0, 0, 0x04),
                    block(),
                    block(),
                ),
            ),
        ),
        lockedServices = listOf(FelicaNode.Service(0x0048), FelicaNode.Service(0x0088)),
        isComplete = true,
    )
    IcCardBalanceTheme {
        CardDataScreen(
            UiState(
                screen = Screen.CardData,
                cardData = CardDataResult(CardDump(listOf(system), commandCount = 42), LocalDateTime.now(), 840, "0123456789abcdef".repeat(4)),
            ),
            onOpenNfcSettings = {},
            onBack = {},
            onExport = {},
        )
    }
}
