package com.example.iccardbalance.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.iccardbalance.BalanceViewModel
import com.example.iccardbalance.R
import com.example.iccardbalance.ReadFeedback
import com.example.iccardbalance.Screen
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AppRoute(viewModel: BalanceViewModel, onOpenNfcSettings: () -> Unit) {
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

    val context = LocalContext.current
    fun showExportOutcome(succeeded: Boolean) {
        val message = if (succeeded) R.string.export_saved else R.string.export_failed
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(viewModel) { viewModel.exportSucceeded.collect(::showExportOutcome) }
    val chooseExportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportCardData(context.contentResolver, uri) // null: the user cancelled
    }

    when (state.screen) {
        Screen.Balance -> BalanceScreen(
            state,
            onOpenNfcSettings,
            onShowCardData = { viewModel.showScreen(Screen.CardData) },
        )
        Screen.CardData -> {
            val onBack = { viewModel.showScreen(Screen.Balance) }
            BackHandler(onBack = onBack)
            CardDataScreen(
                state,
                onOpenNfcSettings,
                onBack,
                onExport = { readAt ->
                    try {
                        chooseExportFile.launch(exportFileName(readAt))
                    } catch (_: ActivityNotFoundException) {
                        showExportOutcome(false) // no app on this phone can save files
                    }
                },
            )
        }
    }
}

private fun exportFileName(readAt: LocalDateTime): String =
    "ic-card-" + readAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)) + ".csv"
