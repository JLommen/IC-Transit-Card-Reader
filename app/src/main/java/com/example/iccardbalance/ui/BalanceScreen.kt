package com.example.iccardbalance.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.iccardbalance.BalanceViewModel
import com.example.iccardbalance.NfcAvailability
import com.example.iccardbalance.R
import com.example.iccardbalance.ReadError
import com.example.iccardbalance.ReadFeedback
import com.example.iccardbalance.ReadResult
import com.example.iccardbalance.ReadStatus
import com.example.iccardbalance.UiState
import com.example.iccardbalance.transit.CardReading
import com.example.iccardbalance.transit.Transaction
import com.example.iccardbalance.transit.TransactionKind
import com.example.iccardbalance.ui.theme.IcCardBalanceTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun BalanceRoute(viewModel: BalanceViewModel, onOpenNfcSettings: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(viewModel) {
        viewModel.feedback.collect { feedback ->
            haptics.performHapticFeedback(
                when (feedback) {
                    ReadFeedback.Success -> HapticFeedbackType.Confirm
                    ReadFeedback.Failure -> HapticFeedbackType.Reject
                },
            )
        }
    }
    BalanceScreen(state, onOpenNfcSettings)
}

@Composable
fun BalanceScreen(state: UiState, onOpenNfcSettings: () -> Unit) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        val result = state.result
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = innerPadding.calculateTopPadding() + 24.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { StatusArea(state, hasResult = result != null, onOpenNfcSettings) }
            if (result != null && state.nfc != NfcAvailability.Unavailable) {
                item { BalanceHeader(result) }
                item {
                    Text(
                        stringResource(R.string.recent_activity),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(result.reading.transactions) { transaction ->
                    TransactionRow(transaction)
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Always tells the user what to do now (docs/user-experience.md, "Screen states"). */
@Composable
private fun StatusArea(state: UiState, hasResult: Boolean, onOpenNfcSettings: () -> Unit) {
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (state.nfc) {
        NfcAvailability.Unavailable -> Message(R.string.nfc_unavailable, live, large = true)
        NfcAvailability.Disabled -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Message(R.string.nfc_disabled, live, large = true)
            Button(onClick = onOpenNfcSettings) { Text(stringResource(R.string.open_nfc_settings)) }
        }
        NfcAvailability.Ready -> when (val status = state.status) {
            ReadStatus.Reading -> Row(live, verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.status_reading), style = MaterialTheme.typography.titleMedium)
            }
            is ReadStatus.Failed -> Card(
                modifier = live.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Text(
                    stringResource(status.error.messageRes()),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(16.dp),
                )
            }
            ReadStatus.Idle ->
                if (hasResult) {
                    Message(R.string.prompt_tap_again, live, large = false)
                } else {
                    Message(R.string.prompt_tap_card, live.padding(top = 96.dp), large = true)
                }
        }
    }
}

@Composable
private fun Message(@StringRes text: Int, modifier: Modifier, large: Boolean) {
    Text(
        stringResource(text),
        style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge,
        textAlign = if (large) TextAlign.Center else TextAlign.Start,
        color = if (large) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun BalanceHeader(result: ReadResult) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(R.string.balance_label), style = MaterialTheme.typography.titleMedium)
        Text(
            formatYen(result.reading.balance),
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.read_at_time, result.readAt.format(readAtFormatter(result.readAt))),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TransactionRow(transaction: Transaction) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(transaction.kind.labelRes()), style = MaterialTheme.typography.bodyLarge)
            Text(
                transaction.date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    ?: stringResource(R.string.unknown_date),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            transaction.amount?.let { amount ->
                Text(
                    formatSignedYen(amount),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (amount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                stringResource(R.string.balance_after, formatYen(transaction.balanceAfter)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Time only for reads today; date and time otherwise. */
private fun readAtFormatter(readAt: LocalDateTime): DateTimeFormatter =
    if (readAt.toLocalDate() == LocalDate.now()) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }

@StringRes
private fun ReadError.messageRes(): Int = when (this) {
    ReadError.CardRemoved -> R.string.error_card_removed
    ReadError.NotTransitCard -> R.string.error_not_transit_card
    ReadError.NoBalance -> R.string.error_no_balance
    ReadError.Communication -> R.string.error_communication
}

@StringRes
private fun TransactionKind.labelRes(): Int = when (this) {
    TransactionKind.Train -> R.string.kind_train
    TransactionKind.Bus -> R.string.kind_bus
    TransactionKind.Charge -> R.string.kind_charge
    TransactionKind.Purchase -> R.string.kind_purchase
    TransactionKind.CardIssued -> R.string.kind_card_issued
    TransactionKind.Other -> R.string.kind_other
}

private val previewReading = CardReading(
    balance = 2_822,
    transactions = listOf(
        Transaction(LocalDate.of(2026, 12, 17), TransactionKind.Train, -178, 2_822),
        Transaction(LocalDate.of(2026, 12, 17), TransactionKind.Purchase, -150, 3_000),
        Transaction(LocalDate.of(2026, 12, 16), TransactionKind.Charge, 3_000, 3_150),
        Transaction(LocalDate.of(2026, 12, 15), TransactionKind.Bus, null, 150),
    ),
)

@Preview(showBackground = true, name = "Waiting")
@Composable
private fun WaitingPreview() {
    IcCardBalanceTheme { BalanceScreen(UiState(), onOpenNfcSettings = {}) }
}

@Preview(showBackground = true, name = "Result")
@Composable
private fun ResultPreview() {
    IcCardBalanceTheme {
        BalanceScreen(UiState(result = ReadResult(previewReading, LocalDateTime.now())), onOpenNfcSettings = {})
    }
}

@Preview(showBackground = true, name = "Error over result")
@Composable
private fun ErrorPreview() {
    IcCardBalanceTheme {
        BalanceScreen(
            UiState(
                status = ReadStatus.Failed(ReadError.CardRemoved),
                result = ReadResult(previewReading, LocalDateTime.now().minusDays(1)),
            ),
            onOpenNfcSettings = {},
        )
    }
}

@Preview(showBackground = true, name = "NFC off")
@Composable
private fun NfcOffPreview() {
    IcCardBalanceTheme { BalanceScreen(UiState(nfc = NfcAvailability.Disabled), onOpenNfcSettings = {}) }
}
