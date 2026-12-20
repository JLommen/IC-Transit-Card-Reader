package com.example.iccardbalance.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.iccardbalance.NfcAvailability
import com.example.iccardbalance.R
import com.example.iccardbalance.ReadError
import com.example.iccardbalance.ReadStatus
import com.example.iccardbalance.UiState
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Always tells the user what to do now (docs/user-experience.md, "Screen states"). */
@Composable
internal fun StatusArea(
    state: UiState,
    hasResult: Boolean,
    @StringRes firstPrompt: Int,
    @StringRes readingMessage: Int,
    onOpenNfcSettings: () -> Unit,
) {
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
                Text(stringResource(readingMessage), style = MaterialTheme.typography.titleMedium)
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
                    Message(firstPrompt, live.padding(top = 96.dp), large = true)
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

/** Time only for reads today; date and time otherwise. */
internal fun formatReadAt(readAt: LocalDateTime): String {
    val formatter = if (readAt.toLocalDate() == LocalDate.now()) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }
    return readAt.format(formatter)
}

@StringRes
private fun ReadError.messageRes(): Int = when (this) {
    ReadError.CardRemoved -> R.string.error_card_removed
    ReadError.NotTransitCard -> R.string.error_not_transit_card
    ReadError.NoBalance -> R.string.error_no_balance
    ReadError.Communication -> R.string.error_communication
}
