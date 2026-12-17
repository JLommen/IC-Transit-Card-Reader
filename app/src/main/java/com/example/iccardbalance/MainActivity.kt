package com.example.iccardbalance

import android.content.ActivityNotFoundException
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.example.iccardbalance.ui.BalanceRoute
import com.example.iccardbalance.ui.theme.IcCardBalanceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Hosts the balance screen and owns the NFC lifecycle: reader mode is on only while the
 * activity is resumed. See docs/user-experience.md for the behaviour this implements.
 */
class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {

    private val viewModel: BalanceViewModel by viewModels()
    private var nfcAdapter: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        setContent {
            IcCardBalanceTheme {
                BalanceRoute(viewModel, onOpenNfcSettings = ::openNfcSettings)
            }
        }

        // Launched by tapping a card while the app was closed. Skip on recreation (e.g. rotation),
        // when the intent is redelivered but the card is long gone.
        if (savedInstanceState == null) readTagFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readTagFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter
        val availability = when {
            adapter == null -> NfcAvailability.Unavailable
            !adapter.isEnabled -> NfcAvailability.Disabled
            else -> NfcAvailability.Ready
        }
        viewModel.setNfcAvailability(availability)
        if (availability == NfcAvailability.Ready) {
            adapter?.enableReaderMode(this, this, READER_FLAGS, null)
        }
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
    }

    /** Called on a binder thread, so it may block while the card is read. */
    override fun onTagDiscovered(tag: Tag) {
        viewModel.readTag(tag)
    }

    private fun readTagFromIntent(intent: Intent?) {
        if (intent?.action != NfcAdapter.ACTION_TECH_DISCOVERED) return
        val tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag::class.java) ?: return
        lifecycleScope.launch(Dispatchers.IO) { viewModel.readTag(tag) }
    }

    private fun openNfcSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
    }

    private companion object {
        /**
         * Only FeliCa cards. The platform sound is off because it plays on detection, before we
         * know whether the read worked; the UI gives success/failure haptics instead.
         */
        const val READER_FLAGS = NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
    }
}
