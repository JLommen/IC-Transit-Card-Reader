package com.example.iccardbalance

import android.nfc.NfcAdapter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.iccardbalance.ui.theme.IcCardBalanceTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val adapter = NfcAdapter.getDefaultAdapter(this)
        val status = when {
            adapter == null -> NfcStatus.Unavailable
            !adapter.isEnabled -> NfcStatus.Disabled
            else -> NfcStatus.Ready
        }

        setContent {
            IcCardBalanceTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    StatusScreen(status, Modifier.padding(innerPadding))
                }
            }
        }
    }
}

enum class NfcStatus { Ready, Disabled, Unavailable }

@Composable
fun StatusScreen(status: NfcStatus, modifier: Modifier = Modifier) {
    val message = when (status) {
        NfcStatus.Ready -> stringResource(R.string.prompt_tap_card)
        NfcStatus.Disabled -> stringResource(R.string.nfc_disabled)
        NfcStatus.Unavailable -> stringResource(R.string.nfc_unavailable)
    }
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}

@Preview(showBackground = true)
@Composable
private fun StatusScreenPreview() {
    IcCardBalanceTheme { StatusScreen(NfcStatus.Ready) }
}
